package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.modules.render.EntityFilter;
import dev.basehunter.settings.*;
import dev.basehunter.util.FakeEntities;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.SmoothAim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Everything for mace PvP.
 * <ul>
 *   <li><b>Auto mace:</b> when you hit while a smash is possible (falling more than 1.5 blocks, not gliding), switches to
 *   your best mace first. <b>Auto smash</b> swings for you when you're falling onto someone in reach.</li>
 *   <li><b>Shield breaker:</b> if they're blocking, hits with an axe first to disable the shield.</li>
 *   <li><b>Elytra mace</b> (Auto: it flies; Assist: you fly). Rocket up, chestplate on and drop while locking on, elytra
 *   back on and rocket down at where they're going to be, chestplate + mace right before impact, smash, repeat.</li>
 *   <li><b>Wind charge jump:</b> on the ground near a target, fires a wind charge at your feet to launch up for a smash.</li>
 * </ul>
 *
 * How the elytra part stays accurate and alive (vanilla 26.2 rules, read from the game code):
 * <ul>
 *   <li>A smash only counts when you're not gliding, and the server stops your glide on its next tick after the elytra
 *   comes off. So the chestplate goes on {@code swap-lead} ticks before impact, and the hit waits at least 2 ticks.</li>
 *   <li>It only commits to that swap when your path actually passes through their hitbox (their movement is predicted).
 *   Otherwise it pulls up and goes around: a chestplate dive that misses is a deadly fall.</li>
 *   <li>A smash hit resets your fall distance. A miss doesn't, so on a miss it puts the elytra back on and pulls up:
 *   gliding slower than 0.5 blocks/tick down resets your fall distance to 1.</li>
 * </ul>
 */
public class Mace extends Module {
    public enum Phase { Idle, Takeoff, Climb, Approach, Dive, Strike, Bounce, Escape, Recover }
    public enum EMode { Assist, Auto }
    public enum Priority { Closest, Crosshair, LowestHealth }

    private final SettingGroup sgAuto = settings.getDefaultGroup();
    private final SettingGroup sgEly = settings.createGroup("Elytra Mace");
    private final SettingGroup sgCombo = settings.createGroup("Wind Burst Combo");
    private final SettingGroup sgWind = settings.createGroup("Wind Charge");
    private final SettingGroup sgRender = settings.createGroup("Render");

    // ---- auto mace ----
    private final Setting<Boolean> autoSwap = sgAuto.add(new BoolSetting.Builder().name("auto-mace")
        .description("Switch to your best mace when you hit while a smash is possible.").defaultValue(true).build());
    private final Setting<Boolean> autoSmash = sgAuto.add(new BoolSetting.Builder().name("auto-smash")
        .description("Swing automatically when you're falling onto a target in reach.").defaultValue(true).build());
    private final Setting<Double> minFall = sgAuto.add(new DoubleSetting.Builder().name("min-fall")
        .description("Fall distance (blocks) before auto-smash swings. Smash needs more than 1.5.").defaultValue(3).range(1.6, 40).build());
    private final Setting<Double> reach = sgAuto.add(new DoubleSetting.Builder().name("reach")
        .description("Hit range, from your eyes to their hitbox (vanilla is 3).").defaultValue(3.0).range(1, 3).build());
    private final Setting<Boolean> shieldBreak = sgAuto.add(new BoolSetting.Builder().name("shield-breaker")
        .description("If they're blocking, hit with an axe first to disable the shield.").defaultValue(true).build());
    private final Setting<Boolean> swapBack = sgAuto.add(new BoolSetting.Builder().name("swap-back")
        .description("Go back to the item you were holding after the hit.").defaultValue(true).build());
    private final Setting<Boolean> players = sgAuto.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> mobs = sgAuto.add(new BoolSetting.Builder().name("mobs").description("Also target hostile mobs.").defaultValue(false).build());

