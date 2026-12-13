package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** How many totems, crystals, gapples, pearls, XP bottles and obsidian you carry. */
public class ItemCounter extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> totems = b("totems", true), crystals = b("crystals", true), gapples = b("golden-apples", true),
        pearls = b("ender-pearls", true), xp = b("xp-bottles", true), obsidian = b("obsidian", false), arrows = b("arrows", false), hideZero = b("hide-zero", true);
    private final Setting<Boolean> vertical = sg.add(new BoolSetting.Builder().name("vertical").defaultValue(true).build());

    private Setting<Boolean> b(String n, boolean d) { return sg.add(new BoolSetting.Builder().name(n).defaultValue(d).build()); }

    public ItemCounter() { super("item-counter", "Counts your totems, crystals, gapples, pearls and more.", 1, 0.40, false); }

    private int count(Item... items) {
        int n = 0;
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            for (Item it : items) if (s.is(it)) n += s.getCount();
        }
        return n;
    }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        List<ItemStack> show = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        add(show, counts, totems, Items.TOTEM_OF_UNDYING);
        add(show, counts, crystals, Items.END_CRYSTAL);
        add(show, counts, gapples, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_APPLE);
        add(show, counts, pearls, Items.ENDER_PEARL);
        add(show, counts, xp, Items.EXPERIENCE_BOTTLE);
        add(show, counts, obsidian, Items.OBSIDIAN);
        add(show, counts, arrows, Items.ARROW, Items.SPECTRAL_ARROW, Items.TIPPED_ARROW);
        if (show.isEmpty() && !editing()) return false;
        if (show.isEmpty()) { show.add(new ItemStack(Items.TOTEM_OF_UNDYING)); counts.add(3); }
        boolean v = vertical.get();
        int cell = v ? 18 : 34;
        size(v ? 44 : show.size() * cell + 4, v ? show.size() * cell + 4 : 22);
        panel(g, 0, 0, w, h);
        for (int i = 0; i < show.size(); i++) {
            int x = v ? 3 : 3 + i * cell, y = v ? 2 + i * cell + 1 : 3;
            g.item(show.get(i), x, y);
            text(g, String.valueOf(counts.get(i)), x + 19, y + 5, counts.get(i) == 0 ? 0xFFFF6B6B : 0xFFF4F4F5);
        }
        return true;
    }

    private void add(List<ItemStack> show, List<Integer> counts, Setting<Boolean> on, Item... items) {
        if (!on.get()) return;
        int c = count(items);
        if (c == 0 && hideZero.get()) return;
        show.add(new ItemStack(items[0]));
        counts.add(c);
    }
}
