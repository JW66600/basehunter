package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.SmoothAim;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * Crystal PvP aura: finds the enemy, picks the obsidian/bedrock spot that hurts them most and you least,
 * places a crystal there and breaks crystals as soon as they appear. Damage numbers are estimates
 * (armor and toughness are counted; protection enchantments and the server's difficulty are approximated).
 */
public class AutoCrystal extends Module {
    public enum Switch { None, Normal, Silent }
    public enum Difficulty { Easy, Normal, Hard }
    public enum Rotate { None, Smooth }
    public enum AfterKill { WaitForRebind, Disable, KeepGoing }
    public enum Speed { Legit, Normal, Fast, Max, Custom }
    //                          place/s break/s var%  reactMin reactMax hesitate%
    private static final double[][] PRESETS = {
        {6, 6, 25, 180, 320, 6},   // Legit
        {10, 10, 15, 120, 240, 3}, // Normal
        {16, 16, 8, 50, 120, 1},   // Fast
        {20, 20, 0, 0, 0, 0},      // Max
    };

    private final SettingGroup sgTarget = settings.getDefaultGroup();
    private final SettingGroup sgSpeed = settings.createGroup("Speed");
    private final SettingGroup sgPlace = settings.createGroup("Place");
    private final SettingGroup sgBreak = settings.createGroup("Break");
    private final SettingGroup sgDamage = settings.createGroup("Damage");
    private final SettingGroup sgHuman = settings.createGroup("Humanize");
    private final SettingGroup sgKill = settings.createGroup("After Kill");
    private final SettingGroup sgRender = settings.createGroup("Render");
    private final SettingGroup sgLock = settings.createGroup("Crystal Lock");
    private final SettingGroup sgHold = settings.createGroup("Hold Mode");

    // Speed
    private final Setting<Speed> speed = sgSpeed.add(new EnumSetting.Builder<Speed>().name("speed")
        .description("Legit 6/s, Normal 10/s, Fast 16/s, Max 20/s (every tick, no hesitation). Custom unlocks the sliders below.").defaultValue(Speed.Normal).build());
    private final Setting<Double> placeSpeed = sgSpeed.add(new DoubleSetting.Builder().name("place-speed").description("Crystals placed per second.").defaultValue(10).min(1).max(20).sliderRange(1, 20).visible(this::custom).build());
    private final Setting<Double> breakSpeed = sgSpeed.add(new DoubleSetting.Builder().name("break-speed").description("Crystals popped per second.").defaultValue(10).min(1).max(20).sliderRange(1, 20).visible(this::custom).build());
    private final Setting<Integer> speedVariation = sgSpeed.add(new IntSetting.Builder().name("speed-variation").description("Randomly makes each click up to this % faster or slower, so it isn't robotic.").defaultValue(15).range(0, 50).visible(this::custom).build());
    private final Setting<Boolean> speedOnHold = sgSpeed.add(new BoolSetting.Builder().name("apply-to-hold-mode").description("Use these speeds for hold-right-click too (off = hold mode always goes max speed).").defaultValue(true).build());

    // Targeting
    private final Setting<Double> targetRange = sgTarget.add(new DoubleSetting.Builder().name("target-range").defaultValue(10).min(3).sliderMax(16).build());
    private final Setting<Boolean> targetPlayers = sgTarget.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> targetMobs = sgTarget.add(new BoolSetting.Builder().name("hostile-mobs").defaultValue(false).build());
    private final Setting<Boolean> ignoreNaked = sgTarget.add(new BoolSetting.Builder().name("ignore-naked").description("Skip players with no armor.").defaultValue(false).build());
    private final Setting<Boolean> pauseEating = sgTarget.add(new BoolSetting.Builder().name("pause-while-eating").defaultValue(true).build());
    private final Setting<Boolean> pauseMining = sgTarget.add(new BoolSetting.Builder().name("pause-while-mining").defaultValue(false).build());

    // Place
    private final Setting<Boolean> place = sgPlace.add(new BoolSetting.Builder().name("place").defaultValue(true).build());
    private final Setting<Double> placeRange = sgPlace.add(new DoubleSetting.Builder().name("place-range").defaultValue(4.5).min(1).sliderMax(6).build());
    private final Setting<Double> placeWallsRange = sgPlace.add(new DoubleSetting.Builder().name("walls-range").description("Max range when the spot isn't visible.").defaultValue(3.5).min(0).sliderMax(6).build());
    private final Setting<Boolean> oneTwelve = sgPlace.add(new BoolSetting.Builder().name("1.12-placement").description("Require two air blocks above (old servers).").defaultValue(false).build());
    private final Setting<Switch> autoSwitch = sgPlace.add(new EnumSetting.Builder<Switch>().name("auto-switch").description("Normal: switch to crystals. Silent: switch, place and switch back in the same tick.").defaultValue(Switch.Normal).build());

    // Break
    private final Setting<Boolean> doBreak = sgBreak.add(new BoolSetting.Builder().name("break").defaultValue(true).build());
    private final Setting<Double> breakRange = sgBreak.add(new DoubleSetting.Builder().name("break-range").defaultValue(4.5).min(1).sliderMax(6).build());
    private final Setting<Boolean> instantBreak = sgBreak.add(new BoolSetting.Builder().name("instant-break").description("Hit a crystal the moment the server spawns it (fastest).").defaultValue(true).build());
    private final Setting<Boolean> onlyOwn = sgBreak.add(new BoolSetting.Builder().name("only-break-own").description("Only break crystals you placed (safer).").defaultValue(false).build());
    private final Setting<Boolean> antiWeakness = sgBreak.add(new BoolSetting.Builder().name("anti-weakness").description("Swap to a sword/axe to break when you have Weakness.").defaultValue(true).build());

    // Damage
    private final Setting<Double> minDamage = sgDamage.add(new DoubleSetting.Builder().name("min-damage").description("Minimum damage to the target.").defaultValue(6).min(0).sliderMax(36).build());
    private final Setting<Double> maxSelf = sgDamage.add(new DoubleSetting.Builder().name("max-self-damage").defaultValue(8).min(0).sliderMax(36).build());
    private final Setting<Boolean> antiSuicide = sgDamage.add(new BoolSetting.Builder().name("anti-suicide").description("Never place or break if it could kill you.").defaultValue(true).build());
    private final Setting<Double> facePlaceHealth = sgDamage.add(new DoubleSetting.Builder().name("face-place-health").description("Ignore min-damage when the target is at or below this health.").defaultValue(8).min(0).sliderMax(36).build());
    private final Setting<Integer> facePlaceArmor = sgDamage.add(new IntSetting.Builder().name("face-place-armor").description("Ignore min-damage when their lowest armor piece is under this %.").defaultValue(15).range(0, 100).build());
    private final Setting<Difficulty> difficulty = sgDamage.add(new EnumSetting.Builder<Difficulty>().name("server-difficulty").description("Crystals hit players harder on Hard. Most anarchy servers are Hard.").defaultValue(Difficulty.Hard).build());

    // Humanize
    private final Setting<Rotate> rotate = sgHuman.add(new EnumSetting.Builder<Rotate>().name("rotate").description("Smooth: really turns your camera onto each spot before clicking, like a player.").defaultValue(Rotate.Smooth).build());
    private final Setting<Double> rotSpeed = sgHuman.add(new DoubleSetting.Builder().name("aim-smoothness").description("Lower = smoother, higher = snappier.").defaultValue(14).min(1).max(40).sliderRange(1, 40).visible(() -> rotate.get() == Rotate.Smooth).build());
    private final Setting<Double> rotMax = sgHuman.add(new DoubleSetting.Builder().name("max-deg-per-sec").defaultValue(720).min(60).max(2000).sliderRange(60, 1500).visible(() -> rotate.get() == Rotate.Smooth).build());
    private final Setting<Double> tolerance = sgHuman.add(new DoubleSetting.Builder().name("click-tolerance").description("Only click once your aim is this close (degrees).").defaultValue(9).min(1).max(45).sliderRange(1, 45).visible(() -> rotate.get() == Rotate.Smooth).build());
    private final Setting<Integer> reactionMin = sgHuman.add(new IntSetting.Builder().name("reaction-min-ms").description("Delay before the first crystal on a new target.").defaultValue(120).range(0, 1000).sliderRange(0, 600).visible(this::custom).build());
    private final Setting<Integer> reactionMax = sgHuman.add(new IntSetting.Builder().name("reaction-max-ms").defaultValue(240).range(0, 1000).sliderRange(0, 600).visible(this::custom).build());
    private final Setting<Integer> missChance = sgHuman.add(new IntSetting.Builder().name("hesitate-chance").description("% chance to skip a click now and then.").defaultValue(3).range(0, 40).visible(this::custom).build());

    // After kill
    private final Setting<AfterKill> afterKill = sgKill.add(new EnumSetting.Builder<AfterKill>().name("after-kill").description("WaitForRebind: stop until you release and press the key again (or toggle it). Protects their loot.").defaultValue(AfterKill.WaitForRebind).build());
    private final Setting<Boolean> killMessage = sgKill.add(new BoolSetting.Builder().name("kill-message").defaultValue(true).build());

    // Render
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder().name("render").defaultValue(true).build());
    private final Setting<SettingColor> color = sgRender.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 220)).build());
    private final Setting<Boolean> swing = sgRender.add(new BoolSetting.Builder().name("swing").defaultValue(true).build());

    // Crystal lock: after a crystal pops, no new pops for a while unless an enemy player is around
    private final Setting<Boolean> lockEnabled = sgLock.add(new BoolSetting.Builder().name("crystal-lock").description("After you pop a crystal, block popping another for a few seconds unless a non-friend player is nearby.").defaultValue(true).build());
    private final Setting<Double> lockSeconds = sgLock.add(new DoubleSetting.Builder().name("lock-seconds").defaultValue(5).min(0.5).max(60).sliderRange(1, 15).visible(lockEnabled::get).build());
    private final Setting<Integer> lockRange = sgLock.add(new IntSetting.Builder().name("enemy-range").description("A non-friend player this close lifts the lock. 0 = anywhere you can see players (whole render distance). Friends (middle-click) never lift it.").defaultValue(0).range(0, 256).sliderRange(0, 128).visible(lockEnabled::get).build());
    private final Setting<Boolean> lockManual = sgLock.add(new BoolSetting.Builder().name("lock-manual-hits").description("Also block your own left-clicks on crystals (works even when auto-crystal is off).").defaultValue(true).visible(lockEnabled::get).build());
    private final Setting<Boolean> lockNotify = sgLock.add(new BoolSetting.Builder().name("lock-message").description("Show the time left above your hotbar when a hit is blocked.").defaultValue(true).visible(lockEnabled::get).build());

    // Hold mode: hold right click on obsidian with crystals and it places + pops over and over
    private final Setting<Boolean> holdRc = sgHold.add(new BoolSetting.Builder().name("hold-right-click").description("Hold right click on obsidian/bedrock with crystals: places a crystal, pops it and repeats while you keep looking at the block.").defaultValue(true).build());
    private final Setting<Boolean> holdInstant = sgHold.add(new BoolSetting.Builder().name("hold-instant-pop").description("Pop the crystal the moment the server spawns it on your block (fastest).").defaultValue(true).visible(holdRc::get).build());
    private final Setting<Boolean> holdSafe = sgHold.add(new BoolSetting.Builder().name("hold-anti-suicide").description("Don't pop if the blast could kill you.").defaultValue(true).visible(holdRc::get).build());
    private final Setting<Boolean> holdOffhand = sgHold.add(new BoolSetting.Builder().name("hold-offhand").description("Also works with crystals in your offhand.").defaultValue(true).visible(holdRc::get).build());

    private BlockPos holdPos;

    private static AutoCrystal INSTANCE;
    private static long lastPopMs, lastLockMsg;
    private static boolean autoHit;

    private LivingEntity target;
    private BlockPos renderPos;
    private double renderDamage;
    private long nextPlaceAt, nextBreakAt;
    private boolean lockedOut;
    private LivingEntity lastTarget;
    private long reactUntil, lastFrame;
    private Vec3 aimAt;
    private int lastActionAge = 1000;
    private final Random random = new Random();
    private final java.util.Set<BlockPos> placed = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public AutoCrystal() {
        super(Category.Combat, "auto-crystal", "Crystal PvP: places and breaks end crystals on the best spot automatically.");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        lockedOut = false;
        lastTarget = null;
        lastFrame = 0;
    }

    @Override
    public void onDeactivate() {
        target = null;
        lastTarget = null;
        renderPos = null;
        aimAt = null;
        placed.clear();
    }

    private boolean custom() { return speed.get() == Speed.Custom; }
    private double preset(int i, double customValue) { return custom() ? customValue : PRESETS[speed.get().ordinal()][i]; }
    private double placePerSec() { return preset(0, placeSpeed.get()); }
    private double breakPerSec() { return preset(1, breakSpeed.get()); }
    private int reactLo() { return (int) preset(3, reactionMin.get()); }
    private int reactHi() { return (int) preset(4, reactionMax.get()); }
    private boolean hesitate() { double c = preset(5, missChance.get()); return c > 0 && random.nextInt(100) < c; }

    /** Nanoseconds until the next click at this rate, with the random variation applied. */
    private long interval(double perSec, boolean hold) {
        if (hold && !speedOnHold.get()) perSec = 20;
        double var = preset(2, speedVariation.get()) / 100.0;
        double f = var > 0 ? 1 + (random.nextDouble() * 2 - 1) * var : 1;
        return (long) (1e9 / perSec * f);
    }

    private static boolean ready(long at) { return System.nanoTime() >= at - 2_000_000L; }

    /** Schedules from the previous slot so tick rounding doesn't slow fractional speeds down. */
    private static long schedule(long prev, long interval) {
        long now = System.nanoTime();
        long base = prev + interval;
        return Math.max(base, now + interval / 2) > now + interval ? now + interval : Math.max(base, now + interval / 2);
    }

    /** True when the camera is close enough to the spot to click, or rotations are off. */
    private boolean aimedAt(Vec3 p) {
        if (rotate.get() == Rotate.None) return true;
        aimAt = p;
        return SmoothAim.diff(SmoothAim.anglesTo(mc.player.getEyePosition(), p)) <= tolerance.get();
    }

    private void onKill(LivingEntity dead) {
        if (afterKill.get() == AfterKill.KeepGoing || lockedOut) return;
        lockedOut = true;
        target = null;
        renderPos = null;
        aimAt = null;
        if (killMessage.get()) info("Killed (highlight)%s(default). %s", dead.getName().getString(),
            afterKill.get() == AfterKill.Disable || !holdMode ? "Turned off." : "Release and hold the key again to go again.");
        if (afterKill.get() == AfterKill.Disable || !holdMode) toggle();
    }

    // ---------- damage ----------

    private float crystalDamage(LivingEntity e, Vec3 crystal) {
        double dist = Math.sqrt(e.distanceToSqr(crystal));
        if (dist > 12) return 0;
        double exposure = ServerExplosion.getSeenPercent(crystal, e);
        double impact = (1 - dist / 12.0) * exposure;
        float dmg = (float) ((impact * impact + impact) / 2.0 * 7.0 * 12.0 + 1.0);
        if (e instanceof Player) {
            dmg = switch (difficulty.get()) {
                case Easy -> Math.min(dmg / 2f + 1f, dmg);
                case Normal -> dmg;
                case Hard -> dmg * 1.5f;
            };
        }
        var src = mc.level.damageSources().explosion(null, null);
        dmg = CombatRules.getDamageAfterAbsorb(e, dmg, src, (float) e.getArmorValue(), (float) e.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        // Rough blast-protection estimate: well-armored players usually wear protection gear.
        if (e.getArmorValue() >= 15) dmg *= 0.6f;
        return Math.max(0, dmg);
    }

    private float health(LivingEntity e) { return e.getHealth() + e.getAbsorptionAmount(); }

    private int lowestArmor(LivingEntity e) {
        int low = 100;
        for (var s : new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
            net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET}) {
            var a = e.getItemBySlot(s);
            if (a.isEmpty() || !a.isDamageableItem()) continue;
            low = Math.min(low, 100 - a.getDamageValue() * 100 / a.getMaxDamage());
        }
        return low;
    }

    private boolean worthIt(float targetDmg, float selfDmg) {
        if (antiSuicide.get() && selfDmg >= health(mc.player) - 1) return false;
        if (selfDmg > maxSelf.get()) return false;
        double needed = minDamage.get();
        if (health(target) <= facePlaceHealth.get() || lowestArmor(target) < facePlaceArmor.get()) needed = Math.min(needed, 1.5);
        return targetDmg >= needed && targetDmg > selfDmg * 0.8;
    }

    // ---------- targeting ----------

    private LivingEntity findTarget() {
        LivingEntity best = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (!(e instanceof LivingEntity le) || !le.isAlive() || e == mc.player || mc.player.distanceTo(e) > targetRange.get()) continue;
            if (e instanceof Player p) {
                if (!targetPlayers.get() || Friends.isFriend(p) || p.isCreative() || p.isSpectator()) continue;
                if (ignoreNaked.get() && p.getArmorValue() == 0) continue;
            } else if (!(targetMobs.get() && e instanceof net.minecraft.world.entity.monster.Enemy)) continue;
            if (best == null || health(le) < health(best) || (health(le) == health(best) && mc.player.distanceTo(e) < mc.player.distanceTo(best))) best = le;
        }
        return best;
    }

    // ---------- hold mode ----------

    private boolean holdingCrystal() {
        return mc.player.getMainHandItem().is(Items.END_CRYSTAL) || holdOffhand.get() && mc.player.getOffhandItem().is(Items.END_CRYSTAL);
    }

    private EndCrystal crystalOn(BlockPos base) {
        AABB box = new AABB(base.getX(), base.getY() + 1, base.getZ(), base.getX() + 1, base.getY() + 3, base.getZ() + 1);
        for (Entity e : mc.level.getEntities((Entity) null, box, en -> en instanceof EndCrystal && !en.isRemoved()))
            return (EndCrystal) e;
        return null;
    }

    private boolean holdSafeToPop(Vec3 pos) {
        return !holdSafe.get() || crystalDamage(mc.player, pos) < health(mc.player) - 1;
    }

    private void holdPop(EndCrystal c) {
        if (!holdSafeToPop(c.position())) return;
        autoHit = true;
        try { mc.gameMode.attack(mc.player, c); } finally { autoHit = false; }
        mc.player.swing(InteractionHand.MAIN_HAND);
        nextBreakAt = schedule(nextBreakAt, interval(breakPerSec(), true));
    }

    /** Runs the hold-right-click loop. True while it is in charge (auto targeting pauses). */
    private boolean holdTick() {
        holdPos = null;
        if (!holdRc.get() || mc.gui.screen() != null || !mc.options.keyUse.isDown() || !holdingCrystal()) return false;

        BlockPos base = null;
        EndCrystal crystal = null;
        var hr = mc.hitResult;
        if (hr instanceof net.minecraft.world.phys.EntityHitResult eh && eh.getEntity() instanceof EndCrystal c) {
            crystal = c;
            base = c.blockPosition().below();
        } else if (hr instanceof BlockHitResult bh && hr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            var st = mc.level.getBlockState(bh.getBlockPos());
            if (st.is(Blocks.OBSIDIAN) || st.is(Blocks.BEDROCK)) {
                base = bh.getBlockPos();
                crystal = crystalOn(base);
            }
        }
        if (base == null) return false;
        holdPos = base;
        renderPos = base;
        if (lockLeftMs() > 0) return true;

        if (crystal != null) {
            if (ready(nextBreakAt)) holdPop(crystal);
            return true;
        }
        if (ready(nextPlaceAt) && canPlaceOn(base)) {
            InteractionHand hand = mc.player.getMainHandItem().is(Items.END_CRYSTAL) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            Vec3 hitVec = hr instanceof BlockHitResult bh ? bh.getLocation() : Vec3.atCenterOf(base).add(0, 0.5, 0);
            Direction face = hr instanceof BlockHitResult bh ? bh.getDirection() : Direction.UP;
            mc.gameMode.useItemOn(mc.player, hand, new BlockHitResult(hitVec, face, base, false));
            mc.player.swing(hand);
            placed.add(base);
            nextPlaceAt = schedule(nextPlaceAt, interval(placePerSec(), true));
        }
        return true;
    }

    // ---------- crystal lock ----------

    private boolean enemyNear() {
        double r = lockRange.get();
        for (Player pl : mc.level.players()) {
            if (pl == mc.player || dev.basehunter.util.FakeEntities.is(pl) || pl.isSpectator() || pl.isDeadOrDying() || Friends.isFriend(pl)) continue;
            if (r <= 0 || pl.distanceTo(mc.player) <= r) return true;
        }
        return false;
    }

    private long lockLeftMs() {
        if (!lockEnabled.get() || mc.player == null || mc.level == null) return 0;
        long left = lastPopMs + (long) (lockSeconds.get() * 1000) - System.currentTimeMillis();
        if (left <= 0 || enemyNear()) return 0;
        return left;
    }

    /** Called by the attack mixin for every hit on an end crystal. False cancels the hit. */
    public static boolean allowCrystalHit() {
        AutoCrystal ac = INSTANCE;
        if (ac == null || !ac.lockEnabled.get()) return true;
        if (!autoHit && !ac.lockManual.get()) return true;
        long left = ac.lockLeftMs();
        if (left > 0) {
            long now = System.currentTimeMillis();
            if (ac.lockNotify.get() && now - lastLockMsg > 400) {
                lastLockMsg = now;
                ac.mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(String.format("\u00a77Crystal lock \u00a7f%.1fs \u00a77(no enemies nearby)", left / 1000.0)));
            }
            return false;
        }
        lastPopMs = System.currentTimeMillis();
        return true;
    }

    // ---------- main loop ----------

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        lastActionAge++;
        if (lastTarget != null && (lastTarget.isDeadOrDying() || lastTarget.getHealth() <= 0) && lastActionAge < 100) { onKill(lastTarget); return; }
        if (holdTick()) return;
        if (lockedOut) return;
        if (pauseEating.get() && mc.player.isUsingItem()) { aimAt = null; return; }
        if (pauseMining.get() && mc.options.keyAttack.isDown()) { aimAt = null; return; }
        target = findTarget();
        if (target == null) { renderPos = null; aimAt = null; lastTarget = null; return; }
        if (target != lastTarget) {
            lastTarget = target;
            int lo = Math.min(reactLo(), reactHi()), hi = Math.max(reactLo(), reactHi());
            reactUntil = System.currentTimeMillis() + lo + (hi > lo ? random.nextInt(hi - lo + 1) : 0);
        }
        aimAt = null;
        if (lockLeftMs() > 0) { renderPos = null; return; }
        boolean reacting = System.currentTimeMillis() < reactUntil;
        if (doBreak.get() && ready(nextBreakAt) && breakBest(reacting)) return;
        if (place.get() && ready(nextPlaceAt)) placeBest(reacting);
    }

    private boolean breakBest(boolean reacting) {
        EndCrystal best = null;
        float bestDmg = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (!(e instanceof EndCrystal c) || mc.player.distanceTo(c) > breakRange.get()) continue;
            if (onlyOwn.get() && !placed.contains(c.blockPosition().below())) continue;
            float td = crystalDamage(target, c.position()), sd = crystalDamage(mc.player, c.position());
            if (!worthIt(td, sd)) continue;
            if (td > bestDmg) { bestDmg = td; best = c; }
        }
        if (best == null) return false;
        if (!aimedAt(best.position().add(0, 0.6, 0)) || reacting) return true; // turn toward it first
        if (hesitate()) { nextBreakAt = System.nanoTime() + 50_000_000L; return true; }
        hit(best);
        return true;
    }

    private void hit(EndCrystal c) {
        dev.basehunter.modules.render.KillEffect.credit(target);
        int prev = -1;
        if (antiWeakness.get() && mc.player.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS)) {
            InvUtils.FindItemResult w = InvUtils.findInHotbar(s -> s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.AXES));
            if (w.found() && !w.isOffhand()) { prev = mc.player.getInventory().getSelectedSlot(); mc.player.getInventory().setSelectedSlot(w.slot()); }
        }
        autoHit = true;
        try { mc.gameMode.attack(mc.player, c); } finally { autoHit = false; }
        if (swing.get()) mc.player.swing(InteractionHand.MAIN_HAND);
        if (prev >= 0) mc.player.getInventory().setSelectedSlot(prev);
        nextBreakAt = schedule(nextBreakAt, interval(breakPerSec(), false));
        lastActionAge = 0;
    }

    private void placeBest(boolean reacting) {
        InvUtils.FindItemResult crystals = InvUtils.findInHotbar(Items.END_CRYSTAL);
        if (!crystals.found()) { renderPos = null; return; }
        boolean holding = mc.player.getMainHandItem().is(Items.END_CRYSTAL) || mc.player.getOffhandItem().is(Items.END_CRYSTAL);
        if (!holding && autoSwitch.get() == Switch.None) return;

        BlockPos best = null;
        float bestDmg = 0;
        int r = (int) Math.ceil(placeRange.get());
        BlockPos me = mc.player.blockPosition();
        Vec3 eyes = mc.player.getEyePosition();
        for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
            BlockPos pos = me.offset(x, y, z);
            var state = mc.level.getBlockState(pos);
            if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK)) continue;
            Vec3 hit = Vec3.atCenterOf(pos).add(0, 0.5, 0);
            double d = eyes.distanceTo(hit);
            if (d > placeRange.get()) continue;
            if (!canPlaceOn(pos)) continue;
            if (d > placeWallsRange.get() && !visible(eyes, hit)) continue;
            Vec3 crystal = new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            float td = crystalDamage(target, crystal), sd = crystalDamage(mc.player, crystal);
            if (!worthIt(td, sd)) continue;
            if (td > bestDmg) { bestDmg = td; best = pos; }
        }
        renderPos = best;
        renderDamage = bestDmg;
        if (best == null) return;
        Vec3 face = Vec3.atCenterOf(best).add(0, 0.5, 0);
        if (!aimedAt(face) || reacting) return;
        if (hesitate()) { nextPlaceAt = System.nanoTime() + 50_000_000L; return; }

        InteractionHand hand = mc.player.getOffhandItem().is(Items.END_CRYSTAL) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        int prev = mc.player.getInventory().getSelectedSlot();
        if (hand == InteractionHand.MAIN_HAND && !mc.player.getMainHandItem().is(Items.END_CRYSTAL)) mc.player.getInventory().setSelectedSlot(crystals.slot());
        Vec3 hitVec = Vec3.atCenterOf(best).add(0, 0.5, 0);
        mc.gameMode.useItemOn(mc.player, hand, new BlockHitResult(hitVec, Direction.UP, best, false));
        if (swing.get()) mc.player.swing(hand);
        placed.add(best);
        if (autoSwitch.get() == Switch.Silent && hand == InteractionHand.MAIN_HAND) mc.player.getInventory().setSelectedSlot(prev);
        nextPlaceAt = schedule(nextPlaceAt, interval(placePerSec(), false));
        lastActionAge = 0;
    }

    private boolean canPlaceOn(BlockPos pos) {
        BlockPos up = pos.above();
        if (!mc.level.getBlockState(up).isAir()) return false;
        if (oneTwelve.get() && !mc.level.getBlockState(up.above()).isAir()) return false;
        AABB box = new AABB(up.getX(), up.getY(), up.getZ(), up.getX() + 1, up.getY() + 2, up.getZ() + 1);
        return mc.level.getEntities((Entity) null, box, en -> !en.isRemoved()).isEmpty();
    }

    private boolean visible(Vec3 from, Vec3 to) {
        var ctx = new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player);
        var res = mc.level.clip(ctx);
        return res.getType() == net.minecraft.world.phys.HitResult.Type.MISS || res.getLocation().distanceTo(to) < 0.6;
    }

    // ---------- instant break ----------

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundEntityEventPacket ev && ev.getEventId() == 3) {
            mc.execute(() -> {
                if (mc.level == null || lastTarget == null || lastActionAge >= 100) return;
                if (ev.getEntity(mc.level) == lastTarget) onKill(lastTarget);
            });
            return;
        }
        if (holdInstant.get() && holdPos != null && event.packet instanceof ClientboundAddEntityPacket hp && hp.getType() == EntityTypes.END_CRYSTAL) {
            BlockPos at = BlockPos.containing(hp.getX(), hp.getY(), hp.getZ()).below();
            mc.execute(() -> {
                if (mc.player == null || mc.level == null || holdPos == null || !at.equals(holdPos)) return;
                if (!ready(nextBreakAt) || !mc.options.keyUse.isDown()) return;
                if (mc.level.getEntity(hp.getId()) instanceof EndCrystal c) holdPop(c);
            });
            return;
        }
        if (!instantBreak.get() || !doBreak.get() || target == null || lockedOut || rotate.get() == Rotate.Smooth) return;
        if (!(event.packet instanceof ClientboundAddEntityPacket p) || p.getType() != EntityTypes.END_CRYSTAL) return;
        Vec3 pos = new Vec3(p.getX(), p.getY(), p.getZ());
        mc.execute(() -> {
            if (mc.player == null || target == null || mc.level == null) return;
            if (mc.player.getEyePosition().distanceTo(pos) > breakRange.get()) return;
            if (onlyOwn.get() && !placed.contains(BlockPos.containing(pos).below())) return;
            if (!worthIt(crystalDamage(target, pos), crystalDamage(mc.player, pos))) return;
            Entity e = mc.level.getEntity(p.getId());
            if (e instanceof EndCrystal c) hit(c);
        });
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1e9, 0.1);
        lastFrame = now;
        if (rotate.get() == Rotate.Smooth && aimAt != null && !lockedOut && dt > 0 && mc.gui.screen() == null)
            SmoothAim.step(SmoothAim.anglesTo(mc.player.getEyePosition(event.tickDelta), aimAt), rotSpeed.get(), rotMax.get(), 1.0, dt, true);
        if (!render.get() || renderPos == null) return;
        SettingColor side = color.get().copy();
        side.a = color.get().a / 4;
        event.renderer.box(renderPos, side, color.get(), ShapeMode.Both, 0);
    }

    @Override
    public String getInfoString() {
        if (lockedOut) return "\u00a77kill \u2713";
        return target == null ? null : target.getName().getString() + (renderPos != null ? " " + String.format("%.1f", renderDamage) : "");
    }
}
