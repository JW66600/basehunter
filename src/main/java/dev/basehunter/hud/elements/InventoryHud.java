package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/** Your main inventory (and optionally hotbar) on screen. */
public class InventoryHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> hotbar = sg.add(new BoolSetting.Builder().name("include-hotbar").defaultValue(false).build());
    private final Setting<Boolean> slotBg = sg.add(new BoolSetting.Builder().name("slot-background").defaultValue(true).build());

    public InventoryHud() { super("inventory-hud", "Shows the items in your inventory.", 1, 0.55, false); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        int rows = hotbar.get() ? 4 : 3, cell = 18;
        size(9 * cell + 6, rows * cell + 6);
        panel(g, 0, 0, w, h);
        var inv = mc.player.getInventory();
        for (int r = 0; r < rows; r++) for (int c = 0; c < 9; c++) {
            int slot = r < 3 ? 9 + r * 9 + c : c;
            int x = 3 + c * cell, y = 3 + r * cell;
            if (slotBg.get()) Theme.rrect(g, x + 1, y + 1, x + cell - 1, y + cell - 1, 3, 0x14FFFFFF);
            ItemStack st = inv.getItem(slot);
            if (st.isEmpty()) continue;
            g.item(st, x + 1, y + 1);
            g.itemDecorations(font(), st, x + 1, y + 1);
        }
        return true;
    }
}