    // ---- elytra mace ----
    private final Setting<Boolean> elytra = sgEly.add(new BoolSetting.Builder().name("elytra-mace")
        .description("Elytra mace. Needs an elytra and a chestplate (one worn, one in your inventory) and a mace in your hotbar; Auto mode also needs rockets.").defaultValue(false).build());
    private final KeybindSetting elyKey = sgEly.add(new KeybindSetting.Builder().name("toggle-key")
        .description("Key to turn elytra mace on and off.").build());
    private final Setting<EMode> eMode = sgEly.add(new EnumSetting.Builder<EMode>().name("mode")
        .description("Auto: it flies the whole combo. Assist: you fly, it aims your camera at them and does the swaps and the hit.").defaultValue(EMode.Auto).build());
    private final Setting<Priority> priority = sgEly.add(new EnumSetting.Builder<Priority>().name("target-priority")
        .description("Who to go for: the closest, the one nearest your crosshair, or the one with the least health.").defaultValue(Priority.Closest).build());
    private final Setting<Integer> elyRange = sgEly.add(new IntSetting.Builder().name("target-range").description("How far away to pick a target.").defaultValue(64).range(8, 160).build());
    private final Setting<Boolean> skipFlying = sgEly.add(new BoolSetting.Builder().name("skip-flying-targets")
        .description("Ignore targets that are gliding (you can't get above them).").defaultValue(true).build());
    private final Setting<Boolean> skipCovered = sgEly.add(new BoolSetting.Builder().name("skip-covered-targets")
        .description("Ignore targets with blocks above them (you'd dive into the roof).").defaultValue(true).build());
    private final Setting<Boolean> predict = sgEly.add(new BoolSetting.Builder().name("predict-movement")
        .description("Aim where they're going to be when you get there, not where they are now.").defaultValue(true).build());
    private final Setting<Integer> height = sgEly.add(new IntSetting.Builder().name("fly-height")
        .description("Auto: how many blocks above the target you fly up before coming back down. Higher = more fall = more damage, but a longer trip.")
        .defaultValue(40).range(10, 300).sliderRange(10, 150).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Integer> swapLead = sgEly.add(new IntSetting.Builder().name("swap-lead")
        .description("Ticks before impact to swap the elytra for the chestplate. The server needs at least 2 to stop your glide; raise it if hits land as normal hits on a laggy server.")
        .defaultValue(3).range(2, 8).build());
    private final Setting<Integer> maceDraw = sgEly.add(new IntSetting.Builder().name("mace-draw-distance")
        .description("Pull the mace out this many blocks before you reach the target. 0 = only at the hit.").defaultValue(20).range(0, 80).build());
    private final Setting<Boolean> safety = sgEly.add(new BoolSetting.Builder().name("miss-safety")
        .description("If a dive is going to miss, pull up with the elytra instead of hitting the ground in a chestplate.").defaultValue(true).build());
    private final Setting<Boolean> reEquip = sgEly.add(new BoolSetting.Builder().name("re-equip-elytra")
        .description("Put the elytra back on after the hit.").defaultValue(true).build());
    private final Setting<Boolean> loop = sgEly.add(new BoolSetting.Builder().name("repeat").description("Auto: go again after each hit.").defaultValue(true).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Integer> rocketDelay = sgEly.add(new IntSetting.Builder().name("rocket-delay").description("Auto: ticks between rockets while climbing.").defaultValue(20).range(5, 100).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Double> smoothness = sgEly.add(new DoubleSetting.Builder().name("smoothness")
        .description("How smooth the camera turns are. 1 = snappy, 10 = very smooth.").defaultValue(5).range(1, 10).build());
    private final Setting<Double> turnSpeed = sgEly.add(new DoubleSetting.Builder().name("turn-speed").description("Auto: fastest steering (degrees per second).").defaultValue(300).range(30, 1080).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Double> aimStrength = sgEly.add(new DoubleSetting.Builder().name("aim-strength")
        .description("Assist: how hard your camera is pulled onto the target. Your mouse still works.").defaultValue(6).range(0.5, 30).visible(() -> eMode.get() == EMode.Assist).build());
    private final Setting<Integer> aimFov = sgEly.add(new IntSetting.Builder().name("aim-fov")
        .description("Assist: only pull when the target is within this many degrees of where you look.").defaultValue(70).range(10, 180).visible(() -> eMode.get() == EMode.Assist).build());

    // ---- wind burst combo ----
    private final Setting<Boolean> windCombo = sgCombo.add(new BoolSetting.Builder().name("wind-burst-combo")
        .description("With a Wind Burst mace the smash launches you back up, so it goes right back down at them instead of climbing all the way up again. Repeats until they're dead.")
        .defaultValue(true).build());
    private final Setting<Double> returnSpeed = sgCombo.add(new DoubleSetting.Builder().name("return-speed")
        .description("How fast it flies back to them. Higher = leaves the launch earlier, turns faster and rockets more. 1 = slow and floaty, 10 = straight back.")
        .defaultValue(5).range(1, 10).visible(windCombo::get).build());
    private final Setting<Integer> maxCombo = sgCombo.add(new IntSetting.Builder().name("max-combo")
        .description("Most hits in a row before it climbs all the way up again. 0 = no limit.").defaultValue(0).range(0, 20).visible(windCombo::get).build());

    // ---- wind charge ----
    private final Setting<Boolean> windJump = sgWind.add(new BoolSetting.Builder().name("wind-charge-jump")
        .description("On the ground near a target, fire a wind charge at your feet to launch up for a smash.").defaultValue(false).build());
    private final Setting<Double> windRange = sgWind.add(new DoubleSetting.Builder().name("wind-range").description("Target must be this close.").defaultValue(4).range(1, 8).visible(windJump::get).build());
    private final Setting<Integer> windCooldown = sgWind.add(new IntSetting.Builder().name("wind-cooldown").description("Ticks between wind charge jumps.").defaultValue(30).range(10, 200).visible(windJump::get).build());

    // ---- render ----
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder().name("render").description("Box on the target, where it'll hit them, and your path.").defaultValue(true).build());
    private final Setting<SettingColor> color = sgRender.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 220)).build());

    private Phase phase = Phase.Idle;
    private LivingEntity target;
    private Vec3 tVel = Vec3.ZERO;   // target velocity (blocks/tick), smoothed
    private int tVelId = -1;
    private int rocketTimer, windTimer, swapBackSlot = -1, swapBackTicks, phaseTicks, strikeTicks, hits, combo, windAiming;
    private boolean resending, lowElytraWarned;
    private String lastHit = "", status = "";
    private double[] lastApproach = {0, 99};
    private float[] want;          // camera target, applied smoothly every frame
    private double wantSpeed, wantMax;
    private long lastFrame;

