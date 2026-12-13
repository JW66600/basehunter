package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.modules.render.EntityFilter;
import dev.basehunter.settings.*;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;
import java.util.Random;

public class KillAura extends Module {
    public enum Priority { Closest, LowestHealth, ClosestAngle }
    public enum Rotation { None, Snap, Smooth }

    private final SettingGroup sgTargets = settings.getDefaultGroup();
    private final SettingGroup sgTiming = settings.createGroup("Timing");
    private final SettingGroup sgRotate = settings.createGroup("Rotation");

    // Targets
    private final Setting<Double> range = sgTargets.add(new DoubleSetting.Builder().name("range").defaultValue(3.6).min(1).sliderMax(6).build());
    private final Setting<Boolean> players = sgTargets.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> hostiles = sgTargets.add(new BoolSetting.Builder().name("hostiles").defaultValue(true).build());
    private final Setting<Boolean> passives = sgTargets.add(new BoolSetting.Builder().name("passives").defaultValue(false).build());
    private final Setting<Priority> priority = sgTargets.add(new EnumSetting.Builder<Priority>().name("priority").defaultValue(Priority.Closest).build());
    private final Setting<Integer> fov = sgTargets.add(new IntSetting.Builder().name("fov").description("Only attack inside this view angle (360 = all around).").defaultValue(360).range(10, 360).build());
    private final Setting<Boolean> throughWalls = sgTargets.add(new BoolSetting.Builder().name("through-walls").description("Hit targets you can't see.").defaultValue(false).build());
    private final Setting<Boolean> ignoreInvisible = sgTargets.add(new BoolSetting.Builder().name("ignore-invisible").defaultValue(false).build());
    private final Setting<Boolean> ignoreNaked = sgTargets.add(new BoolSetting.Builder().name("ignore-naked-players").description("Skip players with no armor (often new players or bots).").defaultValue(false).build());
    private final Setting<Boolean> onlyWeapon = sgTargets.add(new BoolSetting.Builder().name("only-with-weapon").description("Only attack while holding a sword or axe.").defaultValue(false).build());

    // Timing
    private final Setting<Boolean> waitCooldown = sgTiming.add(new BoolSetting.Builder().name("wait-for-cooldown").description("Hit at full attack charge (best damage, looks normal).").defaultValue(true).build());
    private final Setting<Double> cooldownThreshold = sgTiming.add(new DoubleSetting.Builder().name("charge").description("Attack charge needed (1 = full).").defaultValue(0.95).min(0.5).max(1).sliderRange(0.5, 1).visible(waitCooldown::get).build());
    private final Setting<Integer> minCps = sgTiming.add(new IntSetting.Builder().name("min-cps").description("Clicks per second when not waiting for cooldown.").defaultValue(8).range(1, 20).visible(() -> !waitCooldown.get()).build());
    private final Setting<Integer> maxCps = sgTiming.add(new IntSetting.Builder().name("max-cps").defaultValue(12).range(1, 20).visible(() -> !waitCooldown.get()).build());
    private final Setting<Integer> randomDelay = sgTiming.add(new IntSetting.Builder().name("random-extra-ticks").description("Adds 0..N random ticks between hits so the timing isn't perfect.").defaultValue(1).range(0, 5).build());
    private final Setting<Boolean> pauseOnEat = sgTiming.add(new BoolSetting.Builder().name("pause-while-eating").defaultValue(true).build());
    private final Setting<Boolean> pauseInScreens = sgTiming.add(new BoolSetting.Builder().name("pause-in-menus").defaultValue(true).build());
    private final Setting<Boolean> swing = sgTiming.add(new BoolSetting.Builder().name("swing-hand").defaultValue(true).build());

    // Rotation
    private final Setting<Rotation> rotation = sgRotate.add(new EnumSetting.Builder<Rotation>().name("rotation").description("Smooth turns your view gradually, which looks the most human.").defaultValue(Rotation.Smooth).build());
    private final Setting<Integer> turnSpeed = sgRotate.add(new IntSetting.Builder().name("turn-speed").description("Max degrees per tick in Smooth mode.").defaultValue(45).range(5, 180).visible(() -> rotation.get() == Rotation.Smooth).build());
    private final Setting<Integer> aimTolerance = sgRotate.add(new IntSetting.Builder().name("aim-tolerance").description("Only hit once you're looking within this many degrees of the target.").defaultValue(25).range(1, 180).visible(() -> rotation.get() == Rotation.Smooth).build());

