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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

public class AimAssist extends Module {
    public enum AimPoint { Head, Neck, Chest, Body, Closest }
    public enum Priority { Angle, Distance, Health }

    private final SettingGroup sgTarget = settings.getDefaultGroup();
    private final SettingGroup sgAim = settings.createGroup("Aim");
    private final SettingGroup sgHuman = settings.createGroup("Humanize");

    private final Setting<Double> range = sgTarget.add(new DoubleSetting.Builder().name("range").defaultValue(5).min(1).sliderMax(10).build());
    private final Setting<Integer> fov = sgTarget.add(new IntSetting.Builder().name("fov").description("Only targets within this cone in front of you.").defaultValue(100).range(10, 360).build());
    private final Setting<Priority> priority = sgTarget.add(new EnumSetting.Builder<Priority>().name("priority").defaultValue(Priority.Angle).build());
    private final Setting<Boolean> players = sgTarget.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> mobs = sgTarget.add(new BoolSetting.Builder().name("hostiles").defaultValue(false).build());
    private final Setting<Boolean> sticky = sgTarget.add(new BoolSetting.Builder().name("sticky").description("Keep the same target until it leaves range or fov.").defaultValue(true).build());
    private final Setting<Boolean> throughWalls = sgTarget.add(new BoolSetting.Builder().name("through-walls").defaultValue(false).build());
    private final Setting<Boolean> onlyClicking = sgTarget.add(new BoolSetting.Builder().name("only-while-attacking").description("Only aims while you hold the attack button.").defaultValue(false).build());
    private final Setting<Boolean> onlyWeapon = sgTarget.add(new BoolSetting.Builder().name("only-with-weapon").description("Only while holding a sword, axe, mace or trident.").defaultValue(false).build());

    private final Setting<Double> speed = sgAim.add(new DoubleSetting.Builder().name("smoothness").description("Lower = smoother and slower, higher = snappier.").defaultValue(8).min(0.5).max(40).sliderRange(0.5, 30).build());
    private final Setting<Double> maxSpeed = sgAim.add(new DoubleSetting.Builder().name("max-deg-per-sec").description("Hard cap on turn speed.").defaultValue(540).min(30).max(2000).sliderRange(30, 1500).build());
    private final Setting<AimPoint> aimPoint = sgAim.add(new EnumSetting.Builder<AimPoint>().name("aim-point").defaultValue(AimPoint.Chest).build());
    private final Setting<Boolean> vertical = sgAim.add(new BoolSetting.Builder().name("vertical").defaultValue(true).build());
    private final Setting<Double> verticalSpeed = sgAim.add(new DoubleSetting.Builder().name("vertical-speed").description("Pitch speed compared to yaw.").defaultValue(0.6).min(0).max(1.5).sliderRange(0, 1.5).visible(vertical::get).build());
    private final Setting<Double> deadzone = sgAim.add(new DoubleSetting.Builder().name("deadzone").description("Stop pulling once this close (degrees). Stops shaking on target.").defaultValue(1.5).min(0).max(10).sliderRange(0, 10).build());
    private final Setting<Boolean> predict = sgAim.add(new BoolSetting.Builder().name("predict-movement").description("Lead moving targets a little.").defaultValue(true).build());

    private final Setting<Boolean> mouseSnap = sgHuman.add(new BoolSetting.Builder().name("mouse-grid").description("Round turns to your mouse sensitivity steps, like real mouse input.").defaultValue(true).build());
    private final Setting<Double> jitter = sgHuman.add(new DoubleSetting.Builder().name("aim-wobble").description("Slow random drift of the aim point (blocks).").defaultValue(0.08).min(0).max(0.5).sliderRange(0, 0.5).build());
    private final Setting<Boolean> pauseOnMouse = sgHuman.add(new BoolSetting.Builder().name("yield-to-mouse").description("Back off for a moment while you move the mouse yourself.").defaultValue(true).build());

    private Entity target;
    private long lastNanos;
    private float lastYaw, lastPitch;
    private long mouseOverrideUntil;
    private double wobT;
    private final Random random = new Random();
    private final double wobSeedX = random.nextDouble() * 100, wobSeedY = random.nextDouble() * 100;

    public AimAssist() {
        super(Category.Combat, "aim-assist", "Smooth per-frame aimlock toward the nearest target.");
    }

    @Override
    public void onActivate() { target = null; lastNanos = 0; }

