package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.InvUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class AutoEat extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> hunger = sgGeneral.add(new IntSetting.Builder().name("hunger-threshold").description("Eat when food is at or below this (20 = full).").defaultValue(14).range(1, 19).build());
    private final Setting<Integer> healthTrigger = sgGeneral.add(new IntSetting.Builder().name("health-threshold").description("Also eat when health is at or below this (0 = off). Good with gapples.").defaultValue(0).range(0, 19).build());
    private final Setting<Boolean> preferGapples = sgGeneral.add(new BoolSetting.Builder().name("prefer-gapples-when-low").description("Eat golden apples first when the health trigger fires.").defaultValue(true).build());
    private final Setting<Boolean> avoidBad = sgGeneral.add(new BoolSetting.Builder().name("avoid-bad-food").description("Skips rotten flesh, spider eyes, chorus fruit, etc.").defaultValue(true).build());

    private boolean eating;

    public AutoEat() {
        super(Category.Player, "auto-eat", "Eats food from your hotbar when you get hungry.");
    }

    private boolean good(ItemStack s) {
        if (!s.has(DataComponents.FOOD)) return false;
        if (avoidBad.get() && (s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO) || s.is(Items.PUFFERFISH)
            || s.is(Items.CHORUS_FRUIT) || s.is(Items.SUSPICIOUS_STEW))) return false;
        return true;
    }

    @Override
    public void onDeactivate() { stop(); }

    private void stop() {
        if (eating) {
            mc.options.keyUse.setDown(false);
            InvUtils.swapBack();
            eating = false;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        boolean lowHealth = healthTrigger.get() > 0 && mc.player.getHealth() <= healthTrigger.get();
        boolean hungry = mc.player.getFoodData().getFoodLevel() <= hunger.get() || lowHealth;
        if (eating) {
            if (!hungry || !good(mc.player.getMainHandItem()) && !good(mc.player.getOffhandItem())) { stop(); return; }
            mc.options.keyUse.setDown(true);
            return;
        }
        if (!hungry || mc.gui.screen() != null) return;
        InvUtils.FindItemResult food = lowHealth && preferGapples.get()
            ? InvUtils.findInHotbar(Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_APPLE) : new InvUtils.FindItemResult(-1, 0);
        if (!food.found()) food = InvUtils.findInHotbar(this::good);
        if (!food.found()) return;
        InvUtils.swap(food.slot(), true);
        mc.options.keyUse.setDown(true);
        eating = true;
    }
}
