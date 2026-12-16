package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.render.DeathScreens;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.DeathScreen;

import java.util.ArrayList;
import java.util.List;

/** Dies once per death screen style (killed by a zombie), screenshots it, then respawns with the R-key path. */
public class DeathScreenTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            var s = sp.getServer();
            sp.getConnection().waitForChunksRender();
            List<String> fails = new ArrayList<>();
            s.runCommand("gamerule doMobSpawning false");
            s.runCommand("time set 6000");
            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m.isActive() && !m.name.equals("hud") && !m.name.equals("menu")) m.toggle();
                Module d = Modules.get().get("death-screen");
                if (!d.isActive()) d.toggle();
            });
            for (DeathScreens.Style st : DeathScreens.Style.values()) {
                if (st == DeathScreens.Style.Random) continue;
                ctx.runOnClient(mc -> Modules.get().get("death-screen").settings.get("style").parse(st.name()));
                s.runCommand("tp @p 0.5 -60 0.5 0 10");
                s.runCommand("kill @e[type=zombie]");
                s.runCommand("summon minecraft:zombie 0.5 -60 3.5 {NoAI:1b,Tags:[\"killer\"],PersistenceRequired:1b}");
                ctx.waitTicks(10);
                s.runCommand("damage @p 1000 minecraft:mob_attack by @e[type=zombie,limit=1]");
                if (st == DeathScreens.Style.Wasted) {
                    // death cam: distance from the body each tick must grow smoothly (no jumps, no going backwards)
                    ctx.waitTicks(6);
                    ctx.takeScreenshot("deathcam-6");
                    // sample the camera path every 10 ms: distance from the body must only grow, and its speed must change gently
                    String res = ctx.computeOnClient(mc -> {
                        var ds = DeathScreens.INSTANCE;
                        var body = ds.deathBody();
                        StringBuilder sb = new StringBuilder();
                        double prevD = -1, prevV = -1, maxV = 0, maxAcc = 0, prevYaw = 0, maxTurn = 0;
                        int bad = 0;
                        for (int k = 0; k <= 1000; k++) {
                            double t = k * 0.01;
                            double[] p = ds.poseAt(t);
                            double d = new net.minecraft.world.phys.Vec3(p[0], p[1], p[2]).distanceTo(body);
                            if (k % 100 == 0) sb.append(String.format("%.2f ", d));
                            if (prevD >= 0) {
                                double v = (d - prevD) / 0.01;
                                if (v < -0.01) bad++;
                                maxV = Math.max(maxV, v);
                                if (prevV >= 0) maxAcc = Math.max(maxAcc, Math.abs(v - prevV) / 0.01);
                                maxTurn = Math.max(maxTurn, Math.abs(net.minecraft.util.Mth.wrapDegrees(p[3] - prevYaw)) / 0.01);
                                prevV = v;
                            }
                            prevD = d; prevYaw = p[3];
                        }
                        if (maxAcc > 2) bad++;
                        if (maxTurn > 20) bad++;
                        return sb + String.format("| top speed %.2f b/s, max accel %.2f b/s2, max turn %.1f deg/s", maxV, maxAcc, maxTurn) + " jerks=" + bad;
                    });
                    StringBuilder sb = new StringBuilder(res);
                    int bad = Integer.parseInt(res.substring(res.lastIndexOf('=') + 1));
                    ctx.waitTicks(24);
                    ctx.takeScreenshot("deathcam-30");
                    ctx.waitTicks(50);
                    System.out.println("[death-test] cam distance: " + sb + " jerks=" + bad);
                    if (bad > 0) fails.add("death cam jerked " + bad + " times");
                } else ctx.waitTicks(80);
                boolean open = ctx.computeOnClient(mc -> mc.gui.screen() instanceof DeathScreen);
                String shown = ctx.computeOnClient(mc -> String.valueOf(DeathScreens.INSTANCE.currentStyle()));
                System.out.println("[death-test] " + st + ": screen=" + open + " showing=" + shown);
                if (!open) fails.add(st + ": no death screen");
                if (!shown.equals(st.name())) fails.add(st + ": showed " + shown);
                ctx.takeScreenshot("death-" + st.name());
                ctx.runOnClient(mc -> DeathScreens.INSTANCE.respawn());
                ctx.waitTicks(20);
                boolean alive = ctx.computeOnClient(mc -> mc.gui.screen() == null && mc.player.isAlive());
                if (!alive) fails.add(st + ": did not respawn");
            }
            System.out.println("[death-test] " + (fails.isEmpty() ? "ALL PASSED" : "FAILED: " + fails));
            if (!fails.isEmpty()) throw new AssertionError("Death screen checks failed: " + fails);
        }
    }
}
