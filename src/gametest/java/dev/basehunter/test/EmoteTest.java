package dev.basehunter.test;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.fun.EmoteSync;
import dev.basehunter.modules.fun.Emotes;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Three dummies (side, back, front) doing each emote, for checking the animations by eye. */
public class EmoteTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        System.setProperty("basehunter.emoteDebug", "true");
        ctx.getInput().resizeWindow(1280, 720);
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m.isActive() && !m.name.equals("emotes")) m.toggle();
                if (!Emotes.get().isActive()) Emotes.get().toggle();
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                mc.player.setYRot(0); mc.player.setXRot(18);
                float[] yaws = {90, 0, 180};
                for (int i = 0; i < 3; i++) {
                    var d = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Dummy" + i));
                    d.setId(900001 + i);
                    d.snapTo(mc.player.getX() + (i - 1) * 1.5, mc.player.getY(), mc.player.getZ() + 3.2, yaws[i], 0);
                    d.setYHeadRot(yaws[i]); d.yBodyRot = yaws[i]; d.yBodyRotO = yaws[i]; d.yHeadRotO = yaws[i];
                    mc.level.addEntity(d);
                }
            });
            ctx.waitTicks(10);
            for (String emote : System.getProperty("emotes", java.util.Arrays.stream(Emotes.Emote.values()).map(Enum::name).collect(java.util.stream.Collectors.joining(","))).split(",")) {
                ctx.runOnClient(mc -> { for (int i = 0; i < 3; i++) EmoteSync.forceRemote(900001 + i, Emotes.Emote.valueOf(emote)); });
                ctx.waitTicks(10);
                for (int f = 0; f < 2; f++) { ctx.takeScreenshot("emote-" + emote + "-" + f); ctx.waitTicks(emote.equals("Twerk") ? 1 : 3); }
            }
        }
    }
}
