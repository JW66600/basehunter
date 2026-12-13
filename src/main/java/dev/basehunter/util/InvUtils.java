package dev.basehunter.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/**
 * Inventory helpers (simplified from Meteor Client, GPL-3.0). Indices: 0-8 hotbar, 9-35 main,
 * 36-39 armor (boots, legs, chest, head), 40 offhand.
 */
public final class InvUtils {
    public static final int OFFHAND = 40;
    private static int previousSlot = -1;

    private InvUtils() {}

    public record FindItemResult(int slot, int count) {
        public boolean found() { return slot != -1; }
        public boolean isOffhand() { return slot == OFFHAND; }
        public boolean isHotbar() { return slot >= 0 && slot <= 8; }
        public boolean isArmor() { return slot >= 36 && slot <= 39; }
        public boolean isMainHand() { return Minecraft.getInstance().player != null && slot == Minecraft.getInstance().player.getInventory().getSelectedSlot(); }
        public InteractionHand getHand() { return isOffhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND; }
    }

    public static FindItemResult find(Predicate<ItemStack> good, int start, int end) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return new FindItemResult(-1, 0);
        int slot = -1, count = 0;
        for (int i = start; i <= end; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (!s.isEmpty() && good.test(s)) {
                if (slot == -1) slot = i;
                count += s.getCount();
            }
        }
        return new FindItemResult(slot, count);
    }

    public static FindItemResult find(Predicate<ItemStack> good) {
        FindItemResult off = find(good, OFFHAND, OFFHAND);
        FindItemResult main = find(good, 0, 35);
        if (off.found()) return new FindItemResult(off.slot(), off.count() + main.count());
        return main;
    }

    public static FindItemResult find(Item... items) { return find(s -> is(s, items)); }

    public static FindItemResult findInHotbar(Predicate<ItemStack> good) {
        FindItemResult off = find(good, OFFHAND, OFFHAND);
        if (off.found()) return off;
        return find(good, 0, 8);
    }

    public static FindItemResult findInHotbar(Item... items) { return findInHotbar(s -> is(s, items)); }

    private static boolean is(ItemStack s, Item... items) {
        for (Item i : items) if (s.is(i)) return true;
        return false;
    }

    public static boolean swap(int slot, boolean swapBack) {
        Minecraft mc = Minecraft.getInstance();
        if (slot == OFFHAND) return true;
        if (mc.player == null || slot < 0 || slot > 8) return false;
        if (swapBack && previousSlot == -1) previousSlot = mc.player.getInventory().getSelectedSlot();
        else if (!swapBack) previousSlot = -1;
        mc.player.getInventory().setSelectedSlot(slot);
        return true;
    }

    public static boolean swapBack() {
        if (previousSlot == -1) return false;
        boolean r = swap(previousSlot, false);
        previousSlot = -1;
        return r;
    }

    /** Converts an inventory index to a slot id in the player's own inventory screen. */
    public static int indexToId(int i) {
        if (i >= 0 && i <= 8) return 36 + i;
        if (i >= 9 && i <= 35) return i;
        if (i >= 36 && i <= 39) return 8 - (i - 36);
        if (i == OFFHAND) return 45;
        return -1;
    }

    private static boolean ready() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.gameMode != null && mc.player.containerMenu instanceof InventoryMenu;
    }

    private static void click(int id, int button, ContainerInput type) {
        Minecraft mc = Minecraft.getInstance();
        mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, id, button, type, mc.player);
    }

    /** Ticks left during which movement input is blocked (some anticheats flag inventory clicks while moving). */
    public static int freezeTicks;

    /**
     * Moves an inventory index into the offhand with one SWAP click, exactly what pressing the
     * offhand key (F) over a slot in your inventory sends.
     */
    public static boolean swapToOffhand(int from) {
        if (!ready()) return false;
        int id = indexToId(from);
        if (id < 0) return false;
        click(id, 40, ContainerInput.SWAP);
        return true;
    }

    /** Swaps the items in two inventory indices with pickup clicks. */
    public static boolean move(int from, int to) {
        if (!ready()) return false;
        int a = indexToId(from), b = indexToId(to);
        if (a < 0 || b < 0) return false;
        click(a, 0, ContainerInput.PICKUP);
        click(b, 0, ContainerInput.PICKUP);
        if (!Minecraft.getInstance().player.containerMenu.getCarried().isEmpty()) click(a, 0, ContainerInput.PICKUP);
        return true;
    }
}
