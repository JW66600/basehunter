package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.LinkedHashMap;
import java.util.Map;

/** Counts storage blocks in loaded chunks around you: a quick stash detector. */
public class StorageCounter extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> range = sg.add(new IntSetting.Builder().name("chunk-range").description("Chunks around you to count.").defaultValue(6).range(1, 32).build());
    private final Setting<Boolean> hideZero = sg.add(new BoolSetting.Builder().name("hide-zero").defaultValue(true).build());

    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private final Map<String, ItemStack> icons = new LinkedHashMap<>();
    private long lastScan;

    public StorageCounter() { super("storage-counter", "Counts nearby chests, shulkers, barrels and more.", 1, 0.70, false); }

    private void scan() {
        counts.clear();
        String[] keys = {"Chests", "Shulkers", "Ender chests", "Barrels", "Hoppers", "Furnaces", "Spawners"};
        ItemStack[] ic = {new ItemStack(Items.CHEST), new ItemStack(Items.SHULKER_BOX), new ItemStack(Items.ENDER_CHEST), new ItemStack(Items.BARREL), new ItemStack(Items.HOPPER), new ItemStack(Items.FURNACE), new ItemStack(Items.SPAWNER)};
        for (int i = 0; i < keys.length; i++) { counts.put(keys[i], 0); icons.put(keys[i], ic[i]); }
        int cx = mc.player.blockPosition().getX() >> 4, cz = mc.player.blockPosition().getZ() >> 4, r = range.get();
        for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
            LevelChunk ch = mc.level.getChunkSource().getChunk(x, z, false);
            if (ch == null) continue;
            for (BlockEntity be : ch.getBlockEntities().values()) {
                String k = be instanceof ShulkerBoxBlockEntity ? "Shulkers" : be instanceof EnderChestBlockEntity ? "Ender chests"
                    : be instanceof ChestBlockEntity ? "Chests" : be instanceof BarrelBlockEntity ? "Barrels" : be instanceof HopperBlockEntity ? "Hoppers"
                    : be instanceof AbstractFurnaceBlockEntity ? "Furnaces" : be instanceof SpawnerBlockEntity ? "Spawners" : null;
                if (k != null) counts.merge(k, 1, Integer::sum);
            }
        }
    }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        long now = System.currentTimeMillis();
        if (now - lastScan > 1000) { lastScan = now; scan(); }
        int shown = 0, total = 0;
        for (var e : counts.entrySet()) { total += e.getValue(); if (e.getValue() > 0 || !hideZero.get()) shown++; }
        if (shown == 0 && !editing()) return false;
        String head = "Storage §7" + total;
        size(Math.max(tw(head) + 8, 70), 14 + Math.max(1, shown) * 17);
        panel(g, 0, 0, w, h);
        text(g, head, 4, 3, 0xFFF4F4F5);
        int y = 13;
        for (var e : counts.entrySet()) {
            if (e.getValue() == 0 && hideZero.get()) continue;
            g.item(icons.get(e.getKey()), 3, y);
            text(g, String.valueOf(e.getValue()), 22, y + 5, 0xFFF4F4F5);
            y += 17;
        }
        return true;
    }
}