    public static Mace INSTANCE;

    public Mace() {
        super(Category.Combat, "mace", "Mace PvP: auto mace swap and smash, shield breaker, wind charge jumps and elytra mace (full auto or assist) with Wind Burst combos.");
        INSTANCE = this;
    }

    public Phase phase() { return phase; }
    public LivingEntity target() { return target; }
    public String lastHit() { return lastHit; }
    public int hits() { return hits; }
    public int combo() { return combo; }
    /** Why elytra mace is waiting, or what it's doing. Shown on the Mace HUD. */
    public String status() { return elytra.get() ? status : ""; }
    public boolean assist() { return eMode.get() == EMode.Assist; }

    @Override
    public void onDeactivate() {
        phase = Phase.Idle;
        target = null;
        want = null;
        combo = 0;
    }

    // ---------- damage maths (vanilla 26.2 numbers) ----------

    public double fall() { return mc.player == null ? 0 : mc.player.fallDistance; }

    /** True when the next hit would be a smash attack: fallen more than 1.5 blocks and not gliding. */
    public boolean canSmash() { return mc.player != null && mc.player.fallDistance > 1.5 && !mc.player.isFallFlying(); }

    /** 4/block for the first 3 blocks, 2/block up to 8, then 1/block; Density adds 0.5/block per level. */
    public static double smashBonus(double fall, int density) {
        if (fall <= 1.5) return 0;
        double b = fall <= 3 ? 4 * fall : fall <= 8 ? 12 + 2 * (fall - 3) : 22 + (fall - 8);
        return b + density * 0.5 * fall;
    }

    public double predicted(ItemStack mace) { return 6 + smashBonus(fall(), level(mace, Enchantments.DENSITY)); }

    private int level(ItemStack s, ResourceKey<Enchantment> key) {
        if (mc.level == null || s.isEmpty()) return 0;
        Holder<Enchantment> h = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
        return EnchantmentHelper.getItemEnchantmentLevel(h, s);
    }

