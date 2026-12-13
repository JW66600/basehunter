package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Speedometer with an optional speed graph. */
public class SpeedHud extends HudElement {
    public enum Unit { BlocksPerSecond, KilometersPerHour }
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Unit> unit = sg.add(new EnumSetting.Builder<Unit>().name("unit").defaultValue(Unit.BlocksPerSecond).build());
    private final Setting<Boolean> graph = sg.add(new BoolSetting.Builder().name("graph").description("Small graph of your speed over the last few seconds.").defaultValue(true).build());
    private final Setting<Boolean> vertical = sg.add(new BoolSetting.Builder().name("include-vertical").defaultValue(false).build());

    private final float[] history = new float[60];
    private int idx;
    private long lastSample;

    public SpeedHud() { super("speed", "Speedometer with a speed graph.", 0, 0.84, true); }

    private double bps() {
        double dx = mc.player.getX() - mc.player.xOld, dz = mc.player.getZ() - mc.player.zOld, dy = vertical.get() ? mc.player.getY() - mc.player.yOld : 0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz) * 20;
    }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        double v = bps();
        long now = System.currentTimeMillis();
        if (now - lastSample >= 50) { history[idx] = (float) v; idx = (idx + 1) % history.length; lastSample = now; }
        String val = unit.get() == Unit.BlocksPerSecond ? String.format("%.2f b/s", v) : String.format("%.1f km/h", v * 3.6);
        String l = "Speed ";
        int width = Math.max(tw(l + val) + 8, graph.get() ? 70 : 0);
        int height = lh() + 5 + (graph.get() ? 18 : 0);
        size(width, height);
        panel(g, 0, 0, w, h);
        text(g, l, 4, 3, 0xFFA1A1A6);
        text(g, val, 4 + tw(l), 3, 0xFFF4F4F5);
        if (graph.get()) {
            float max = 4;
            for (float f : history) max = Math.max(max, f);
            int gx = 4, gy = lh() + 3, gw = w - 8, gh = 14;
            g.fill(gx, gy + gh, gx + gw, gy + gh + 1, 0x30FFFFFF);
            int n = history.length;
            for (int i = 0; i < n; i++) {
                float f = history[(idx + i) % n];
                int bx = gx + i * gw / n, bw = Math.max(1, gw / n);
                int bh = Math.round(gh * f / max);
                if (bh > 0) g.fill(bx, gy + gh - bh, bx + bw, gy + gh, dev.basehunter.gui.Theme.alpha(accent(), 0.35f + 0.65f * i / n));
            }
        }
        return true;
    }
}
