package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.modules.render.EntityFilter;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.*;
import dev.basehunter.util.FakeEntities;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.SmoothAim;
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
import net.minecraft.world.phys.Vec3;

/**
 * Everything for mace PvP.
 * <ul>
 *   <li><b>Auto mace:</b> when you hit while a smash is possible (falling more than 1.5 blocks, not gliding), switches to
 *   your best mace first. <b>Auto smash</b> swings for you when you're falling onto someone in reach.</li>
 *   <li><b>Shield breaker:</b> if they're blocking, hits with an axe first to disable the shield.</li>
 *   <li><b>Elytra mace, Assist mode</b> (default): you fly. It pulls your camera onto the target, swaps the elytra for
 *   a chestplate when you're diving at them, smashes with the mace in reach, then puts the elytra back on.</li>
 *   <li><b>Elytra mace, Auto mode:</b> it flies for you: takes off, climbs above the target, dives, swaps, smashes, repeats.</li>
 *   <li><b>Wind charge jump:</b> on the ground near a target, fires a wind charge at your feet to launch up for a smash.</li>
 * </ul>
 * Camera turns happen every frame (smooth), not once per tick. The server works out the real damage.
 */
public class Mace extends Module {
    public enum Phase { Idle, Takeoff, Climb, Approach, Dive, Strike, Bounce, Recover }
    public enum EMode { Assist, Auto }

    private final SettingGroup sgAuto = settings.getDefaultGroup();
    private final SettingGroup sgEly = settings.createGroup("Elytra Mace");
    private final SettingGroup sgWind = settings.createGroup("Wind Charge");
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> autoSwap = sgAuto.add(new BoolSetting.Builder().name("auto-mace")
        .description("Switch to your best mace when you hit while a smash is possible.").defaultValue(true).build());
    private final Setting<Boolean> autoSmash = sgAuto.add(new BoolSetting.Builder().name("auto-smash")
        .description("Swing automatically when you're falling onto a target in reach.").defaultValue(true).build());
    private final Setting<Double> minFall = sgAuto.add(new DoubleSetting.Builder().name("min-fall")
        .description("Fall distance (blocks) before auto-smash swings. Smash needs more than 1.5.").defaultValue(3).range(1.6, 40).build());
    private final Setting<Double> reach = sgAuto.add(new DoubleSetting.Builder().name("reach").defaultValue(3.0).range(1, 4.5).build());
    private final Setting<Boolean> shieldBreak = sgAuto.add(new BoolSetting.Builder().name("shield-breaker")
        .description("If they're blocking, hit with an axe first to disable the shield.").defaultValue(true).build());
    private final Setting<Boolean> swapBack = sgAuto.add(new BoolSetting.Builder().name("swap-back")
        .description("Go back to the item you were holding after the hit.").defaultValue(true).build());
    private final Setting<Boolean> players = sgAuto.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> mobs = sgAuto.add(new BoolSetting.Builder().name("mobs").description("Also target hostile mobs.").defaultValue(false).build());

