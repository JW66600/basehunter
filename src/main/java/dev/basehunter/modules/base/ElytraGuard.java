package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.event.TickEvent;
import dev.basehunter.settings.*;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.util.InvUtils;
import dev.basehunter.event.EventHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Keeps long AFK elytra flights alive: swaps in a fresh elytra before yours breaks, fires rockets when you slow
 * down (vanilla elytra flight), and warns / stops / disconnects when you run out of elytras or rockets.
 */
public class ElytraGuard extends Module {
    public enum OutAction { Warn, StopPilot, Disconnect }

    private final SettingGroup sgSwap = settings.createGroup("Elytra Swap");
    private final SettingGroup sgRocket = settings.createGroup("Rockets");
    private final SettingGroup sgOut = settings.createGroup("Running Out");

    private final Setting<Boolean> autoSwap = sgSwap.add(new BoolSetting.Builder()
        .name("auto-swap").description("Swap to another elytra from your inventory when durability is low.").defaultValue(true).build());

    private final Setting<Integer> minDurability = sgSwap.add(new IntSetting.Builder()
        .name("min-durability").description("Swap when the worn elytra has this much durability left.").defaultValue(10).min(1).sliderMax(100).build());

    private final Setting<Boolean> autoRocket = sgRocket.add(new BoolSetting.Builder()
        .name("auto-rocket").description("Fires a rocket from your hotbar when gliding slower than min-speed.").defaultValue(false).build());

    private final Setting<Double> minSpeed = sgRocket.add(new DoubleSetting.Builder()
        .name("min-speed").description("Blocks per second.").defaultValue(18).min(1).sliderMax(60).visible(autoRocket::get).build());

    private final Setting<Integer> rocketCooldown = sgRocket.add(new IntSetting.Builder()
        .name("cooldown").description("Ticks between rockets.").defaultValue(40).min(5).sliderMax(200).visible(autoRocket::get).build());

    private final Setting<Integer> keepAltitude = sgRocket.add(new IntSetting.Builder()
        .name("min-altitude").description("Also fire a rocket (and pitch up) if you drop below this Y. -999 = off.")
        .defaultValue(-999).range(-999, 320).sliderRange(-64, 320).visible(autoRocket::get).build());

    private final Setting<OutAction> outAction = sgOut.add(new EnumSetting.Builder<OutAction>()
        .name("when-out").description("What to do when you have no spare elytra / no rockets.").defaultValue(OutAction.Warn).build());

    private final Setting<Integer> lowRockets = sgOut.add(new IntSetting.Builder()
        .name("low-rocket-warning").defaultValue(16).min(0).sliderMax(128).build());

    private int rocketTimer;
    private boolean warnedElytra, warnedRockets;

    public ElytraGuard() {
        super(Category.BaseHunting, "elytra-guard", "Auto elytra swap, auto rockets and out-of-supplies handling for AFK flights.");
    }

    @Override
    public void onActivate() {
        warnedElytra = warnedRockets = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.gameMode == null) return;
        if (rocketTimer > 0) rocketTimer--;

        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (autoSwap.get() && chest.is(Items.ELYTRA) && durability(chest) <= minDurability.get()) {
            InvUtils.FindItemResult spare = InvUtils.find(s -> s.is(Items.ELYTRA) && durability(s) > minDurability.get());
            if (spare.found() && !spare.isArmor()) {
                InvUtils.move(spare.slot(), 38);
                info("Swapped elytra (old one had %d durability).", durability(chest));
                warnedElytra = false;
            } else if (!warnedElytra) {
                warnedElytra = true;
                out("Elytra at " + durability(chest) + " durability and no spare!");
            }
        }

        if (!autoRocket.get() || !mc.player.isFallFlying()) return;

        int rockets = InvUtils.find(Items.FIREWORK_ROCKET).count();
        if (rockets <= lowRockets.get() && !warnedRockets) {
            warnedRockets = true;
            if (rockets == 0) out("Out of rockets!");
            else warning("Only %d rockets left.", rockets);
        }
        if (rockets > lowRockets.get()) warnedRockets = false;

        double speed = Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z) * 20;
        boolean low = keepAltitude.get() != -999 && mc.player.getY() < keepAltitude.get();
        if ((speed < minSpeed.get() || low) && rocketTimer == 0) {
            InvUtils.FindItemResult rocket = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
            if (!rocket.found()) return;
            if (low) mc.player.setXRot(-30);
            if (rocket.isOffhand()) {
                mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
            } else {
                InvUtils.swap(rocket.slot(), true);
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                InvUtils.swapBack();
            }
            rocketTimer = rocketCooldown.get();
        }
    }

    private void out(String msg) {
        warning(msg);
        if (mc.player != null) mc.player.playSound(SoundEvents.ANVIL_LAND, 1f, 1f);
        switch (outAction.get()) {
            case StopPilot -> {
                for (Class<? extends Module> c : java.util.List.of(SearchPilot.class, TrailFollower.class)) {
                    Module m = Modules.get().get(c);
                    if (m.isActive()) m.toggle();
                }
            }
            case Disconnect -> mc.player.connection.getConnection().disconnect(Component.literal("[Base Hunter] " + msg));
            default -> {}
        }
    }

    private static int durability(ItemStack s) {
        return s.getMaxDamage() - s.getDamageValue();
    }
}
