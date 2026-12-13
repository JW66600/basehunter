package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.Optional;

/** Hover a shulker box (or any container item) to see its 27 slots as a grid. */
public class ShulkerPreview extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> tint = sg.add(new BoolSetting.Builder().name("box-color").description("Tint the preview with the shulker's dye colour.").defaultValue(true).build());
    private final Setting<Boolean> empty = sg.add(new BoolSetting.Builder().name("show-empty").description("Show the grid even when the box is empty.").defaultValue(false).build());

    public record Data(NonNullList<ItemStack> items, int color) implements TooltipComponent {}

    public ShulkerPreview() {
        super(Category.Render, "shulker-preview", "Hover a shulker box to see what's inside as a grid.");
        showInArrayList = false;
        enabledByDefault = true;
    }

    /** Called from the item mixin. */
    public static Optional<TooltipComponent> tooltip(ItemStack stack) {
        ShulkerPreview m = Modules.get().get(ShulkerPreview.class);
        if (m == null || !m.isActive()) return null;
        ItemContainerContents c = stack.get(DataComponents.CONTAINER);
        if (c == null) return null;
        if (!(stack.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof ShulkerBoxBlock sb)) return null;
        NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);
        c.copyInto(items);
        boolean any = false;
        for (ItemStack s : items) any |= !s.isEmpty();
        if (!any && !m.empty.get()) return null;
        int color = 0xFF2A2A2E;
        if (m.tint.get() && sb.getColor() != null) color = 0xFF000000 | sb.getColor().getTextureDiffuseColor();
        return Optional.of(new Data(items, color));
    }

    public static final class Client implements ClientTooltipComponent {
        private final Data data;
        public Client(Data d) { data = d; }
        @Override public int getHeight(Font font) { return 3 * 18 + 6; }
        @Override public int getWidth(Font font) { return 9 * 18 + 4; }
        @Override public boolean showTooltipWithItemInHand() { return true; }

        @Override
        public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            int base = data.color();
            int bg = (0xD0 << 24) | ((base >> 16 & 255) / 3) << 16 | ((base >> 8 & 255) / 3) << 8 | (base & 255) / 3;
            dev.basehunter.gui.Theme.rrect(g, x, y + 1, x + 9 * 18 + 4, y + 3 * 18 + 5, 4, bg);
            dev.basehunter.gui.Theme.rborder(g, x, y + 1, x + 9 * 18 + 4, y + 3 * 18 + 5, 4, (0x90 << 24) | (base & 0xFFFFFF));
            for (int i = 0; i < 27; i++) {
                int sx = x + 2 + (i % 9) * 18, sy = y + 3 + (i / 9) * 18;
                g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x30000000);
                ItemStack s = data.items().get(i);
                if (s.isEmpty()) continue;
                g.item(s, sx + 1, sy + 1);
                g.itemDecorations(font, s, sx + 1, sy + 1);
            }
        }
    }
}
