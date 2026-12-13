package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.Waypoints;

public class WaypointsModule extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> beam = sgGeneral.add(new BoolSetting.Builder().name("beam").defaultValue(true).build());
    private final Setting<Boolean> tracers = sgGeneral.add(new BoolSetting.Builder().name("tracers").defaultValue(false).build());
    private final Setting<Integer> maxDistance = sgGeneral.add(new IntSetting.Builder().name("max-distance").defaultValue(10000).min(64).sliderMax(50000).build());
    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 215, 0, 255)).build());

    public WaypointsModule() {
        super(Category.Render, "waypoints", "Renders your waypoints (.wp add <name>) and base finds.");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;
        int bottom = mc.level.getMinY(), top = bottom + mc.level.dimensionType().height();
        for (Waypoints.Waypoint w : Waypoints.current(Dims.name(mc.level))) {
            double d = Math.hypot(w.x() - mc.player.getX(), w.z() - mc.player.getZ());
            if (d > maxDistance.get()) continue;
            double x = w.x() + 0.5, z = w.z() + 0.5;
            if (beam.get()) event.renderer.line(x, bottom, z, x, top, z, color.get());
            event.renderer.boxLines(w.x(), w.y(), w.z(), w.x() + 1, w.y() + 2, w.z() + 1, color.get(), 0);
            if (tracers.get()) event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, x, w.y() + 1, z, color.get());
        }
    }
}