    private final Random random = new Random();
    private Entity target;
    private int delay;

    public KillAura() {
        super(Category.Combat, "kill-aura", "Attacks entities around you. Never hits friends (.friend add).");
    }

    private float[] anglesTo(Entity e) {
        double dx = e.getX() - mc.player.getX();
        double dy = (e.getY() + e.getBbHeight() / 2) - mc.player.getEyeY();
        double dz = e.getZ() - mc.player.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return new float[]{yaw, pitch};
    }

    private float angleDiff(Entity e) {
        float[] a = anglesTo(e);
        return Math.abs(Mth.wrapDegrees(a[0] - mc.player.getYRot())) + Math.abs(a[1] - mc.player.getXRot()) / 2;
    }

    private boolean valid(Entity e) {
        if (!(e instanceof LivingEntity le) || !le.isAlive() || EntityFilter.isSelf(e)) return false;
        if (mc.player.distanceTo(e) > range.get()) return false;
        if (ignoreInvisible.get() && e.isInvisible()) return false;
        if (!throughWalls.get() && !mc.player.hasLineOfSight(e)) return false;
        if (fov.get() < 360 && Math.abs(Mth.wrapDegrees(anglesTo(e)[0] - mc.player.getYRot())) > fov.get() / 2f) return false;
        boolean ok = switch (EntityFilter.kind(e)) {
            case PLAYER -> players.get();
            case HOSTILE -> hostiles.get();
            case PASSIVE -> passives.get();
            default -> false;
        };
        if (ok && ignoreNaked.get() && e instanceof Player p && p.getArmorValue() == 0) return false;
        return ok;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (pauseOnEat.get() && mc.player.isUsingItem()) return;
        if (pauseInScreens.get() && mc.gui.screen() != null) return;
        var held = mc.player.getMainHandItem();
        if (onlyWeapon.get() && !held.is(ItemTags.SWORDS) && !held.is(ItemTags.AXES)) return;

        Comparator<Entity> cmp = switch (priority.get()) {
            case Closest -> Comparator.comparingDouble(e -> mc.player.distanceTo(e));
            case LowestHealth -> Comparator.comparingDouble(e -> ((LivingEntity) e).getHealth());
            case ClosestAngle -> Comparator.comparingDouble(this::angleDiff);
        };
        target = null;
        for (Entity e : mc.level.entitiesForRendering()) if (!dev.basehunter.util.FakeEntities.is(e) && valid(e) && (target == null || cmp.compare(e, target) < 0)) target = e;
        if (target == null) return;

        boolean aimed = true;
        if (rotation.get() != Rotation.None) {
            float[] a = anglesTo(target);
            if (rotation.get() == Rotation.Snap) {
                mc.player.setYRot(a[0]);
                mc.player.setXRot(a[1]);
            } else {
                float max = turnSpeed.get() * (0.85f + random.nextFloat() * 0.3f);
                float dy = Mth.clamp(Mth.wrapDegrees(a[0] - mc.player.getYRot()), -max, max);
                float dp = Mth.clamp(a[1] - mc.player.getXRot(), -max, max);
                mc.player.setYRot(mc.player.getYRot() + dy);
                mc.player.setXRot(Mth.clamp(mc.player.getXRot() + dp, -90, 90));
                aimed = angleDiff(target) <= aimTolerance.get();
            }
        }

        if (delay > 0) { delay--; return; }
        if (!aimed) return;
        if (waitCooldown.get()) {
            if (mc.player.getAttackStrengthScale(0.5f) < cooldownThreshold.get()) return;
            delay = randomDelay.get() > 0 ? random.nextInt(randomDelay.get() + 1) : 0;
        } else {
            int lo = Math.min(minCps.get(), maxCps.get()), hi = Math.max(minCps.get(), maxCps.get());
            int cps = lo + (hi > lo ? random.nextInt(hi - lo + 1) : 0);
            delay = Math.max(0, Math.round(20f / cps) - 1) + (randomDelay.get() > 0 ? random.nextInt(randomDelay.get() + 1) : 0);
        }
        mc.gameMode.attack(mc.player, target);
        if (swing.get()) mc.player.swing(InteractionHand.MAIN_HAND);
    }

    @Override
    public String getInfoString() { return target == null ? null : target.getName().getString(); }

    public Entity getTarget() { return target; }
}
