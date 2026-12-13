package dev.basehunter.test;

import dev.basehunter.hud.HudElement;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.render.KillEffect;
import dev.basehunter.settings.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Turns on the HUD and new modules in a fresh world and screenshots the HUD, editor, menu, map and effects. */
public class ShowcaseTest implements FabricClientGameTest {
    private static void on(String name) {
        Module m = Modules.get().get(name);
        if (m == null) throw new IllegalStateException("no module " + name);
        if (!m.isActive()) m.toggle();
    }

    private static void set(String module, String setting, String value) {
        for (Setting<?> s : Modules.get().get(module).settings.all()) if (s.name.equals(setting)) { s.parse(value); return; }
        throw new IllegalStateException("no setting " + module + "." + setting);
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            ctx.runOnClient(mc -> {
                for (Module m : Modules.get().getAll()) if (m instanceof HudElement && !m.isActive() && !m.name.equals("inventory-hud") && !m.name.equals("keystrokes")) m.toggle();
                for (String n : new String[]{"hud", "hit-effects", "hitboxes", "chunk-borders", "light-overlay", "auto-sprint"}) on(n);
                mc.player.setYRot(0);
                mc.player.setXRot(10);
            });
            ctx.waitTicks(30);
            ctx.runOnClient(mc -> {
                dev.basehunter.util.InputStats.attacked(mc.player);
                Notifications.push("Base Hunter", "Showcase test running", Notifications.Kind.GOOD);
                Notifications.push("Visual range", "Steve appeared", Notifications.Kind.WARN);
            });
            ctx.waitTicks(10);
            ctx.takeScreenshot("show-hud");
            ctx.setScreen(() -> new dev.basehunter.hud.HudEditorScreen(null));
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-hud-editor");
            ctx.setScreen(dev.basehunter.gui.ClickGui::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-clickgui");
            ctx.runOnClient(mc -> dev.basehunter.gui.ClickGui.expandForPreview(Modules.get().get("target-hud")));
            ctx.setScreen(dev.basehunter.gui.ClickGui::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-clickgui-hud");
            ctx.setScreen(dev.basehunter.gui.BaseMapScreen::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-basemap");
            // Hotspot analysis on a synthetic history: a 3x3 old island inside a field of new chunks.
            ctx.runOnClient(mc -> {
                java.util.Map<Long, Byte> fake = new java.util.HashMap<>();
                for (int x = 90; x <= 110; x++) for (int z = 90; z <= 110; z++)
                    fake.put(net.minecraft.world.level.ChunkPos.pack(x, z), (byte) (Math.abs(x - 100) <= 1 && Math.abs(z - 100) <= 1 ? dev.basehunter.util.ChunkHistory.OLD : dev.basehunter.util.ChunkHistory.NEW));
                var spots = dev.basehunter.util.Hotspots.analyze(fake, 0);
                if (spots.isEmpty()) throw new AssertionError("no hotspot found");
                var top = spots.get(0);
                if (Math.abs(top.x() - 1608) > 16 || Math.abs(top.z() - 1608) > 16 || top.chunks() != 9) throw new AssertionError("wrong hotspot " + top);
                System.out.println("[showcase] hotspot ok: " + top);
                // Shulker preview tooltip data
                var box = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHULKER_BOX);
                box.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(java.util.List.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 64))));
                if (dev.basehunter.modules.render.ShulkerPreview.tooltip(box) == null) throw new AssertionError("no shulker preview");
                System.out.println("[showcase] shulker preview ok");
                // Menu accent + crosshair + keybinds view
                set("menu", "accent", "0,229,255,255");
                Modules.get().get("crosshair").keybind = org.lwjgl.glfw.GLFW.GLFW_KEY_C;
                on("crosshair");
                dev.basehunter.gui.ClickGui.showView(3);
            });
            ctx.setScreen(dev.basehunter.gui.ClickGui::new);
            ctx.waitTicks(15);
            ctx.takeScreenshot("show-clickgui-keybinds-accent");
            ctx.setScreen(() -> null);
            ctx.waitTicks(5);
            ctx.takeScreenshot("show-crosshair");
            ctx.runOnClient(mc -> on("kill-effect"));
            for (String style : new String[]{"BlackHole", "Firework", "Tornado", "Meteor", "Shatter"}) {
                ctx.runOnClient(mc -> { set("kill-effect", "style", style); KillEffect.INSTANCE.preview(); });
                ctx.waitTicks(style.equals("Meteor") ? 27 : 14);
                ctx.takeScreenshot("show-killfx-" + style);
                ctx.waitTicks(60);
            }
        }
    }
}
