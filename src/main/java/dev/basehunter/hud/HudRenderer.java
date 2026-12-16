package dev.basehunter.hud;

import dev.basehunter.BaseHunter;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.render.HudModule;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.HashSet;
import java.util.Set;

/** Draws every enabled HUD element at its saved position and scale. */
public final class HudRenderer {
    /** True while the HUD editor is open: elements show sample data and draw even when empty. */
    public static boolean editing;
    private static final Set<String> failed = new HashSet<>();

    private HudRenderer() {}

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        dev.basehunter.modules.render.Nametags.renderAll(g, delta);
        dev.basehunter.modules.render.WaypointsModule.renderLabels(g);
        dev.basehunter.modules.render.KillEffect.renderHud(g, delta);
        dev.basehunter.modules.combat.HitEffects.renderHud(g);
        if (!dev.basehunter.modules.render.KillEffect.hideVanillaHud()) dev.basehunter.modules.render.Crosshair.renderHud(g);
        if (dev.basehunter.modules.render.KillEffect.hideVanillaHud() || dev.basehunter.modules.render.DeathScreens.hideHud()) return;
        dev.basehunter.modules.base.BaseMarking.hud(g);
        HudModule hud = Modules.get().get(HudModule.class);
        if ((hud == null || !hud.isActive()) && !editing) return;
        if (!editing && hud.hideInDebug.get() && mc.debugEntries != null && isDebugOpen(mc)) return;
        float pt = delta.getGameTimeDeltaPartialTick(true);
        int W = g.guiWidth(), H = g.guiHeight();
        for (Module m : Modules.get().getAll()) {
            if (!(m instanceof HudElement e) || !m.isActive()) { if (m instanceof HudElement e2) e2.drawnLastFrame = false; continue; }
            int ew = Math.round(e.width() * e.scale), eh = Math.round(e.height() * e.scale);
            int px = (int) Math.round(clamp(e.x) * Math.max(0, W - ew)), py = (int) Math.round(clamp(e.y) * Math.max(0, H - eh));
            g.pose().pushMatrix();
            g.pose().translate(px, py);
            g.pose().scale(e.scale, e.scale);
            boolean drawn;
            try {
                drawn = e.draw(g, pt);
            } catch (Exception ex) {
                drawn = false;
                if (failed.add(e.name)) BaseHunter.LOG.error("HUD element " + e.name + " failed", ex);
            }
            g.pose().popMatrix();
            ew = Math.round(e.width() * e.scale);
            eh = Math.round(e.height() * e.scale);
            e.sx = (int) Math.round(clamp(e.x) * Math.max(0, W - ew));
            e.sy = (int) Math.round(clamp(e.y) * Math.max(0, H - eh));
            e.sw = ew;
            e.sh = eh;
            e.drawnLastFrame = drawn;
        }
    }

    private static boolean isDebugOpen(Minecraft mc) {
        try { return mc.debugEntries.isOverlayVisible(); } catch (Throwable t) { return false; }
    }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
}
