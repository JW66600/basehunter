package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import dev.basehunter.util.Waypoints;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/** Horizontal compass strip with cardinal directions and waypoint markers. */
public class Compass extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> widthSetting = sg.add(new IntSetting.Builder().name("width").defaultValue(180).range(80, 400).build());
    private final Setting<Boolean> waypoints = sg.add(new BoolSetting.Builder().name("waypoints").description("Mark waypoints in this dimension on the strip.").defaultValue(true).build());

    public Compass() { super("compass", "Compass strip with directions and waypoints.", 0.5, 0.0, false); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        int W = widthSetting.get();
        size(W, 22);
        panel(g, 0, 0, w, h);
        float yaw = Mth.wrapDegrees(mc.player.getYRot());
        float fov = 120f;
        g.enableScissor(0, 0, w, h);
        String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        for (int i = 0; i < 24; i++) {
            float deg = i * 15f;
            float diff = Mth.wrapDegrees(deg - yaw);
            if (Math.abs(diff) > fov / 2) continue;
            int x = Math.round(W / 2f + diff / fov * W);
            if (i % 3 == 0) {
                String n = names[i / 3];
                int col = n.length() == 1 ? 0xFFF4F4F5 : 0xFFA1A1A6;
                centered(g, n, x, 4, n.equals("N") ? 0xFFFFFFFF : col);
            } else g.fill(x, 8, x + 1, 12, 0x60FFFFFF);
        }
        if (waypoints.get()) {
            String dim = dev.basehunter.util.Dims.name(mc.level);
            for (Waypoints.Waypoint wp : Waypoints.current(dim)) {
                double dx = wp.x() + 0.5 - mc.player.getX(), dz = wp.z() + 0.5 - mc.player.getZ();
                float deg = (float) Math.toDegrees(Math.atan2(-dx, dz));
                float diff = Mth.wrapDegrees(deg - yaw);
                if (Math.abs(diff) > fov / 2) continue;
                int x = Math.round(W / 2f + diff / fov * W);
                g.fill(x - 1, 14, x + 2, 17, accent());
            }
        }
        g.disableScissor();
        g.fill(W / 2, 13, W / 2 + 1, 20, accent());
        text(g, String.valueOf(Math.round(Mth.wrapDegrees(yaw + 180) + 180) % 360), 4, 13, 0xFF636368);
        return true;
    }
}
