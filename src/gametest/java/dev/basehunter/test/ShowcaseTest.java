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
            ctx.setScreen(() -> null);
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
