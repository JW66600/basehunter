package dev.basehunter.hud;

import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.SearchPilot;
import dev.basehunter.modules.render.HudModule;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class HudRenderer {
    private static final int TEXT = 0xFFE6E6E6;

    private HudRenderer() {}

    public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        dev.basehunter.modules.render.Nametags.renderAll(g, delta);
        dev.basehunter.modules.render.KillEffect.renderHud(g, delta);
        if (dev.basehunter.modules.render.KillEffect.hideVanillaHud()) return;
        HudModule hud = Modules.get().get(HudModule.class);
        if (hud == null || !hud.isActive()) return;
        Font font = mc.font;
        int accent = hud.accent.get().getPacked();
        int lh = font.lineHeight + 1;
        int w = g.guiWidth(), h = g.guiHeight();

        int y = 2;
        if (hud.watermark.get()) {
            String wm = "BASE HUNTER";
            int ww = font.width(wm) + font.width(" v1.0");
            dev.basehunter.gui.Theme.glass(g, 2, 2, ww + 12, 2 + lh + 5);
            g.text(font, wm + "\u00a78 v1.0", 7, 5, accent, true);
            y += lh + 8;
        }

        if (hud.stats.get()) {
            List<String> lines = new ArrayList<>();
            lines.add("Bases found: §f" + FindStore.FINDS.size());
            String dim = Dims.name(mc.level);
            double px = mc.player.getX(), pz = mc.player.getZ();
            String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
            FindStore.FINDS.stream().filter(f -> f.dimension().equals(dim))
                .sorted(Comparator.comparingDouble(f -> f.distanceTo(px, pz))).limit(3)
                .forEach(f -> {
                    double yaw = Math.toDegrees(Math.atan2(f.z() + 0.5 - pz, f.x() + 0.5 - px)) - 90;
                    int idx = Math.floorMod(Math.round((float) net.minecraft.util.Mth.wrapDegrees(yaw - mc.player.getYRot()) / 45f), 8);
                    lines.add("§f" + arrows[idx] + " " + dev.basehunter.modules.base.BaseFinder.label(f) + " §7" + f.x() + ", " + f.z() + " §f" + (int) f.distanceTo(px, pz) + "m");
                });
            lines.add("Chunks: §f" + FindStore.chunksScanned + " §7new/old/oldgen §f" + FindStore.newChunks + "/" + FindStore.oldChunks + "/" + FindStore.oldGenChunks);
            lines.add("Players seen: §f" + FindStore.playersSeen + " §7Signs: §f" + FindStore.signsLogged);
            SearchPilot pilot = Modules.get().get(SearchPilot.class);
            if (pilot != null && pilot.isActive() && pilot.getInfoString() != null) lines.add("Pilot: §f" + pilot.getInfoString());
            int bw = 0;
            for (String l : lines) bw = Math.max(bw, font.width(l));
            dev.basehunter.gui.Theme.glass(g, 2, y, bw + 12, y + lines.size() * lh + 5);
            y += 3;
            for (String l : lines) {
                g.text(font, l, 7, y, 0xFF9C9C9C, false);
                y += lh;
            }
        }

        if (hud.arrayList.get()) {
            List<Module> active = new ArrayList<>();
            for (Module m : Modules.get().getActive()) if (m.showInArrayList) active.add(m);
            active.sort(Comparator.comparingInt((Module m) -> -font.width(label(m))));
            int ay = 2;
            for (Module m : active) {
                String s = label(m);
                int sw = font.width(s);
                g.fill(w - sw - 7, ay - 1, w - 2, ay + lh - 1, 0x70000000);
                g.fill(w - sw - 7, ay - 1, w - sw - 6, ay + lh - 1, 0x30FFFFFF);
                g.fill(w - 3, ay - 1, w - 2, ay + lh - 1, accent);
                g.text(font, s, w - sw - 4, ay, accent, false);
                ay += lh;
            }
        }

        int by = h - 2 - lh;
        if (hud.fps.get()) {
            double dx = mc.player.getX() - mc.player.xOld, dz = mc.player.getZ() - mc.player.zOld;
            double speed = Math.sqrt(dx * dx + dz * dz) * 20 * 3.6;
            g.text(font, "FPS §f" + mc.getFps() + "§7  Speed §f" + String.format("%.1f", speed) + " km/h", 2, by, 0xFF9C9C9C, true);
            by -= lh;
        }
        if (hud.coords.get() && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            int x = (int) Math.floor(mc.player.getX()), yy = (int) Math.floor(mc.player.getY()), z = (int) Math.floor(mc.player.getZ());
            String other;
            if (Dims.isNether(mc.level)) other = " §7[§f" + x * 8 + ", " + z * 8 + "§7]";
            else if (Dims.isOverworld(mc.level)) other = " §7[§c" + x / 8 + ", " + z / 8 + "§7]";
            else other = "";
            g.text(font, "XYZ §f" + x + ", " + yy + ", " + z + other, 2, by, 0xFF9C9C9C, true);
        }
    }

    private static String label(Module m) {
        String info = m.getInfoString();
        return info == null ? m.title : m.title + " §7" + info;
    }
}
