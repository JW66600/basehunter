package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.InvUtils;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Random;

public class AutoArmor extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> keepElytra = sgGeneral.add(new BoolSetting.Builder().name("keep-elytra").description("Don't swap your elytra for a chestplate.").defaultValue(true).build());
    private final Setting<Boolean> avoidBreaking = sgGeneral.add(new BoolSetting.Builder().name("swap-almost-broken").description("Replace pieces under 5% durability.").defaultValue(true).build());
    private final Setting<Boolean> skipBinding = sgGeneral.add(new BoolSetting.Builder().name("skip-curse-of-binding").defaultValue(true).build());
    private final Setting<Integer> minDelay = sgGeneral.add(new IntSetting.Builder().name("min-delay").defaultValue(2).range(0, 20).build());
    private final Setting<Integer> maxDelay = sgGeneral.add(new IntSetting.Builder().name("max-delay").defaultValue(5).range(0, 40).build());
    private final Setting<Boolean> inventoryOnly = sgGeneral.add(new BoolSetting.Builder().name("inventory-open-only").description("Only equip while your inventory is open (legit).").defaultValue(false).build());

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    private final Random random = new Random();
    private int timer;

    public AutoArmor() {
        super(Category.Combat, "auto-armor", "Wears the best armor in your inventory automatically.");
    }

    private EquipmentSlot slotOf(ItemStack s) {
        var eq = s.get(DataComponents.EQUIPPABLE);
        return eq == null ? null : eq.slot();
    }

    private double score(ItemStack s) {
        if (s.isEmpty()) return -1;
        if (s.isDamageableItem() && avoidBreaking.get() && s.getMaxDamage() - s.getDamageValue() < s.getMaxDamage() * 0.05) return 0;
        double base = s.getMaxDamage(); // durability tracks tier: leather < gold < chain < iron < diamond < netherite
        if (s.is(Items.TURTLE_HELMET)) base = 280;
        return base + s.getEnchantments().size() * 15;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (timer > 0) { timer--; return; }
        var p = mc.player;
        if (inventoryOnly.get() ? !(mc.gui.screen() instanceof InventoryScreen) : (mc.gui.screen() != null && !(mc.gui.screen() instanceof InventoryScreen))) return;
        if (p.containerMenu != p.inventoryMenu) return;
        for (int a = 0; a < 4; a++) {
            EquipmentSlot slot = SLOTS[a];
            ItemStack worn = p.getItemBySlot(slot);
            if (slot == EquipmentSlot.CHEST && keepElytra.get() && worn.is(Items.ELYTRA)) continue;
            if (skipBinding.get() && worn.getEnchantments().keySet().stream().anyMatch(h -> h.unwrapKey().map(k -> k.identifier().getPath().equals("binding_curse")).orElse(false))) continue;
            double cur = score(worn);
            int best = -1;
            double bestScore = cur;
            for (int i = 0; i < 36; i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (slotOf(s) != slot || s.is(Items.ELYTRA)) continue;
                double sc = score(s);
                if (sc > bestScore + 0.5) { bestScore = sc; best = i; }
            }
            if (best >= 0) {
                InvUtils.move(best, 36 + a);
                int lo = Math.min(minDelay.get(), maxDelay.get()), hi = Math.max(minDelay.get(), maxDelay.get());
                timer = lo + (hi > lo ? random.nextInt(hi - lo + 1) : 0);
                return;
            }
        }
    }
}