    private int bestMace(LivingEntity t) {
        var inv = mc.player.getInventory();
        int best = -1;
        double bestScore = -1;
        double f = fall();
        int armor = t == null ? 0 : t.getArmorValue();
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Items.MACE)) continue;
            double score = smashBonus(f, level(s, Enchantments.DENSITY));
            score += level(s, Enchantments.BREACH) * 0.15 * armor * (f < 8 ? 1.5 : 0.6);
            if (elytra.get() && windCombo.get()) score += level(s, Enchantments.WIND_BURST) * 100;
            if (score > bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    private int findHotbar(java.util.function.Predicate<ItemStack> p) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < 9; i++) if (p.test(inv.getItem(i))) return i;
        return -1;
    }

    private boolean has(java.util.function.Predicate<ItemStack> p) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) if (p.test(inv.getItem(i))) return true;
        return false;
    }

    private boolean valid(Entity e, double range) {
        if (!(e instanceof LivingEntity le) || !le.isAlive() || EntityFilter.isSelf(e) || FakeEntities.is(e)) return false;
        if (mc.player.distanceTo(e) > range) return false;
        return switch (EntityFilter.kind(e)) {
            case PLAYER -> players.get();
            case HOSTILE -> mobs.get();
            default -> false;
        };
    }

    /** Eye-to-hitbox distance, the way the server measures reach. */
    private double reachTo(LivingEntity t) {
        return Math.sqrt(t.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    // ---------- auto mace on your own hits ----------

    @EventHandler
    private void onSend(PacketEvent.Send e) {
        if (resending || !autoSwap.get() || !(e.packet instanceof ServerboundAttackPacket p) || mc.level == null) return;
        Entity hit = mc.level.getEntity(p.entityId());
        if (!(hit instanceof LivingEntity le)) return;
        int slot = pickWeapon(le);
        if (slot < 0 || slot == mc.player.getInventory().getSelectedSlot()) return;
        e.cancel();
        int old = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(slot);
        resending = true;
        try { mc.gameMode.attack(mc.player, le); } finally { resending = false; }
        noteHit(slot);
        if (swapBack.get() && !elytra.get()) { swapBackSlot = old; swapBackTicks = 2; }
    }

    private int pickWeapon(LivingEntity t) {
        if (shieldBreak.get() && t instanceof Player pl && pl.isBlocking()) {
            int axe = findHotbar(s -> s.is(ItemTags.AXES));
            if (axe >= 0) return axe;
        }
        if (canSmash()) return bestMace(t);
        return -1;
    }

    private void noteHit(int slot) {
        ItemStack s = mc.player.getInventory().getItem(slot);
        if (s.is(Items.MACE)) lastHit = String.format("%.1f blocks → ~%.0f dmg", fall(), predicted(s));
        else if (s.is(ItemTags.AXES)) lastHit = "shield broken";
    }

    // ---------- tick ----------

    @EventHandler
    private void onTick(TickEvent.Pre e) {
        if (mc.player == null || mc.level == null) return;
        if (rocketTimer > 0) rocketTimer--;
        if (windTimer > 0) windTimer--;
        if (swapBackTicks > 0 && --swapBackTicks == 0 && swapBackSlot >= 0) { mc.player.getInventory().setSelectedSlot(swapBackSlot); swapBackSlot = -1; }
        want = null;
        if (mc.gui.screen() == null && elyKey.pressed()) {
            elytra.set(!elytra.get());
            Notifications.push("Elytra mace", elytra.get() ? "On (" + eMode.get() + ")" : "Off", Notifications.Kind.INFO);
        }
        if (elytra.get()) return; // elytra mace runs after you move (Post), so its checks use where you really are

        if (phase != Phase.Idle) { phase = Phase.Idle; target = null; combo = 0; }
        LivingEntity near = nearest(reach.get() + 2.5, false);
        if (autoSmash.get() && near != null && canSmash() && fall() >= minFall.get() && mc.player.getDeltaMovement().y < 0) {
            float[] a = angles(near.position().add(0, near.getBbHeight() * 0.5, 0));
            aim(a[0], a[1], 16, 900); // smooth turn toward them as you fall
            boolean landing = mc.player.getY() + mc.player.getDeltaMovement().y < near.getY() + 0.5;
            if (reachTo(near) <= reach.get() && (SmoothAim.diff(a) < 25 || landing)) strike(near);
        }
        if (windJump.get()) {
            if (windAiming > 0) {
                // look down smoothly, then jump and fire the wind charge at your feet
                aim(mc.player.getYRot(), 90, 18, 900);
                if (mc.player.getXRot() > 75 || --windAiming == 0) { windAiming = 0; if (mc.player.onGround()) windJump(); }
            } else if (windTimer == 0 && mc.player.onGround() && nearest(windRange.get(), false) != null
                && findHotbar(st -> st.is(Items.WIND_CHARGE)) >= 0) windAiming = 10;
        }
    }

    @EventHandler
    private void onTickPost(TickEvent.Post e) {
        if (mc.player == null || mc.level == null || !elytra.get()) return;
        if (eMode.get() == EMode.Auto) elytraAuto(); else elytraAssist();
    }

    private LivingEntity nearest(double range, boolean forElytra) {
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity en : mc.level.entitiesForRendering()) {
            if (!valid(en, range)) continue;
            LivingEntity le = (LivingEntity) en;
            if (forElytra && skipFlying.get() && le.isFallFlying()) continue;
            if (forElytra && skipCovered.get() && !openSky(le)) continue;
            double score = !forElytra ? mc.player.distanceTo(en) : switch (priority.get()) {
                case Closest -> mc.player.distanceTo(en);
                case Crosshair -> SmoothAim.diff(angles(le.position().add(0, le.getBbHeight() * 0.5, 0)));
                case LowestHealth -> le.getHealth() + le.getAbsorptionAmount();
            };
            if (score < bestScore) { bestScore = score; best = le; }
        }
        return best;
    }

    private final java.util.Map<Integer, long[]> skyCache = new java.util.HashMap<>(); // id -> {game time, open?}

    /** Nothing solid in the column above them for 48 blocks (so you can dive onto them). Checked twice a second. */
    private boolean openSky(LivingEntity t) {
        long now = mc.level.getGameTime();
        long[] c = skyCache.get(t.getId());
        if (c != null && now - c[0] < 10) return c[1] == 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        boolean open = true;
        int x0 = Mth.floor(t.getX()), z0 = Mth.floor(t.getZ());
        int from = Mth.floor(t.getY() + t.getBbHeight() + 0.1), to = Math.min(mc.level.getMaxY(), from + 48);
        outer:
        for (int y = from; y <= to; y++)
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && (y > from + 6)) continue; // right above them: the 3x3 around, higher up: the column
                m.set(x0 + dx, y, z0 + dz);
                if (dx != 0 || dz != 0) {
                    // a neighbour only blocks if they're standing close to that side
                    double ex = (x0 + dx + 0.5) - t.getX(), ez = (z0 + dz + 0.5) - t.getZ();
                    if (Math.abs(ex) > 1.0 || Math.abs(ez) > 1.0) continue;
                }
                if (!mc.level.getBlockState(m).getCollisionShape(mc.level, m).isEmpty()) { open = false; break outer; }
            }
        if (skyCache.size() > 256) skyCache.clear();
        skyCache.put(t.getId(), new long[]{now, open ? 1 : 0});
        return open;
    }

    /** Hits the target (the frame aim already has it in view). */
    private void strike(LivingEntity t) {
        mc.gameMode.attack(mc.player, t);
        mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private void windJump() {
        int slot = findHotbar(s -> s.is(Items.WIND_CHARGE));
        if (slot < 0) return;
        int old = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(slot);
        mc.player.jumpFromGround();
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.player.getInventory().setSelectedSlot(old);
        windTimer = windCooldown.get();
    }

    private float[] angles(Vec3 to) {
        Vec3 eye = mc.player.getEyePosition();
        double dx = to.x - eye.x, dy = to.y - eye.y, dz = to.z - eye.z;
        return new float[]{(float) Math.toDegrees(Math.atan2(dz, dx)) - 90f, (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)))};
    }

    /** Asks for the camera to turn toward these angles; applied smoothly every frame. */
    private void aim(float yaw, float pitch, double speed, double maxDegPerSec) {
        double f = 5 / smoothness.get(); // 1 → 5x snappier, 10 → half speed
        want = new float[]{yaw, Mth.clamp(pitch, -90, 90)};
        wantSpeed = speed * f;
        wantMax = Math.max(90, maxDegPerSec * f);
    }

    private void setStatus(String s) {
        if (!s.equals(status) && !s.isEmpty() && (s.startsWith("No ") || s.startsWith("Can't"))) warning(s);
        status = s;
    }

    // ---------- prediction ----------

    private void trackTarget() {
        if (target == null) return;
        Vec3 d = new Vec3(target.getX() - target.xo, target.getY() - target.yo, target.getZ() - target.zo);
        if (d.lengthSqr() > 4) d = Vec3.ZERO; // teleported
        if (tVelId != target.getId()) { tVel = d; tVelId = target.getId(); }
        else tVel = tVel.scale(0.4).add(d.scale(0.6));
    }

    /** Where the target will be in t ticks. */
    private Vec3 predictPos(double t) {
        Vec3 p = target.position();
        if (!predict.get()) return p;
        t = Math.min(t, 30);
        double vy = target.onGround() ? 0 : Math.max(tVel.y, -1) * 0.5;
        return p.add(tVel.x * t, vy * t, tVel.z * t);
    }

    private Vec3 predictMid(double t) { return predictPos(t).add(0, target.getBbHeight() * 0.5, 0); }

    private AABB predictBox(double t) {
        Vec3 d = predictPos(t).subtract(target.position());
        return target.getBoundingBox().move(d);
    }

    /**
     * On your current path: {ticks until you're closest to the target, how far your eyes are from their hitbox then}.
     * Gravity is left out: it only matters over a few ticks here.
     */
    private double[] approach() {
        var p = mc.player;
        Vec3 eye = p.getEyePosition(), v = p.getDeltaMovement();
        double vv = v.lengthSqr();
        double t = 0;
        for (int i = 0; i < 3; i++) {
            Vec3 c = predictMid(t);
            t = vv < 1e-4 ? 0 : Mth.clamp(c.subtract(eye).dot(v) / vv, 0, 60);
        }
        Vec3 at = eye.add(v.scale(t));
        double miss = Math.sqrt(predictBox(t).distanceToSqr(at));
        return lastApproach = new double[]{t, miss};
    }

    private double groundBelow() {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        var p = mc.player;
        for (int dy = 0; dy < 64; dy++) {
            m.set(p.getBlockX(), p.getBlockY() - dy, p.getBlockZ());
            if (!mc.level.getBlockState(m).getCollisionShape(mc.level, m).isEmpty()) return p.getY() - (m.getY() + 1);
        }
        return 64;
    }

    // ---------- elytra mace: gear ----------

    private boolean wearingElytra() { return mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA); }

    private boolean hasChestplate() {
        ItemStack c = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        return (!c.isEmpty() && !c.is(Items.ELYTRA)) || has(s -> s.is(ItemTags.CHEST_ARMOR));
    }

    private boolean hasElytra() { return wearingElytra() || has(s -> s.is(Items.ELYTRA) && s.getDamageValue() < s.getMaxDamage() - 1); }

    /** What's missing for elytra mace, or null when ready. */
    private String missingGear(boolean needRockets) {
        if (findHotbar(s -> s.is(Items.MACE)) < 0) return "No mace in your hotbar.";
        if (!hasElytra()) return "No elytra (worn or in your inventory).";
        if (!hasChestplate()) return "No chestplate to swap to: gliding hits can't smash.";
        if (needRockets && findHotbar(s -> s.is(Items.FIREWORK_ROCKET)) < 0) return "No rockets in your hotbar (Auto mode needs them).";
        return null;
    }

    /** Swaps the chest slot with an elytra (true) or the best chestplate (false) from the inventory. */
    private boolean equip(boolean wantElytra) {
        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (wantElytra ? chest.is(Items.ELYTRA) : (!chest.isEmpty() && !chest.is(Items.ELYTRA))) return true;
        var inv = mc.player.getInventory();
        int from = -1, bestScore = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (wantElytra) {
                if (!s.is(Items.ELYTRA) || s.getDamageValue() >= s.getMaxDamage() - 1) continue;
                int left = s.getMaxDamage() - s.getDamageValue(); // most durability first
                if (left > bestScore) { bestScore = left; from = i; }
            } else if (s.is(ItemTags.CHEST_ARMOR)) {
                int v = s.getMaxDamage() + s.getEnchantments().size() * 50;
                if (v > bestScore) { bestScore = v; from = i; }
            }
        }
        if (from < 0) return false;
        boolean ok = InvUtils.move(from, 38); // 38 = chest armour slot
        if (ok && wantElytra) {
            ItemStack e = mc.player.getItemBySlot(EquipmentSlot.CHEST);
            if (e.is(Items.ELYTRA) && e.getMaxDamage() - e.getDamageValue() < 40 && !lowElytraWarned) { warning("Elytra almost broken."); lowElytraWarned = true; }
        }
        return ok;
    }

    private LivingEntity pickTarget() {
        if (target != null && target.isAlive() && valid(target, elyRange.get() * 1.5)
            && !(skipFlying.get() && target.isFallFlying())) return target;
        LivingEntity t = nearest(elyRange.get(), true);
        if (t != null && t != target) Notifications.push("Elytra mace", "Target: " + t.getName().getString(), Notifications.Kind.INFO);
        return t;
    }

    private void startGlide() {
        var p = mc.player;
        if (p.onGround() || p.isFallFlying() || !wearingElytra()) return;
        if (p.tryToStartFallFlying())
            mc.getConnection().send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
    }

    private void rocket() {
        if (rocketTimer > 0 || !mc.player.isFallFlying()) return;
        int slot = findHotbar(s -> s.is(Items.FIREWORK_ROCKET));
        if (slot < 0) return;
        int old = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(slot);
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.player.getInventory().setSelectedSlot(old);
        rocketTimer = rocketDelay.get();
    }

    private void drawMace(double dist) {
        if (target == null || maceDraw.get() <= 0 || dist > maceDraw.get()) return;
        int mace = bestMace(target);
        if (mace >= 0 && mc.player.getInventory().getSelectedSlot() != mace) mc.player.getInventory().setSelectedSlot(mace);
    }

    private int escapes;
    /** Times it bailed out of a dive (test hook). */
    public int escapes() { return escapes; }

    private void setPhase(Phase p) { if (p == Phase.Escape && phase != Phase.Escape) escapes++; phase = p; phaseTicks = 0; }

    // ---------- shared: commit, strike, escape ----------

    /**
     * While gliding at them: once impact is swap-lead ticks away, swap to the chestplate if your path really goes
     * through them; otherwise pull up. Returns true when it swapped (now in Strike).
     */
    private boolean commitOrAbort() {
        double[] ap = approach();
        double t = ap[0], miss = ap[1];
        int lead = swapLead.get();
        if (t > lead + 1 || mc.player.getDeltaMovement().y > -0.3) return false;
        if (miss <= reach.get() * 0.8 && mc.player.getY() > target.getY()) {
            equip(false); // glide ends next tick, the fall distance stays
            int mace = bestMace(target);
            if (mace >= 0) mc.player.getInventory().setSelectedSlot(mace);
            setPhase(Phase.Strike);
            strikeTicks = 0;
            return true;
        }
        if (t <= lead) { // too late to fix this pass: pull up and go around
            setStatus("Wouldn't hit: pulling up");
            setPhase(Phase.Escape);
        }
        return false;
    }

    /** Chestplate on, falling at them: hit as soon as they're in reach; bail out with the elytra if it's going to miss. */
    private void strikeTick() {
        var p = mc.player;
        strikeTicks++;
        if (target == null || !target.isAlive()) { setPhase(fall() > 3 ? Phase.Escape : Phase.Recover); return; }
        setStatus("Smash!");
        if (wearingElytra()) equip(false);
        Vec3 mid = target.position().add(0, target.getBbHeight() * 0.5, 0);
        float[] at = angles(mid);
        aim(at[0], at[1], 30, 1440);
        int mace = bestMace(target);
        if (mace >= 0) p.getInventory().setSelectedSlot(mace);
        // the server stops the glide a tick after the swap: hit from the 2nd tick on
        if (strikeTicks >= 2 && canSmash() && reachTo(target) <= reach.get()) {
            strike(target);
            hits++;
            lastHit = String.format("%.1f blocks → ~%.0f dmg", fall(), predicted(p.getMainHandItem()))
                + (combo > 0 ? " (combo " + (combo + 1) + ")" : "");
            boolean burst = windCombo.get() && level(p.getMainHandItem(), Enchantments.WIND_BURST) > 0
                && (maxCombo.get() == 0 || combo + 1 < maxCombo.get());
            if (burst && eMode.get() == EMode.Auto) { combo++; setPhase(Phase.Bounce); }
            else { combo = 0; setPhase(Phase.Recover); }
            return;
        }
        double[] ap = approach();
        boolean passing = ap[0] <= 0.01 && reachTo(target) > reach.get();       // closest point is behind us
        boolean wide = ap[1] > reach.get() + 0.4;                               // path doesn't come close enough
        if (p.onGround()) { combo = 0; setPhase(Phase.Recover); return; }
        if (safety.get() && strikeTicks >= 1 && (passing || wide || strikeTicks > 25) && fall() > 3) {
            setStatus("Missed: pulling up");
            combo = 0;
            setPhase(Phase.Escape);
        }
    }

    /** Elytra back on, glide and pull up until the fall is safe (gliding slower than 0.5 down resets fall distance). */
    private void escapeTick() {
        var p = mc.player;
        if (!wearingElytra() && !equip(true)) { setStatus("Can't escape: no elytra"); setPhase(Phase.Recover); return; }
        if (p.onGround() || p.isInWater()) { setPhase(eMode.get() == EMode.Auto ? Phase.Takeoff : Phase.Idle); return; }
        if (!p.isFallFlying()) { startGlide(); return; }
        aim(p.getYRot(), -30, 40, 2000);
        if (p.getDeltaMovement().y < -0.4 && rocketTimer == 0 && p.getXRot() < 0) { rocketTimer = 0; rocket(); }
        if (p.getDeltaMovement().y > -0.4 && fall() <= 1.01) setPhase(eMode.get() == EMode.Auto ? Phase.Climb : Phase.Idle);
        else if (phaseTicks > 80) setPhase(eMode.get() == EMode.Auto ? Phase.Climb : Phase.Idle);
    }

    /** Falling in a chestplate with nothing to hit is a deadly fall: escape. */
    private boolean fallGuard() {
        var p = mc.player;
        if (!safety.get() || p.isFallFlying() || p.onGround() || phase == Phase.Strike || phase == Phase.Escape) return false;
        double vy = p.getDeltaMovement().y;
        if (fall() < 6 || vy > -0.3) return false;
        if (phase == Phase.Approach || phase == Phase.Bounce) {
            if (groundBelow() > Math.max(8, -vy * 6)) return false; // planned drop, still high enough
        }
        setStatus("Falling: elytra on");
        setPhase(Phase.Escape);
        return true;
    }

    // ---------- elytra mace: Assist (you fly) ----------

    private void elytraAssist() {
        var p = mc.player;
        String miss = missingGear(false);
        if (miss != null) { setStatus(miss); return; }
        target = pickTarget();
        trackTarget();
        phaseTicks++;
        if (phase == Phase.Strike) { strikeTick(); return; }
        if (phase == Phase.Escape) { escapeTick(); return; }
        if (phase == Phase.Recover) {
            if (reEquip.get() && !wearingElytra()) equip(true);
            setPhase(Phase.Idle);
            return;
        }
        if (fallGuard()) return;
        if (target == null) { setStatus("No target in range."); return; }

        double dist = p.distanceTo(target);
        boolean airborne = p.isFallFlying() || (!p.onGround() && p.getDeltaMovement().y < -0.2);
        if (!airborne) { setStatus("Ready: take off and dive at " + target.getName().getString() + "."); return; }
        double[] ap = approach();
        Vec3 aimAt = predictMid(Math.min(ap[0], 20));
        float[] a = angles(aimAt);
        if (SmoothAim.diff(a) <= aimFov.get()) aim(a[0], a[1], aimStrength.get(), 720);
        if (p.isFallFlying()) {
            boolean diving = p.getDeltaMovement().y < -0.3 && p.getY() > target.getY();
            if (diving) drawMace(dist);
            if (diving && commitOrAbort()) { setStatus("Chestplate on: smash incoming"); return; }
            if (phase == Phase.Escape) { setPhase(Phase.Idle); setStatus("Wouldn't hit: aim at them"); return; } // you fly: just warn
            setStatus(diving ? String.format("Diving: %.0f blocks, fall %.0f", dist, fall()) : "Get above them and dive (look down at them).");
        }
    }

    // ---------- elytra mace: Auto (it flies) ----------

    private void elytraAuto() {
        var p = mc.player;
        phaseTicks++;
        String miss = missingGear(true);
        if (miss != null) { setStatus(miss); if (phase != Phase.Idle && phase != Phase.Escape) setPhase(Phase.Idle); if (phase != Phase.Escape) return; }
        LivingEntity prev = target;
        target = pickTarget();
        trackTarget();
        if (phase == Phase.Escape) { escapeTick(); return; }
        if (phase == Phase.Strike) { strikeTick(); return; }
        if (fallGuard()) return;
        if (target == null) {
            setStatus("No target in range" + (skipCovered.get() ? " (or they're under a roof)" : "") + ".");
            combo = 0;
            if (phase != Phase.Idle) setPhase(p.isFallFlying() ? Phase.Escape : Phase.Idle);
            return;
        }
        if (prev != null && prev != target && phase == Phase.Dive) setPhase(Phase.Climb);
        if (phase == Phase.Idle) setPhase(p.isFallFlying() ? Phase.Climb : Phase.Takeoff);

        Vec3 tp = target.position();
        double[] ap = approach();
        Vec3 aimAt = predictMid(Math.min(ap[0], 25));
        float[] at = angles(aimAt);
        double horiz = Math.hypot(tp.x - p.getX(), tp.z - p.getZ());
        double above = p.getY() - tp.y;
        double dist = p.distanceTo(target);
        double wantAbove = Math.min(height.get(), mc.level.getMaxY() - 4 - tp.y);
        double turn = turnSpeed.get();
        switch (phase) {
            case Takeoff -> {
                setStatus("Taking off");
                if (!wearingElytra() && !equip(true)) { setStatus("No elytra to fly with."); return; }
                if (p.isFallFlying()) { setPhase(Phase.Climb); return; }
                aim(angles(tp)[0], -60, 10, turn);
                if (p.onGround()) { p.jumpFromGround(); return; }
                if (p.getDeltaMovement().y < 0) startGlide();
                if (phaseTicks > 40) setPhase(Phase.Takeoff);
            }
            // 1. rocket up into the sky near them
            case Climb -> {
                if (!p.isFallFlying()) { setPhase(p.onGround() ? Phase.Takeoff : Phase.Escape); return; }
                setStatus(String.format("Climbing %.0f / %.0f above %s", above, wantAbove, target.getName().getString()));
                Vec3 lead = predictPos(20);
                float yaw = angles(lead)[0];
                if (horiz > 14) aim(yaw, -30, 10, turn); else aim(yaw, -75, 10, turn);
                if (p.getDeltaMovement().length() < 1.4 || p.getDeltaMovement().y < 0.2) rocket();
                if (above >= wantAbove && horiz < 18) { equip(false); setPhase(Phase.Approach); }
                else if (phaseTicks > 300) {
                    if (above > 12) { setStatus("Can't get higher: going from here."); equip(false); setPhase(Phase.Approach); }
                    else phaseTicks = 0;
                }
            }
            // 2. chestplate on: drop, turn around and lock onto them
            case Approach -> {
                setStatus("Chestplate on: locking on to " + target.getName().getString());
                if (wearingElytra()) equip(false);
                aim(at[0], at[1], 20, turn * 2);
                if (phaseTicks >= 5 && (SmoothAim.diff(at) < 10 || phaseTicks > 24)) setPhase(Phase.Dive);
            }
            // 3. elytra back on, rocket down at where they'll be
            case Dive -> {
                double rs = combo > 0 ? returnSpeed.get() / 5 : 1;
                aim(at[0], at[1], 25 * rs, turn * 2 * rs);
                if (!p.isFallFlying()) {
                    setStatus("Elytra on: rocketing down");
                    if (!wearingElytra() && !equip(true)) { setStatus("No elytra (worn or in your inventory)."); return; }
                    startGlide();
                    if (phaseTicks > 12) setPhase(Phase.Escape);
                    return;
                }
                setStatus(String.format("Diving: %.0f blocks, fall %.0f", dist, fall()));
                drawMace(dist);
                if (combo > 0) {
                    if (returnSpeed.get() >= 4 && rocketTimer == 0 && ap[0] > swapLead.get() + 6 && SmoothAim.diff(at) < 20) {
                        rocket();
                        rocketTimer = (int) Math.max(4, rocketDelay.get() * 4 / returnSpeed.get());
                    }
                } else if (rocketTimer == 0 && p.getDeltaMovement().y > -1.2 && above > 10 && SmoothAim.diff(at) < 15) rocket();
                // 4. right before impact: chestplate on, mace out (only if the path really hits them)
                if (commitOrAbort()) return;
                if (phase == Phase.Escape) return;
                if (above < 2 || phaseTicks > 160) setPhase(Phase.Escape); // overshot
            }
            // Wind Burst launched us up: go straight back down at them
            case Bounce -> {
                setStatus("Wind burst combo x" + combo + ": going right back");
                if (wearingElytra()) equip(false);
                double rs = returnSpeed.get() / 5;
                aim(at[0], at[1], 14 * rs, turn * rs);
                int mace = bestMace(target);
                if (mace >= 0) p.getInventory().setSelectedSlot(mace);
                if (phaseTicks < 3) return;
                if (p.onGround() && phaseTicks > 6) { combo = 0; setPhase(Phase.Recover); return; } // no launch
                if (p.getDeltaMovement().y > (returnSpeed.get() - 5) * 0.08) return; // still going up
                // right above them: just fall on them; otherwise elytra + rocket back
                double[] fallPath = approach();
                if (horiz < 1.2 && fallPath[1] <= reach.get() * 0.7) { setPhase(Phase.Strike); strikeTicks = 2; }
                else setPhase(Phase.Dive);
            }
            case Recover -> {
                combo = 0;
                if (phaseTicks == 1 && reEquip.get()) equip(true);
                if (!loop.get()) { target = null; setPhase(Phase.Idle); elytra.set(false); return; }
                if (phaseTicks > 2) setPhase(p.isFallFlying() ? Phase.Climb : Phase.Takeoff);
            }
            default -> {}
        }
    }

    // ---------- every frame: smooth camera + render ----------

    @EventHandler
    private void onRender(Render3DEvent e) {
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0.016 : Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        if (mc.player == null) return;
        if (want != null && mc.gui.screen() == null) SmoothAim.step(want, wantSpeed, wantMax, 1, dt, false);

        if (!render.get() || target == null || !elytra.get() || !target.isAlive()) return;
        var t = target;
        SettingColor c = color.get();
        float pt = e.tickDelta;
        Vec3 tpos = t.getPosition(pt);
        e.renderer.boxLines(tpos.x - 0.4, tpos.y, tpos.z - 0.4, tpos.x + 0.4, tpos.y + t.getBbHeight(), tpos.z + 0.4, c, 0);
        // where the hit will happen, and your path there
        if (phase == Phase.Dive || phase == Phase.Strike || (assist() && mc.player.isFallFlying())) {
            double tt = Math.min(lastApproach[0], 40);
            AABB b = predictBox(tt);
            e.renderer.boxLines(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, new SettingColor(c.r, c.g, c.b, c.a / 2), 0);
            Vec3 from = mc.player.getPosition(pt).add(0, 0.2, 0), v = mc.player.getDeltaMovement();
            Vec3 prevPt = from;
            for (int i = 1; i <= Math.max(1, (int) tt); i++) {
                Vec3 next = from.add(v.scale(i));
                e.renderer.line(prevPt.x, prevPt.y, prevPt.z, next.x, next.y, next.z, c);
                prevPt = next;
            }
        }
    }

    @Override
    public String getInfoString() {
        if (elytra.get() && target != null) return (assist() ? "assist " : phase.name().toLowerCase() + " ") + target.getName().getString();
        return canSmash() ? String.format("%.1fb", fall()) : null;
    }
}
