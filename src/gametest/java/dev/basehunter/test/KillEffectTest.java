package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.render.KillEffect;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Plays the kill effect in a fresh world and screenshots it every few ticks. */
public class KillEffectTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            ctx.runOnClient(mc -> {
                Module k = Modules.get().get("kill-effect");
                if (!k.isActive()) k.toggle();
                mc.player.setYRot(0);
                mc.player.setXRot(10);
            });
            ctx.waitTicks(20);
            long before = ctx.computeOnClient(mc -> System.nanoTime());
            ctx.runOnClient(mc -> KillEffect.INSTANCE.preview());
            int[] at = {6, 16, 26, 36, 44, 50, 56, 64, 74, 84, 88, 100, 116};
            int done = 0;
            for (int t : at) {
                ctx.waitTicks(t - done);
                done = t;
                ctx.takeScreenshot("killfx-" + String.format("%03d", t));
            }
            long ms = (ctx.computeOnClient(mc -> System.nanoTime()) - before) / 1_000_000;
            System.out.println("[killfx-test] effect run took " + ms + " ms of wall time for 95 ticks");
        }
    }
}