    private final Setting<Boolean> elytra = sgEly.add(new BoolSetting.Builder().name("elytra-mace")
        .description("Elytra mace. Needs an elytra and a chestplate (one worn, one in your inventory) and a mace in your hotbar; Auto mode also needs rockets.").defaultValue(false).build());
    private final Setting<EMode> eMode = sgEly.add(new EnumSetting.Builder<EMode>().name("mode")
        .description("Assist: you fly, it aims your camera at the target and does the swaps and the hit. Auto: rocket up, chestplate drop + lock on, elytra + rocket down, chestplate + mace, smash.").defaultValue(EMode.Auto).build());
    private final Setting<Integer> elyRange = sgEly.add(new IntSetting.Builder().name("target-range").description("How far away to pick a target.").defaultValue(64).range(8, 160).build());
    private final Setting<Boolean> skipFlying = sgEly.add(new BoolSetting.Builder().name("skip-flying-targets")
        .description("Ignore targets that are gliding (you can't get above them).").defaultValue(true).build());
    private final Setting<Double> aimStrength = sgEly.add(new DoubleSetting.Builder().name("aim-strength")
        .description("Assist: how hard your camera is pulled onto the target. Your mouse still works.").defaultValue(6).range(0.5, 30).visible(() -> eMode.get() == EMode.Assist).build());
    private final Setting<Integer> aimFov = sgEly.add(new IntSetting.Builder().name("aim-fov")
        .description("Assist: only pull when the target is within this many degrees of where you look.").defaultValue(70).range(10, 180).visible(() -> eMode.get() == EMode.Assist).build());
    private final Setting<Double> swapDistance = sgEly.add(new DoubleSetting.Builder().name("swap-distance")
        .description("Swap the elytra for the chestplate this close to the target (blocks).").defaultValue(7).range(3, 20).build());
    private final Setting<Integer> maceDraw = sgEly.add(new IntSetting.Builder().name("mace-draw-distance")
        .description("Pull the mace out this many blocks before you reach the target, so it's already in your hand for the hit. 0 = only at the hit.")
        .defaultValue(20).range(0, 80).build());
    private final Setting<Boolean> windCombo = sgEly.add(new BoolSetting.Builder().name("wind-burst-combo")
        .description("Auto: with a Wind Burst mace the smash launches you back up, so it goes right back down at them (elytra if they moved, or just falls on them) instead of climbing all the way up again. Repeats until they're dead.")
        .defaultValue(true).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Double> returnSpeed = sgEly.add(new DoubleSetting.Builder().name("return-speed")
        .description("Wind Burst combo: how fast it flies back to them. Higher = leaves the launch earlier, turns faster and rockets more on the way back. 1 = slow and floaty, 10 = straight back.")
        .defaultValue(5).range(1, 10).visible(() -> eMode.get() == EMode.Auto && windCombo.get()).build());
    private final Setting<Integer> maxCombo = sgEly.add(new IntSetting.Builder().name("max-combo")
        .description("Wind Burst combo: most hits in a row before it climbs all the way up again. 0 = no limit.")
        .defaultValue(0).range(0, 20).visible(() -> eMode.get() == EMode.Auto && windCombo.get()).build());
    private final Setting<Boolean> reEquip = sgEly.add(new BoolSetting.Builder().name("re-equip-elytra")
        .description("Put the elytra back on after the hit (or when you land).").defaultValue(true).build());
    private final Setting<Integer> height = sgEly.add(new IntSetting.Builder().name("fly-height")
        .description("Auto: how many blocks above the target you fly up with the elytra before coming back down to mace them. Higher = more fall distance = more damage, but a longer trip.")
        .defaultValue(40).range(10, 300).sliderRange(10, 150).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Boolean> loop = sgEly.add(new BoolSetting.Builder().name("repeat").description("Auto: climb back up and dive again after each hit.").defaultValue(true).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Integer> rocketDelay = sgEly.add(new IntSetting.Builder().name("rocket-delay").description("Auto: ticks between rockets while climbing.").defaultValue(25).range(5, 100).visible(() -> eMode.get() == EMode.Auto).build());
    private final Setting<Double> smoothness = sgEly.add(new DoubleSetting.Builder().name("smoothness")
        .description("How smooth the camera turns are. 1 = snappy, 10 = very smooth.").defaultValue(5).range(1, 10).build());
    private final Setting<Double> turnSpeed = sgEly.add(new DoubleSetting.Builder().name("turn-speed").description("Auto: how fast it steers (degrees per second).").defaultValue(240).range(30, 1080).visible(() -> eMode.get() == EMode.Auto).build());

    private final Setting<Boolean> windJump = sgWind.add(new BoolSetting.Builder().name("wind-charge-jump")
        .description("On the ground near a target, fire a wind charge at your feet to launch up for a smash.").defaultValue(false).build());
    private final Setting<Double> windRange = sgWind.add(new DoubleSetting.Builder().name("wind-range").description("Target must be this close.").defaultValue(4).range(1, 8).visible(windJump::get).build());
    private final Setting<Integer> windCooldown = sgWind.add(new IntSetting.Builder().name("wind-cooldown").description("Ticks between wind charge jumps.").defaultValue(30).range(10, 200).visible(windJump::get).build());

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder().name("target-line").description("Line to the elytra-mace target and a box around them.").defaultValue(true).build());
    private final Setting<SettingColor> color = sgRender.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 220)).build());

    private Phase phase = Phase.Idle;
    private LivingEntity target;
    private int rocketTimer, windTimer, swapBackSlot = -1, swapBackTicks, phaseTicks, strikeTicks;
    private boolean resending, swappedForDive;
    private String lastHit = "", status = "";
    private int hits, combo, windAiming;
    private float[] want;          // camera target, applied smoothly every frame
    private double wantSpeed, wantMax;
    private long lastFrame;

    public static Mace INSTANCE;

    public Mace() {
        super(Category.Combat, "mace", "Mace PvP: auto mace swap and smash, shield breaker, wind charge jumps and elytra mace (assist or full auto).");
        INSTANCE = this;
    }

    public Phase phase() { return phase; }
    public LivingEntity target() { return target; }
    public String lastHit() { return lastHit; }
    /** Elytra-mace hits landed since the module was turned on, and the current Wind Burst chain. */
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
            if (elytra.get() && eMode.get() == EMode.Auto && windCombo.get()) score += level(s, Enchantments.WIND_BURST) * 100;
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
        if (swapBack.get()) { swapBackSlot = old; swapBackTicks = 2; }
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

        if (elytra.get()) {
            if (eMode.get() == EMode.Auto) elytraAuto(); else elytraAssist();
            return;
        }
        if (phase != Phase.Idle) { phase = Phase.Idle; target = null; }

        LivingEntity near = nearest(reach.get() + 2.5, false);
        if (autoSmash.get() && near != null && canSmash() && fall() >= minFall.get() && mc.player.getDeltaMovement().y < 0) {
            float[] a = angles(near.position().add(0, near.getBbHeight() * 0.5, 0));
            aim(a[0], a[1], 16, 900); // smooth turn toward them as you fall
            boolean landing = mc.player.getY() + mc.player.getDeltaMovement().y < near.getY() + 0.5;
            if (mc.player.distanceTo(near) <= reach.get() && (SmoothAim.diff(a) < 25 || landing)) strike(near, false);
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

    private LivingEntity nearest(double range, boolean forElytra) {
        LivingEntity best = null;
        for (Entity en : mc.level.entitiesForRendering()) {
            if (!valid(en, range)) continue;
            if (forElytra && skipFlying.get() && en instanceof LivingEntity le && le.isFallFlying()) continue;
            if (best == null || mc.player.distanceTo(en) < mc.player.distanceTo(best)) best = (LivingEntity) en;
        }
        return best;
    }

    /** Hits the target. snap = turn to it first (auto smash); otherwise the frame aim already has it in view. */
    private boolean strike(LivingEntity t, boolean snap) {
        if (mc.player.distanceTo(t) > reach.get()) return false;
        if (snap) {
            float[] a = angles(t.position().add(0, t.getBbHeight() * 0.5, 0));
            mc.player.setYRot(a[0]);
            mc.player.setXRot(a[1]);
        }
        mc.gameMode.attack(mc.player, t);
        mc.player.swing(InteractionHand.MAIN_HAND);
        return true;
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
        if (!hasChestplate()) return "No chestplate to swap to: without one you're still gliding when you hit, and gliding hits can't smash.";
        if (needRockets && findHotbar(s -> s.is(Items.FIREWORK_ROCKET)) < 0) return "No rockets in your hotbar (Auto mode needs them to climb).";
        return null;
    }

    /** Swaps the chest slot with an elytra (true) or the best chestplate (false) from the inventory. */
    private boolean equip(boolean wantElytra) {
        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (wantElytra ? chest.is(Items.ELYTRA) : (!chest.isEmpty() && !chest.is(Items.ELYTRA))) return true;
        var inv = mc.player.getInventory();
        int from = -1, bestArmor = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (wantElytra) { if (s.is(Items.ELYTRA) && s.getDamageValue() < s.getMaxDamage() - 1) { from = i; break; } }
            else if (s.is(ItemTags.CHEST_ARMOR)) {
                int v = s.getMaxDamage() + s.getEnchantments().size() * 50;
                if (v > bestArmor) { bestArmor = v; from = i; }
            }
        }
        if (from < 0) return false;
        return InvUtils.move(from, 38); // 38 = chest armour slot
    }

    /** Swap point: the setting, or further out when diving fast (about 5 ticks ahead so the server has stopped the glide). */
    private double swapAt() { return Math.max(swapDistance.get(), mc.player.getDeltaMovement().length() * 5); }

    private LivingEntity pickTarget() {
        if (target != null && target.isAlive() && valid(target, elyRange.get() * 1.5)
            && !(skipFlying.get() && target.isFallFlying())) return target;
        LivingEntity t = nearest(elyRange.get(), true);
        if (t != null && t != target) Notifications.push("Elytra mace", "Target: " + t.getName().getString(), Notifications.Kind.INFO);
        return t;
    }

    // ---------- elytra mace: Assist (you fly) ----------

    private void elytraAssist() {
        var p = mc.player;
        phase = Phase.Idle;
        String miss = missingGear(false);
        if (miss != null) { setStatus(miss); return; }
        target = pickTarget();

        // landed or stopped falling after a dive: put the elytra back on for the next one
        if (swappedForDive && (p.onGround() || p.isInWater() || (p.getDeltaMovement().y > -0.05 && !p.isFallFlying() && strikeTicks > 10))) {
            if (reEquip.get()) equip(true);
            swappedForDive = false;
        }
        if (swappedForDive) strikeTicks++;
        if (target == null) { setStatus("No target in range."); return; }

        Vec3 aimPoint = target.position().add(0, target.getBbHeight() * 0.5, 0);
        float[] a = angles(aimPoint);
        float off = SmoothAim.diff(a);
        double dist = p.distanceTo(target);
        boolean airborne = p.isFallFlying() || (!p.onGround() && p.getDeltaMovement().y < -0.2);

        if (!airborne) { setStatus("Ready: take off and dive at " + target.getName().getString() + "."); return; }
        // pull your camera onto them while they're roughly in front of you
        if (off <= aimFov.get()) aim(a[0], a[1], aimStrength.get(), 720);

        if (p.isFallFlying()) {
            boolean diving = p.getDeltaMovement().y < -0.3 && p.getY() > target.getY();
            if (diving) drawMace(dist);
            if (diving && dist <= swapAt() && off <= 35) {
                equip(false); // glide ends, fall distance stays
                swappedForDive = true;
                strikeTicks = 0;
                setStatus("Swapped to chestplate: smash incoming.");
            } else setStatus(diving ? String.format("Diving: %.0f blocks, fall %.0f", dist, fall()) : "Get above them and dive (look down at them).");
        }
        if (!p.isFallFlying() && canSmash()) {
            int mace = bestMace(target);
            if (mace >= 0) p.getInventory().setSelectedSlot(mace);
            if (strikeTicks >= 1 && dist <= reach.get() && off <= 60) {
                strike(target, false);
                lastHit = String.format("ely mace %.1f blocks → ~%.0f dmg", fall(), predicted(p.getMainHandItem()));
                if (reEquip.get()) equip(true);
                swappedForDive = false;
            }
        }
    }

    // ---------- elytra mace: Auto (it flies) ----------

    private void setPhase(Phase p) { phase = p; phaseTicks = 0; }

    private void elytraAuto() {
        var p = mc.player;
        phaseTicks++;
        String miss = missingGear(true);
        if (miss != null) { setStatus(miss); if (phase != Phase.Idle) setPhase(Phase.Idle); return; }
        target = pickTarget();
        if (target == null) {
            setStatus("No target in range" + (skipFlying.get() ? " (flying players are skipped)." : "."));
            if (phase != Phase.Idle) setPhase(Phase.Idle);
            return;
        }
        if (phase == Phase.Idle) setPhase(p.isFallFlying() ? Phase.Climb : Phase.Takeoff);

        Vec3 tp = target.position();
        float[] at = angles(tp.add(0, target.getBbHeight() * 0.5, 0));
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
                if (p.onGround()) { p.jumpFromGround(); return; }
                if (p.getDeltaMovement().y < 0) startGlide();
            }
            // 1. rocket up into the sky near them
            case Climb -> {
                if (!p.isFallFlying()) { setPhase(Phase.Takeoff); return; }
                setStatus(String.format("Climbing %.0f / %.0f above target", above, wantAbove));
                if (horiz > 12) aim(at[0], -35, 10, turn); else aim(p.getYRot(), -80, 10, turn);
                if (p.getDeltaMovement().length() * 20 < 30) rocket();
                if (above >= wantAbove && horiz < 20) { equip(false); setPhase(Phase.Approach); }
                else if (phaseTicks > 300) {
                    if (above > 12) { setStatus("Can't get higher: dropping from here."); equip(false); setPhase(Phase.Approach); }
                    else phaseTicks = 0;
                }
            }
            // 2. chestplate on: drop, turn around and lock onto them
            case Approach -> {
                setStatus("Chestplate on: locking on to " + target.getName().getString());
                if (wearingElytra()) equip(false);
                aim(at[0], at[1], 20, turn * 2);
                if (dist <= swapAt() + 2) { setPhase(Phase.Strike); strikeTicks = 0; } // already close: just fall onto them
                else if (phaseTicks >= 6 && SmoothAim.diff(at) < 8) setPhase(Phase.Dive);
                else if (phaseTicks > 30) setPhase(Phase.Dive);
            }
            // 3. elytra back on, rocket straight down at them
            case Dive -> {
                double rs = combo > 0 ? returnSpeed.get() / 5 : 1;
                aim(at[0], at[1], 25 * rs, turn * 2 * rs);
                if (!p.isFallFlying()) {
                    setStatus("Elytra on: rocketing down");
                    if (!wearingElytra()) { if (!equip(true)) { setStatus("No elytra (worn or in your inventory)."); setPhase(Phase.Strike); } return; }
                    startGlide();
                    if (phaseTicks > 10) { setPhase(Phase.Strike); strikeTicks = 0; } // couldn't glide: fall onto them
                    return;
                }
                if (combo > 0) {
                    // back to them after a Wind Burst: rockets more often the higher return-speed is (none at 1-3)
                    if (returnSpeed.get() >= 4 && rocketTimer == 0 && dist > swapAt() + 4) {
                        rocket();
                        rocketTimer = (int) Math.max(4, rocketDelay.get() * 4 / returnSpeed.get());
                    }
                } else if (rocketTimer == 0 && p.getDeltaMovement().y > -1.2 && above > 8) rocket();
                setStatus(String.format("Diving: %.0f blocks, fall %.0f", dist, fall()));
                drawMace(dist);
                // 4. right before impact: chestplate on, mace out
                if (dist <= swapAt() || above < 4) { equip(false); setPhase(Phase.Strike); strikeTicks = 0; }
                else if (above < -2 || phaseTicks > 120) setPhase(Phase.Climb); // overshot
            }
            case Strike -> {
                strikeTicks++;
                setStatus("Smash!");
                if (wearingElytra()) equip(false);
                aim(at[0], at[1], 18, 900);
                int mace = bestMace(target);
                if (mace >= 0) p.getInventory().setSelectedSlot(mace);
                // camera was already locked on during the dive: no snap, just hit once it's on them
                if (canSmash() && dist <= reach.get() && (SmoothAim.diff(at) < 30 || strikeTicks > 6)) {
                    strike(target, false);
                    hits++;
                    lastHit = String.format("ely mace %.1f blocks → ~%.0f dmg", fall(), predicted(p.getMainHandItem()))
                        + (combo > 0 ? " (combo " + (combo + 1) + ")" : "");
                    if (windCombo.get() && level(p.getMainHandItem(), Enchantments.WIND_BURST) > 0 && (maxCombo.get() == 0 || combo + 1 < maxCombo.get())) { combo++; setPhase(Phase.Bounce); }
                    else { combo = 0; setPhase(Phase.Recover); }
                } else if (p.onGround() || strikeTicks > 40 || (strikeTicks > 3 && p.getY() < tp.y - 1)) {
                    setStatus("Missed: going again.");
                    setPhase(Phase.Recover);
                }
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
                // leave the launch: 10 = while still rising a bit, 5 = at the top, 1 = after falling for a moment
                if (p.getDeltaMovement().y > (returnSpeed.get() - 5) * 0.08) return;
                if (dist <= swapAt() + 3) { setPhase(Phase.Strike); strikeTicks = 0; } // right above them: fall on them
                else setPhase(Phase.Dive); // they moved: elytra + rocket back to them
            }
            case Recover -> {
                combo = 0;
                if (phaseTicks == 1) equip(true); // elytra back on before landing
                if (!loop.get()) { target = null; setPhase(Phase.Idle); elytra.set(false); return; }
                if (phaseTicks > 3) setPhase(Phase.Takeoff);
            }
            default -> {}
        }
    }

    /** Mace in hand early, once within mace-draw-distance (rockets still work: they swap and come back). */
    private void drawMace(double dist) {
        if (maceDraw.get() <= 0 || dist > maceDraw.get()) return;
        int mace = bestMace(target);
        if (mace >= 0 && mc.player.getInventory().getSelectedSlot() != mace) mc.player.getInventory().setSelectedSlot(mace);
    }

    private void startGlide() {
        var p = mc.player;
        if (p.onGround() || p.isFallFlying() || !wearingElytra()) return;
        if (p.tryToStartFallFlying())
            mc.getConnection().send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
    }

    private void rocket() {
        if (rocketTimer > 0) return;
        int slot = findHotbar(s -> s.is(Items.FIREWORK_ROCKET));
        if (slot < 0) return;
        int old = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(slot);
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.player.getInventory().setSelectedSlot(old);
        rocketTimer = rocketDelay.get();
    }

    // ---------- every frame: smooth camera + render ----------

    @EventHandler
    private void onRender(Render3DEvent e) {
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0.016 : Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        if (mc.player == null) return;
        if (want != null && mc.gui.screen() == null) SmoothAim.step(want, wantSpeed, wantMax, 1, dt, false);

        if (!render.get() || target == null || !elytra.get()) return;
        var t = target;
        e.renderer.boxLines(t.getX() - 0.4, t.getY(), t.getZ() - 0.4, t.getX() + 0.4, t.getY() + t.getBbHeight(), t.getZ() + 0.4, color.get(), 0);
        e.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, t.getX(), t.getY() + 1, t.getZ(), color.get());
    }

    @Override
    public String getInfoString() {
        if (elytra.get() && target != null) return (assist() ? "assist " : phase.name().toLowerCase() + " ") + target.getName().getString();
        return canSmash() ? String.format("%.1fb", fall()) : null;
    }
}
