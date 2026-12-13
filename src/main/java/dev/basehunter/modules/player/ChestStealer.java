package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;

/** Loots stash chests and shulkers fast. */
public class ChestStealer extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("delay-ticks").description("Ticks between slots (0 = all at once).").defaultValue(1).range(0, 10).build());
    private final Setting<Boolean> chests = sgGeneral.add(new BoolSetting.Builder().name("chests").description("Chests, barrels, ender chests.").defaultValue(true).build());
    private final Setting<Boolean> shulkers = sgGeneral.add(new BoolSetting.Builder().name("shulkers").defaultValue(true).build());
    private final Setting<Integer> startDelay = sgGeneral.add(new IntSetting.Builder().name("open-delay").description("Ticks to wait after opening before taking items (looks more human).").defaultValue(3).range(0, 20).build());
    private final Setting<Boolean> randomOrder = sgGeneral.add(new BoolSetting.Builder().name("random-order").description("Takes slots in random order instead of top to bottom.").defaultValue(true).build());
    private final Setting<Boolean> autoClose = sgGeneral.add(new BoolSetting.Builder().name("auto-close").defaultValue(true).build());

    private int timer, openTicks;
    private final java.util.Random random = new java.util.Random();

    public ChestStealer() {
        super(Category.Player, "chest-stealer", "Takes everything out of chests and shulker boxes you open.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>)) { openTicks = 0; return; }
        AbstractContainerMenu menu = mc.player.containerMenu;
        int size;
        if (menu instanceof ChestMenu c && chests.get()) size = c.getRowCount() * 9;
        else if (menu instanceof ShulkerBoxMenu && shulkers.get()) size = 27;
        else return;
        if (openTicks++ < startDelay.get()) return;
        if (timer > 0) { timer--; return; }
        java.util.List<Integer> order = new java.util.ArrayList<>();
        for (int i = 0; i < size; i++) order.add(i);
        if (randomOrder.get()) java.util.Collections.shuffle(order, random);
        for (int i : order) {
            if (!menu.slots.get(i).hasItem()) continue;
            mc.gameMode.handleContainerInput(menu.containerId, i, 0, ContainerInput.QUICK_MOVE, mc.player);
            if (delay.get() > 0) { timer = delay.get(); return; }
        }
        boolean empty = true;
        for (int i = 0; i < size; i++) if (menu.slots.get(i).hasItem()) { empty = false; break; }
        if (empty && autoClose.get()) mc.player.closeContainer();
    }
}
