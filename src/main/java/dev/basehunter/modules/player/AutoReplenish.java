package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.InvUtils;
import net.minecraft.world.item.ItemStack;

public class AutoReplenish extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> threshold = sgGeneral.add(new IntSetting.Builder().name("threshold").description("Refill a hotbar stack when it drops to this many.").defaultValue(8).range(1, 63).build());
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("delay-ticks").defaultValue(3).range(0, 20).build());
    private final Setting<Boolean> offhand = sgGeneral.add(new BoolSetting.Builder().name("offhand").description("Also refill the offhand (gapples, crystals...).").defaultValue(true).build());

    private int timer;

    public AutoReplenish() {
        super(Category.Player, "auto-replenish", "Refills hotbar stacks from your inventory as you use them.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (timer > 0) { timer--; return; }
        var p = mc.player;
        if (mc.gui.screen() != null || p.containerMenu != p.inventoryMenu) return;
        for (int i = 0; i <= 9; i++) {
            int slot = i == 9 ? InvUtils.OFFHAND : i;
            if (slot == InvUtils.OFFHAND && !offhand.get()) continue;
            ItemStack s = p.getInventory().getItem(slot);
            if (s.isEmpty() || !s.isStackable() || s.getCount() > threshold.get()) continue;
            for (int j = 9; j < 36; j++) {
                ItemStack from = p.getInventory().getItem(j);
                if (!from.isEmpty() && ItemStack.isSameItemSameComponents(s, from)) {
                    InvUtils.move(j, slot);
                    timer = delay.get();
                    return;
                }
            }
        }
    }
}
