package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.fun.Emotes;
import dev.basehunter.modules.render.Freecam;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.ArrayList;
import java.util.List;

/** Twerk in freecam: holding space must fly the camera up, not end the emote or freecam; you still crouch. */
public class FreecamEmoteTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            List<String> fails = new ArrayList<>();
            ctx.runOnClient(mc -> {
                Module fc = Modules.get().get("freecam");
                if (!fc.isActive()) fc.toggle();
                if (!Emotes.get().isActive()) Emotes.get().toggle(); // an earlier test may have turned it off
                Emotes.get().play(Emotes.Emote.Twerk);
            });
            ctx.waitTicks(10);
            double y0 = ctx.computeOnClient(mc -> Freecam.INSTANCE.lerpPos(1).y);
            int crouchTicks = 0;
            ctx.runOnClient(mc -> mc.options.keyJump.setDown(true));
            for (int i = 0; i < 30; i++) {
                ctx.waitTick();
                if (ctx.computeOnClient(mc -> mc.player.isShiftKeyDown())) crouchTicks++;
            }
            ctx.runOnClient(mc -> mc.options.keyJump.setDown(false));
            String st = ctx.computeOnClient(mc -> "freecam=" + Freecam.on() + " emote=" + Emotes.get().playing()
                + " camUp=" + String.format("%.1f", Freecam.INSTANCE.lerpPos(1).y - y0));
            double up = ctx.computeOnClient(mc -> Freecam.INSTANCE.lerpPos(1).y) - y0;
            System.out.println("[freecam-test] " + st + " crouchTicks=" + crouchTicks + "/30");
            if (!ctx.computeOnClient(mc -> Freecam.on())) fails.add("space turned freecam off");
            if (ctx.computeOnClient(mc -> Emotes.get().playing()) != Emotes.Emote.Twerk) fails.add("space ended the twerk");
            if (up < 2) fails.add("camera did not go up with space");
            if (crouchTicks < 6) fails.add("not crouching (twerk) while in freecam");
            ctx.runOnClient(mc -> { Emotes.get().stop(); Modules.get().get("freecam").toggle(); });
            System.out.println("[freecam-test] " + (fails.isEmpty() ? "ALL PASSED" : "FAILED: " + fails));
            if (!fails.isEmpty()) throw new AssertionError("Freecam emote checks failed: " + fails);
        }
    }
}
