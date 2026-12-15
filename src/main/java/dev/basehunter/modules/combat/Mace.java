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
 *   <li><b>Auto mace:</b> when you hit something while a smash attack is possible (falling more than 1.5 blocks, not
 *   gliding), switches to your best mace first: Density for big falls, Breach against heavy armour for short ones.
 *   <b>Auto smash</b> also swings for you when you're falling onto someone in reach.</li>
 *   <li><b>Shield breaker:</b> if they're blocking with a shield, hits with an axe first to disable it.</li>
 *   <li><b>Elytra mace:</b> picks a target, climbs above them with rockets, dives straight at them (a steep dive keeps
 *   building fall distance), swaps the elytra for a chestplate just before impact so the smash counts, hits with the
 *   mace, then puts the elytra back on and climbs again.</li>
 *   <li><b>Wind charge jump:</b> on the ground next to a target, fires a wind charge at your feet to launch up for a smash.</li>
 * </ul>
 * The server works out the real damage. Nothing here changes it.
 */
public class Mace extends Module {
    public enum Phase { Idle, Takeoff, Climb, Approach, Dive, Strike, Recover }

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
        .description("Fly up, dive onto the nearest target, swap to a chestplate just before impact and smash. Needs an elytra or chestplate worn, the other in your inventory, a mace and rockets.").defaultValue(false).build());
    private final Setting<Integer> elyRange = sgEly.add(new IntSetting.Builder().name("target-range").description("How far away to pick a target.").defaultValue(48).range(8, 160).build());
    private final Setting<Integer> height = sgEly.add(new IntSetting.Builder().name("dive-height").description("How high above the target to start the dive.").defaultValue(30).range(8, 120).build());
    private final Setting<Double> swapDistance = sgEly.add(new DoubleSetting.Builder().name("swap-distance")
        .description("Swap the elytra for the chestplate this close to the target (blocks). Too close and the glide is still on when you hit.").defaultValue(7).range(3, 20).build());
    private final Setting<Boolean> loop = sgEly.add(new BoolSetting.Builder().name("repeat").description("Climb back up and dive again after each hit.").defaultValue(true).build());
    private final Setting<Integer> rocketDelay = sgEly.add(new IntSetting.Builder().name("rocket-delay").description("Ticks between rockets while climbing.").defaultValue(25).range(5, 100).build());
    private final Setting<Double> turnSpeed = sgEly.add(new DoubleSetting.Builder().name("turn-speed").description("Degrees per tick while steering.").defaultValue(12).range(2, 90).build());

    private final Setting<Boolean> windJump = sgWind.add(new BoolSetting.Builder().name("wind-charge-jump")
        .description("On the ground near a target, fire a wind charge at your feet to launch up for a smash.").defaultValue(false).build());
    private final Setting<Double> windRange = sgWind.add(new DoubleSetting.Builder().name("wind-range").description("Target must be this close.").defaultValue(4).range(1, 8).visible(windJump::get).build());
    private final Setting<Integer> windCooldown = sgWind.add(new IntSetting.Builder().name("wind-cooldown").description("Ticks between wind charge jumps.").defaultValue(30).range(10, 200).visible(windJump::get).build());

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder().name("target-line").description("Line to the elytra-mace target and a box around them.").defaultValue(true).build());
    private final Setting<SettingColor> color = sgRender.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 220)).build());

    private Phase phase = Phase.Idle;
    private LivingEntity target;
    private int rocketTimer, windTimer, swapBackSlot = -1, swapBackTicks, phaseTicks, strikeTicks;
    private boolean resending;
    private String lastHit = "";

    public static Mace INSTANCE;

    public Mace() {
        super(Category.Combat, "mace", "Mace PvP: auto mace swap and smash, shield breaker, wind charge jumps and full elytra mace (dive, swap, smash, repeat).");
        INSTANCE = this;
    }

    public Phase phase() { return phase; }
    public LivingEntity target() { return target; }
    public String lastHit() { return lastHit; }

    @Override
    public void onDeactivate() {
        if (mc.options != null) mc.options.keyUp.setDown(false);
        phase = Phase.Idle;
        target = null;
    }

    // ---------- damage maths (vanilla 26.2 numbers) ----------

    /** Blocks fallen, as the client sees it. */
    public double fall() { return mc.player == null ? 0 : mc.player.fallDistance; }

    /** True when the next hit would be a smash attack: fallen more than 1.5 blocks and not gliding. */
    public boolean canSmash() { return mc.player != null && mc.player.fallDistance > 1.5 && !mc.player.isFallFlying(); }

    /** Extra damage a mace smash adds for a fall: 4/block for the first 3, 2/block up to 8, then 1/block; Density adds 0.5/block per level. */
    public static double smashBonus(double fall, int density) {
        if (fall <= 1.5) return 0;
        double b = fall <= 3 ? 4 * fall : fall <= 8 ? 12 + 2 * (fall - 3) : 22 + (fall - 8);
        return b + density * 0.5 * fall;
    }

    /** Damage before armour: mace base 6 plus the smash bonus. */
    public double predicted(ItemStack mace) { return 6 + smashBonus(fall(), level(mace, Enchantments.DENSITY)); }

    private int level(ItemStack s, ResourceKey<Enchantment> key) {
        if (mc.level == null || s.isEmpty()) return 0;
        Holder<Enchantment> h = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
        return EnchantmentHelper.getItemEnchantmentLevel(h, s);
    }

    /** Best mace in the hotbar for this fall and target: Density for big falls, Breach for short falls on armoured targets. */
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
            // Breach takes 15% of armour effectiveness per level: worth most on low falls against full armour
            score += level(s, Enchantments.BREACH) * 0.15 * armor * (f < 8 ? 1.5 : 0.6);
            if (score > bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    private int findHotbar(java.util.function.Predicate<ItemStack> p) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < 9; i++) if (p.test(inv.getItem(i))) return i;
        return -1;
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
        // re-send the hit with the right item in hand (the slot change goes out first)
        e.cancel();
        int old = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(slot);
        resending = true;
        try { mc.gameMode.attack(mc.player, le); } finally { resending = false; }
        noteHit(le, slot);
        if (swapBack.get()) { swapBackSlot = old; swapBackTicks = 2; }
    }

    /** Axe for a raised shield, mace when a smash is possible, otherwise nothing (-1). */
    private int pickWeapon(LivingEntity t) {
        if (shieldBreak.get() && t instanceof Player pl && pl.isBlocking()) {
            int axe = findHotbar(s -> s.is(ItemTags.AXES));
            if (axe >= 0) return axe;
        }
        if (canSmash()) return bestMace(t);
        return -1;
    }

    private void noteHit(LivingEntity t, int slot) {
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

        if (elytra.get()) { elytraMace(); return; }
        if (phase != Phase.Idle) { phase = Phase.Idle; mc.options.keyUp.setDown(false); }

        LivingEntity near = nearest(reach.get() + 0.5);
        if (autoSmash.get() && near != null && canSmash() && fall() >= minFall.get() && mc.player.getDeltaMovement().y < 0) strike(near);
        if (windJump.get() && windTimer == 0 && mc.player.onGround()) {
            LivingEntity w = nearest(windRange.get());
            if (w != null) windJump();
        }
    }

    private LivingEntity nearest(double range) {
        LivingEntity best = null;
        for (Entity en : mc.level.entitiesForRendering())
            if (valid(en, range) && (best == null || mc.player.distanceTo(en) < mc.player.distanceTo(best))) best = (LivingEntity) en;
        return best;
    }

    /** Looks at the target and hits it (auto-mace picks the weapon via the attack hook). */
    private void strike(LivingEntity t) {
        if (mc.player.distanceTo(t) > reach.get()) return;
        float[] a = angles(t.position().add(0, t.getBbHeight() * 0.5, 0));
        mc.player.setYRot(a[0]);
        mc.player.setXRot(a[1]);
        mc.gameMode.attack(mc.player, t);
        mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private void windJump() {
        int slot = findHotbar(s -> s.is(Items.WIND_CHARGE));
        if (slot < 0) return;
        int old = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(slot);
        mc.player.setXRot(90);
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

    private void steer(float yaw, float pitch) {
        float max = turnSpeed.get().floatValue();
        mc.player.setYRot(mc.player.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - mc.player.getYRot()), -max, max));
        mc.player.setXRot(Mth.clamp(mc.player.getXRot() + Mth.clamp(pitch - mc.player.getXRot(), -max, max), -90, 90));
    }

    // ---------- elytra mace ----------

    private boolean wearingElytra() { return mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA); }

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

    private void setPhase(Phase p) { phase = p; phaseTicks = 0; }

    private void elytraMace() {
        var p = mc.player;
        phaseTicks++;
        if (target == null || !target.isAlive() || p.distanceTo(target) > elyRange.get() * 1.5) {
            target = null;
            for (Entity en : mc.level.entitiesForRendering())
                if (valid(en, elyRange.get()) && (target == null || p.distanceTo(en) < p.distanceTo(target))) target = (LivingEntity) en;
            if (target == null) { if (phase != Phase.Idle) { mc.options.keyUp.setDown(false); setPhase(Phase.Idle); } return; }
            Notifications.push("Elytra mace", "Target: " + target.getName().getString(), Notifications.Kind.INFO);
            if (phase == Phase.Idle) setPhase(p.isFallFlying() ? Phase.Climb : Phase.Takeoff);
        }
        if (findHotbar(s -> s.is(Items.MACE)) < 0) { warning("No mace in your hotbar."); toggle(); return; }

        Vec3 tp = target.position();
        double horiz = Math.hypot(tp.x - p.getX(), tp.z - p.getZ());
        double above = p.getY() - tp.y;
        switch (phase) {
            case Idle -> setPhase(p.isFallFlying() ? Phase.Climb : Phase.Takeoff);
            case Takeoff -> {
                if (!wearingElytra() && !equip(true)) { warning("No elytra to fly with."); toggle(); return; }
                if (p.isFallFlying()) { setPhase(Phase.Climb); return; }
                if (p.onGround()) { p.jumpFromGround(); return; }
                if (p.getDeltaMovement().y < 0 && p.tryToStartFallFlying()) {
                    mc.getConnection().send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
                    p.setXRot(-50);
                    rocket();
                }
                if (phaseTicks > 60) setPhase(Phase.Takeoff);
            }
            case Climb -> {
                if (!p.isFallFlying()) { setPhase(Phase.Takeoff); return; }
                steer(angles(tp)[0], -45);
                mc.options.keyUp.setDown(true);
                if (p.getDeltaMovement().length() * 20 < 25) rocket();
                if (above >= height.get()) setPhase(Phase.Approach);
            }
            case Approach -> {
                if (!p.isFallFlying()) { setPhase(Phase.Takeoff); return; }
                // fly level to a point above them; start the dive when the angle down is steep enough
                steer(angles(tp)[0], above < height.get() - 6 ? -25 : 0);
                if (above < height.get() - 10 && rocketTimer == 0) rocket();
                if (horiz < above * 0.9) setPhase(Phase.Dive);
            }
            case Dive -> {
                if (!p.isFallFlying()) { setPhase(Phase.Strike); return; }
                float[] a = angles(tp.add(0, target.getBbHeight() * 0.5, 0));
                steer(a[0], Math.max(a[1], 35)); // steep: diving faster than 0.5 b/t keeps building fall distance
                if (p.distanceTo(target) <= swapDistance.get() || above < 4) {
                    equip(false); // glide stops once the elytra is off; the fall distance stays
                    setPhase(Phase.Strike);
                    strikeTicks = 0;
                }
                if (horiz > above * 2.5 && phaseTicks > 20) setPhase(Phase.Approach); // overshot
            }
            case Strike -> {
                strikeTicks++;
                float[] a = angles(tp.add(0, target.getBbHeight() * 0.5, 0));
                mc.player.setYRot(a[0]);
                mc.player.setXRot(a[1]);
                int mace = bestMace(target);
                if (mace >= 0) p.getInventory().setSelectedSlot(mace);
                // one tick after the swap so the server has stopped the glide
                if (strikeTicks >= 2 && canSmash() && p.distanceTo(target) <= reach.get()) {
                    mc.gameMode.attack(p, target);
                    p.swing(InteractionHand.MAIN_HAND);
                    lastHit = String.format("ely mace %.1f blocks → ~%.0f dmg", fall(), predicted(p.getMainHandItem()));
                    setPhase(Phase.Recover);
                } else if (p.onGround() || strikeTicks > 40) setPhase(Phase.Recover); // missed
            }
            case Recover -> {
                if (phaseTicks == 1) equip(true);
                if (!loop.get()) { mc.options.keyUp.setDown(false); target = null; setPhase(Phase.Idle); toggleElytraOff(); return; }
                if (phaseTicks > 3) setPhase(Phase.Takeoff);
            }
        }
    }

    private void toggleElytraOff() { elytra.set(false); }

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

    @EventHandler
    private void onRender(Render3DEvent e) {
        if (!render.get() || target == null || !elytra.get()) return;
        var t = target;
        e.renderer.boxLines(t.getX() - 0.4, t.getY(), t.getZ() - 0.4, t.getX() + 0.4, t.getY() + t.getBbHeight(), t.getZ() + 0.4, color.get(), 0);
        e.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, t.getX(), t.getY() + 1, t.getZ(), color.get());
    }

    @Override
    public String getInfoString() {
        if (elytra.get() && target != null) return phase.name().toLowerCase() + " " + target.getName().getString();
        return canSmash() ? String.format("%.1fb", fall()) : null;
    }
}
