package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import dev.basehunter.util.Color;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws entity hitboxes, eye height and look direction, coloured by whether they're inside your attack reach.
 * Optional ring on the ground showing your reach. Visual only: hitboxes are not changed.
 */
public class Hitboxes extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> players = sg.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> mobs = sg.add(new BoolSetting.Builder().name("mobs").defaultValue(true).build());
    private final Setting<Boolean> others = sg.add(new BoolSetting.Builder().name("other-entities").description("Items, minecarts, crystals, etc.").defaultValue(false).build());
    private final Setting<Integer> range = sg.add(new IntSetting.Builder().name("range").defaultValue(24).range(4, 128).build());
    private final Setting<Boolean> look = sg.add(new BoolSetting.Builder().name("look-vector").description("Line showing where they're looking.").defaultValue(true).build());
    private final Setting<Boolean> eyes = sg.add(new BoolSetting.Builder().name("eye-height").defaultValue(true).build());
    private final Setting<Boolean> reachRing = sg.add(new BoolSetting.Builder().name("reach-ring").description("Circle on the ground at your attack reach.").defaultValue(true).build());
    private final Setting<SettingColor> inReach = sg.add(new ColorSetting.Builder().name("in-reach-color").defaultValue(new SettingColor(110, 255, 140, 200)).build());
    private final Setting<SettingColor> outReach = sg.add(new ColorSetting.Builder().name("out-of-reach-color").defaultValue(new SettingColor(255, 255, 255, 120)).build());

    public Hitboxes() { super(Category.Combat, "hitboxes", "Shows hitboxes, look direction and your reach (green = you can hit it)."); }

    private double reach() { return mc.player.entityInteractionRange(); }

    @EventHandler
    private void onRender(Render3DEvent event) {
        double reach = reach();
        Vec3 eye = mc.player.getEyePosition(event.tickDelta);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player || dev.basehunter.util.FakeEntities.is(e)) continue;
            boolean ok = e instanceof Player ? players.get() : e instanceof LivingEntity ? mobs.get() : others.get();
            if (!ok || e.distanceTo(mc.player) > range.get()) continue;
            double dx = Mth.lerp(event.tickDelta, e.xOld, e.getX()) - e.getX();
            double dy = Mth.lerp(event.tickDelta, e.yOld, e.getY()) - e.getY();
            double dz = Mth.lerp(event.tickDelta, e.zOld, e.getZ()) - e.getZ();
            AABB box = e.getBoundingBox().move(dx, dy, dz);
            Vec3 closest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
            SettingColor c = eye.distanceTo(closest) <= reach ? inReach.get() : outReach.get();
            event.renderer.box(box, Color.CLEAR, c, ShapeMode.Lines, 0);
            if (e instanceof LivingEntity le) {
                double ey = box.minY + le.getEyeHeight();
                if (eyes.get()) event.renderer.line(box.minX, ey, box.minZ, box.maxX, ey, box.minZ, c);
                if (eyes.get()) event.renderer.line(box.minX, ey, box.maxZ, box.maxX, ey, box.maxZ, c);
                if (look.get()) {
                    Vec3 v = le.getViewVector(event.tickDelta).scale(1.6);
                    double cx = (box.minX + box.maxX) / 2, cz = (box.minZ + box.maxZ) / 2;
                    event.renderer.line(cx, ey, cz, cx + v.x, ey + v.y, cz + v.z, c);
                }
            }
        }
        if (reachRing.get()) {
            double px = Mth.lerp(event.tickDelta, mc.player.xOld, mc.player.getX());
            double py = Mth.lerp(event.tickDelta, mc.player.yOld, mc.player.getY()) + 0.02;
            double pz = Mth.lerp(event.tickDelta, mc.player.zOld, mc.player.getZ());
            int seg = 64;
            for (int i = 0; i < seg; i++) {
                double a1 = Math.PI * 2 * i / seg, a2 = Math.PI * 2 * (i + 1) / seg;
                event.renderer.line(px + Math.cos(a1) * reach, py, pz + Math.sin(a1) * reach, px + Math.cos(a2) * reach, py, pz + Math.sin(a2) * reach, outReach.get());
            }
        }
    }
}
