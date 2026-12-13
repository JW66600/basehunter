package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.modules.render.EntityFilter;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import dev.basehunter.util.SmoothAim;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** While you draw a bow, smoothly aims ahead of and above the target so the arrow lands, gravity included. */
public class BowAimbot extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder().name("range").defaultValue(60).min(5).sliderMax(120).build());
    private final Setting<Integer> fov = sgGeneral.add(new IntSetting.Builder().name("fov").defaultValue(120).range(10, 360).build());
    private final Setting<Boolean> players = sgGeneral.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> mobs = sgGeneral.add(new BoolSetting.Builder().name("hostiles").defaultValue(true).build());
    private final Setting<Double> smooth = sgGeneral.add(new DoubleSetting.Builder().name("smoothness").defaultValue(10).min(1).max(40).sliderRange(1, 40).build());
    private final Setting<Boolean> predict = sgGeneral.add(new BoolSetting.Builder().name("predict-movement").defaultValue(true).build());

    private long last;

    public BowAimbot() {
        super(Category.Combat, "bow-aimbot", "Aims your bow at the nearest target, with arrow drop and lead.");
    }

    @EventHandler
    private void onFrame(Render3DEvent event) {
        long now = System.nanoTime();
        double dt = last == 0 ? 0 : Math.min((now - last) / 1e9, 0.1);
        last = now;
        if (mc.player == null || mc.gui.screen() != null || dt == 0) return;
        if (!mc.player.isUsingItem() || !mc.player.getUseItem().is(Items.BOW)) return;

        Entity t = target(event.tickDelta);
        if (t == null) return;
        float power = BowItem.getPowerForTime(mc.player.getTicksUsingItem());
        double v = Math.max(0.3, power * 3.0);
        Vec3 eye = mc.player.getEyePosition(event.tickDelta);
        Vec3 aim = t.getPosition(event.tickDelta).add(0, t.getBbHeight() * 0.5, 0);
        if (predict.get()) {
            double flight = eye.distanceTo(aim) / v; // ticks, roughly
            Vec3 m = t.getDeltaMovement();
            aim = aim.add(m.x * flight, 0, m.z * flight);
        }
        double dx = aim.x - eye.x, dz = aim.z - eye.z, dy = aim.y - eye.y;
        double d = Math.sqrt(dx * dx + dz * dz);
        double g = 0.05;
        double root = v * v * v * v - g * (g * d * d + 2 * dy * v * v);
        if (root < 0) return; // out of reach at this draw strength
        float pitch = (float) -Math.toDegrees(Math.atan((v * v - Math.sqrt(root)) / (g * d)));
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        SmoothAim.step(new float[]{yaw, pitch}, smooth.get(), 1200, 1.0, dt, true);
    }

    private Entity target(float pt) {
        Entity best = null;
        double bestAng = Double.MAX_VALUE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (!(e instanceof LivingEntity le) || !le.isAlive() || EntityFilter.isSelf(e) || mc.player.distanceTo(e) > range.get()) continue;
            if (e instanceof Player p && Friends.isFriend(p)) continue;
            var k = EntityFilter.kind(e);
            if (!((k == EntityFilter.Kind.PLAYER && players.get()) || (k == EntityFilter.Kind.HOSTILE && mobs.get()))) continue;
            if (!mc.player.hasLineOfSight(e)) continue;
            float[] a = SmoothAim.anglesTo(mc.player.getEyePosition(pt), e.getPosition(pt));
            double ang = Math.abs(Mth.wrapDegrees(a[0] - mc.player.getYRot()));
            if (ang > fov.get() / 2.0) continue;
            if (ang < bestAng) { bestAng = ang; best = e; }
        }
        return best;
    }
}
