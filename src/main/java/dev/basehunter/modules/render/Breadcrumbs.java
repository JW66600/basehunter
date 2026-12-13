package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

/** Draws the path you've travelled, so you can see which areas you already searched. */
public class Breadcrumbs extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> spacing = sgGeneral.add(new IntSetting.Builder().name("point-spacing").description("Blocks between points.").defaultValue(8).min(1).sliderMax(64).build());
    private final Setting<Integer> maxPoints = sgGeneral.add(new IntSetting.Builder().name("max-points").defaultValue(5000).min(100).sliderMax(50000).build());
    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(0, 255, 160, 200)).build());

    private final Deque<Vec3> points = new ArrayDeque<>();

    public Breadcrumbs() {
        super(Category.Render, "breadcrumbs", "Draws a line along the path you've travelled.");
    }

    @Override
    public void onDeactivate() { points.clear(); }

    @EventHandler
    private void onLeave(GameLeftEvent event) { points.clear(); }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Vec3 pos = mc.player.position();
        if (points.isEmpty() || points.peekLast().distanceTo(pos) >= spacing.get()) {
            points.addLast(pos);
            while (points.size() > maxPoints.get()) points.removeFirst();
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        Vec3 prev = null;
        for (Vec3 p : points) {
            if (prev != null && prev.distanceTo(p) < 200) event.renderer.line(prev.x, prev.y + 0.1, prev.z, p.x, p.y + 0.1, p.z, color.get());
            prev = p;
        }
    }
}
