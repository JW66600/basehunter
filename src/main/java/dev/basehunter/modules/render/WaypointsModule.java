package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.*;
import dev.basehunter.util.Color;
import dev.basehunter.util.Dims;
import dev.basehunter.util.Waypoints;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/**
 * Waypoints as beacons: a glowing light beam you can see from far away, a box at the spot,
 * and a label with the name and distance that stays readable at any range (drawn on the HUD layer).
 */
public class WaypointsModule extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> beam = sgGeneral.add(new BoolSetting.Builder().name("beam").description("A light beam from the ground to the sky.").defaultValue(true).build());
    private final Setting<Double> beamWidth = sgGeneral.add(new DoubleSetting.Builder().name("beam-width").defaultValue(0.6).range(0.1, 3).visible(beam::get).build());
    private final Setting<Boolean> labels = sgGeneral.add(new BoolSetting.Builder().name("labels").description("Name and distance over each waypoint.").defaultValue(true).build());
    private final Setting<Boolean> edgeLabels = sgGeneral.add(new BoolSetting.Builder().name("edge-arrows")
        .description("Waypoints behind you or off screen show at the edge of the screen.").defaultValue(true).visible(labels::get).build());
    private final Setting<Boolean> tracers = sgGeneral.add(new BoolSetting.Builder().name("tracers").defaultValue(false).build());
    private final Setting<Integer> maxDistance = sgGeneral.add(new IntSetting.Builder().name("max-distance").defaultValue(10000).min(64).sliderMax(50000).build());
    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 255)).build());

    public WaypointsModule() {
        super(Category.World, "waypoints", "Waypoints as light beams with name and distance (.wp add <name>).");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;
        int bottom = mc.level.getMinY(), top = bottom + mc.level.dimensionType().height();
        SettingColor c = color.get();
        long t = System.currentTimeMillis();
        for (Waypoints.Waypoint w : Waypoints.current(Dims.name(mc.level))) {
            double d = Math.hypot(w.x() - mc.player.getX(), w.z() - mc.player.getZ());
            if (d > maxDistance.get()) continue;
            double x = w.x() + 0.5, z = w.z() + 0.5;
            if (beam.get()) {
                // grow the beam with distance so it stays visible far away, and pulse it softly
                double r = beamWidth.get() / 2 * Math.max(1, d / 96);
                int a = (int) (60 + 30 * Math.sin(t / 400.0 + w.x()));
                Color core = new Color(c.r, c.g, c.b, a), glow = new Color(c.r, c.g, c.b, a / 3);
                column(event, x, z, r, bottom, top, core);
                column(event, x, z, r * 2.2, bottom, top, glow);
            }
            event.renderer.boxLines(w.x(), w.y(), w.z(), w.x() + 1, w.y() + 2, w.z() + 1, c, 0);
            if (tracers.get()) event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, x, w.y() + 1, z, c);
        }
    }

    private static void column(Render3DEvent e, double x, double z, double r, double y1, double y2, Color col) {
        e.renderer.quadVertical(x - r, y1, z - r, x + r, y2, z - r, col);
        e.renderer.quadVertical(x - r, y1, z + r, x + r, y2, z + r, col);
        e.renderer.quadVertical(x - r, y1, z - r, x - r, y2, z + r, col);
        e.renderer.quadVertical(x + r, y1, z - r, x + r, y2, z + r, col);
    }

    /** HUD layer: labels. Called from the HUD renderer. */
    public static void renderLabels(GuiGraphicsExtractor g) {
        WaypointsModule m = Modules.get().get(WaypointsModule.class);
        if (m == null || !m.isActive() || !m.labels.get() || m.mc.level == null || m.mc.player == null) return;
        var mc = m.mc;
        int gw = g.guiWidth(), gh = g.guiHeight();
        for (Waypoints.Waypoint w : Waypoints.current(Dims.name(mc.level))) {
            double dx = w.x() + 0.5 - mc.player.getX(), dy = w.y() + 1 - mc.player.getEyeY(), dz = w.z() + 0.5 - mc.player.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > m.maxDistance.get()) continue;
            String text = w.name() + " §7" + (dist >= 1000 ? String.format("%.1fk", dist / 1000) : String.valueOf((int) dist)) + "m";
            int tw = mc.font.width(text);
            double[] sp = RenderUtils.toScreen(new Vec3(w.x() + 0.5, w.y() + 2.5, w.z() + 0.5), gw, gh);
            boolean on = sp != null && sp[0] >= 0 && sp[0] <= gw && sp[1] >= 0 && sp[1] <= gh;
            int x, y;
            if (on) { x = (int) sp[0] - tw / 2; y = (int) sp[1] - 12; }
            else {
                if (!m.edgeLabels.get()) continue;
                // direction to the waypoint relative to where you look, pinned to the screen edge
                double yaw = Math.toRadians(mc.player.getYRot());
                double rx = dx * Math.cos(yaw) + dz * Math.sin(yaw);
                double fz = -dx * Math.sin(yaw) + dz * Math.cos(yaw);
                double ang = Math.atan2(-rx, fz);
                double ex = gw / 2.0 + Math.sin(ang) * gw, ey = gh / 2.0 - Math.cos(ang) * gh;
                x = (int) Math.max(4, Math.min(gw - tw - 4, ex - tw / 2.0));
                y = (int) Math.max(4, Math.min(gh - 16, ey));
                text = "› " + text;
                tw = mc.font.width(text);
            }
            dev.basehunter.gui.Theme.rrect(g, x - 4, y - 2, x + tw + 4, y + 10, 3, 0xC0101012);
            g.text(mc.font, text, x, y, 0xFFF4F4F5, false);
        }
    }
}
