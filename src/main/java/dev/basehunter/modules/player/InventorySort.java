package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Inventory sorting and quick stacking with real clicks (the server sees normal inventory clicks).
 * Sort key: sorts the open chest/shulker/barrel, or your own inventory when nothing else is open.
 * Quick-stack key: with a container open, moves every item you carry that the container already has into it.
 */
public class InventorySort extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final KeybindSetting sortKey = sg.add(new KeybindSetting.Builder().name("sort-key")
        .description("Press in any inventory screen to sort it.").defaultValue(GLFW.GLFW_KEY_R).build());
    private final KeybindSetting stackKey = sg.add(new KeybindSetting.Builder().name("quick-stack-key")
        .description("Press with a chest open to put in everything the chest already has.").defaultValue(GLFW.GLFW_KEY_G).build());
    private final Setting<Boolean> hotbar = sg.add(new BoolSetting.Builder().name("include-hotbar")
        .description("Also sort / quick-stack your hotbar.").defaultValue(false).build());
    private final Setting<Integer> clicksPerTick = sg.add(new IntSetting.Builder().name("clicks-per-tick")
        .description("Higher is faster. Some servers kick for too many clicks at once.").defaultValue(6).range(1, 100).build());

    private List<Integer> sorting; // menu slot ids being sorted, null when idle
    private int containerId;

    public InventorySort() {
        super(Category.Player, "inventory-sort", "Sort any inventory with one key (R) and quick-stack into chests (G).");
        enabledByDefault = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (mc.player == null || mc.gameMode == null) { sorting = null; return; }
        boolean typing = mc.gui.screen() instanceof AbstractContainerScreen<?> s && s.getFocused() instanceof EditBox;
        boolean sortPressed = sortKey.pressed(), stackPressed = stackKey.pressed();
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>) || typing) { sorting = null; return; }
        AbstractContainerMenu menu = mc.player.containerMenu;

        if (sorting != null) {
            if (menu.containerId != containerId) { sorting = null; return; }
            for (int i = 0; i < clicksPerTick.get(); ) {
                int[] clicks = nextStep(menu, sorting);
                if (clicks == null) { sorting = null; break; }
                for (int slot : clicks) { click(menu, slot, ContainerInput.PICKUP); i++; }
            }
            return;
        }
        if (sortPressed) startSort(menu);
        else if (stackPressed) quickStack(menu);
    }

    /** Sorts the open container, or the player's own inventory. Public for the .sort command. */
    public void startSort(AbstractContainerMenu menu) {
        if (!menu.getCarried().isEmpty()) return;
        List<Integer> slots = new ArrayList<>();
        int total = menu.slots.size();
        if (menu instanceof InventoryMenu) {
            for (int i = 9; i <= 35; i++) slots.add(i);
            if (hotbar.get()) for (int i = 36; i <= 44; i++) slots.add(i);
        } else {
            int container = total - 36; // the last 36 slots are always the player's inventory
            if (container <= 0) return;
            for (int i = 0; i < container; i++) slots.add(i);
        }
        sorting = slots;
        containerId = menu.containerId;
    }

    /** Moves every stack you carry that the open container already holds into it. Returns how many stacks moved. */
    public int quickStack(AbstractContainerMenu menu) {
        if (menu instanceof InventoryMenu || !menu.getCarried().isEmpty()) return 0;
        int total = menu.slots.size(), container = total - 36;
        if (container <= 0) return 0;
        int moved = 0;
        int end = hotbar.get() ? total : total - 9;
        for (int p = container; p < end; p++) {
            ItemStack st = menu.getSlot(p).getItem();
            if (st.isEmpty()) continue;
            boolean has = false;
            for (int c = 0; c < container && !has; c++) has = ItemStack.isSameItemSameComponents(menu.getSlot(c).getItem(), st);
            if (!has) continue;
            click(menu, p, ContainerInput.QUICK_MOVE);
            moved++;
        }
        if (moved > 0) Notifications.push("Quick stack", moved + " stack" + (moved == 1 ? "" : "s") + " moved", Notifications.Kind.INFO);
        return moved;
    }

    private void click(AbstractContainerMenu menu, int slot, ContainerInput type) {
        mc.gameMode.handleContainerInput(menu.containerId, slot, 0, type, mc.player);
    }

    private static final Comparator<ItemStack> ORDER = Comparator
        .comparing(ItemStack::isEmpty)
        .thenComparingInt(s -> BuiltInRegistries.ITEM.getId(s.getItem()))
        .thenComparing(s -> s.getHoverName().getString())
        .thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed());

    /**
     * The next clicks to make, worked out from the menu as it is now (so it never gets out of sync).
     * First fills partial stacks of the same item, then puts stacks in order with swaps. Null when done.
     */
    static int[] nextStep(AbstractContainerMenu menu, List<Integer> slots) {
        int n = slots.size();
        // merge: a partial stack takes items from a later stack of the same thing
        for (int a = 0; a < n; a++) {
            ItemStack sa = menu.getSlot(slots.get(a)).getItem();
            if (sa.isEmpty() || sa.getCount() >= sa.getMaxStackSize()) continue;
            for (int b = a + 1; b < n; b++) {
                ItemStack sb = menu.getSlot(slots.get(b)).getItem();
                if (!sb.isEmpty() && ItemStack.isSameItemSameComponents(sa, sb)) {
                    // pick up b, drop on a (fills it), put any rest back in b
                    return sb.getCount() + sa.getCount() > sa.getMaxStackSize()
                        ? new int[]{slots.get(b), slots.get(a), slots.get(b)} : new int[]{slots.get(b), slots.get(a)};
                }
            }
        }
        // order: selection sort with swaps
        List<ItemStack> current = new ArrayList<>();
        for (int s : slots) current.add(menu.getSlot(s).getItem());
        List<ItemStack> wanted = new ArrayList<>(current);
        wanted.sort(ORDER);
        for (int p = 0; p < n; p++) {
            ItemStack want = wanted.get(p), have = current.get(p);
            if (same(want, have)) continue;
            for (int q = p + 1; q < n; q++) {
                if (!same(current.get(q), want)) continue;
                return have.isEmpty() ? new int[]{slots.get(q), slots.get(p)} : new int[]{slots.get(q), slots.get(p), slots.get(q)};
            }
        }
        return null;
    }

    private static boolean same(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return a.isEmpty() && b.isEmpty();
        return a.getCount() == b.getCount() && ItemStack.isSameItemSameComponents(a, b);
    }
}