    @EventHandler
    private void onFrame(Render3DEvent event) {
        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0 : Math.min((now - lastNanos) / 1e9, 0.1);
        lastNanos = now;
        if (mc.player == null || mc.gui.screen() != null) return;

        // Detect manual mouse movement since our last frame.
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
        if (pauseOnMouse.get() && dt > 0 && (Math.abs(Mth.wrapDegrees(yaw - lastYaw)) > 4 || Math.abs(pitch - lastPitch) > 4)) mouseOverrideUntil = now + 150_000_000L;

        boolean allowed = !(onlyClicking.get() && !mc.options.keyAttack.isDown()) && !(onlyWeapon.get() && !holdingWeapon());
        if (!allowed || dt == 0) { target = null; remember(); return; }

        if (!sticky.get() || !valid(target, event.tickDelta)) target = findTarget(event.tickDelta);
        if (target == null || now < mouseOverrideUntil) { remember(); return; }

        float[] a = SmoothAim.anglesTo(mc.player.getEyePosition(event.tickDelta), aimPos(target, event.tickDelta, dt));
        if (!vertical.get()) a[1] = mc.player.getXRot();
        if (SmoothAim.diff(a) > deadzone.get())
            SmoothAim.step(a, speed.get(), maxSpeed.get(), vertical.get() ? verticalSpeed.get() : 0, dt, mouseSnap.get());
        remember();
    }

    private void remember() {
        if (mc.player == null) return;
        lastYaw = mc.player.getYRot();
        lastPitch = mc.player.getXRot();
    }

    private boolean holdingWeapon() {
        var s = mc.player.getMainHandItem();
        return s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.AXES)
            || s.is(net.minecraft.world.item.Items.MACE) || s.is(net.minecraft.world.item.Items.TRIDENT);
    }

    private Vec3 aimPos(Entity e, float pt, double dt) {
        Vec3 base = e.getPosition(pt);
        double h = e.getBbHeight();
        Vec3 p = switch (aimPoint.get()) {
            case Head -> base.add(0, h * 0.9, 0);
            case Neck -> base.add(0, h * 0.8, 0);
            case Chest -> base.add(0, h * 0.65, 0);
            case Body -> base.add(0, h * 0.45, 0);
            case Closest -> {
                Vec3 eye = mc.player.getEyePosition(pt);
                AABB bb = e.getBoundingBox().deflate(0.05);
                yield new Vec3(Mth.clamp(eye.x, bb.minX, bb.maxX), Mth.clamp(eye.y, bb.minY, bb.maxY), Mth.clamp(eye.z, bb.minZ, bb.maxZ));
            }
        };
        if (predict.get()) {
            Vec3 v = e.getDeltaMovement();
            p = p.add(v.x * 1.5, 0, v.z * 1.5);
        }
        if (jitter.get() > 0) {
            wobT += dt * 0.7;
            double j = jitter.get();
            p = p.add(Math.sin(wobT + wobSeedX) * Math.cos(wobT * 1.3) * j, Math.sin(wobT * 0.9 + wobSeedY) * j * 0.6, Math.cos(wobT * 1.1 + wobSeedX) * j);
        }
        return p;
    }

    private boolean valid(Entity e, float pt) {
        if (!(e instanceof LivingEntity le) || !le.isAlive() || e.isRemoved() || EntityFilter.isSelf(e)) return false;
        if (mc.player.distanceTo(e) > range.get()) return false;
        if (e instanceof Player p && Friends.isFriend(p)) return false;
        var k = EntityFilter.kind(e);
        if (!((k == EntityFilter.Kind.PLAYER && players.get()) || (k == EntityFilter.Kind.HOSTILE && mobs.get()))) return false;
        float[] a = SmoothAim.anglesTo(mc.player.getEyePosition(pt), e.getPosition(pt).add(0, e.getBbHeight() * 0.6, 0));
        if (Math.abs(Mth.wrapDegrees(a[0] - mc.player.getYRot())) > fov.get() / 2f) return false;
        return throughWalls.get() || mc.player.hasLineOfSight(e);
    }

    private Entity findTarget(float pt) {
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (!valid(e, pt)) continue;
            double score = switch (priority.get()) {
                case Angle -> SmoothAim.diff(SmoothAim.anglesTo(mc.player.getEyePosition(pt), e.getPosition(pt).add(0, e.getBbHeight() * 0.6, 0)));
                case Distance -> mc.player.distanceTo(e);
                case Health -> ((LivingEntity) e).getHealth();
            };
            if (score < bestScore) { bestScore = score; best = e; }
        }
        return best;
    }

    @Override
    public String getInfoString() { return target == null ? null : target.getName().getString(); }
}
