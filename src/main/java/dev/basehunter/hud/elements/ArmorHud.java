package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Armor (and optionally held items) with durability. */
public class ArmorHud extends HudElement {
    public enum Durability { Percent, Remaining, Bar, None }
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> vertical = sg.add(new BoolSetting.Builder().name("vertical").defaultValue(false).build());
    private final Setting<Durability> durability = sg.add(new EnumSetting.Builder<Durability>().name("durability").defaultValue(Durability.Percent).build());
    private final Setting<Boolean> hands = sg.add(new BoolSetting.Builder().name("held-items").defaultValue(true).build());
    private final Setting<Boolean> flip = sg.add(new BoolSetting.Builder().name("boots-first").defaultValue(false).build());

    public ArmorHud() { super("armor-hud", "Your armor and held items with durability.", 0.5, 0.82, true); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        List<ItemStack> items = new ArrayList<>();
        EquipmentSlot[] slots = flip.get() ? new EquipmentSlot[]{EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD}
            : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot s : slots) items.add(mc.player.getItemBySlot(s));
        if (hands.get()) { items.add(mc.player.getMainHandItem()); items.add(mc.player.getOffhandItem()); }
        boolean any = false;
        for (ItemStack s : items) any |= !s.isEmpty();
        if (!any && !editing()) return false;
        boolean vert = vertical.get();
        int cell = 18, extra = durability.get() == Durability.None || durability.get() == Durability.Bar ? 0 : (vert ? 30 : 10);
        int cw = vert ? cell + extra : cell + 2, ch = vert ? cell : cell + extra;
        size(vert ? cw + 4 : items.size() * cw + 4, vert ? items.size() * ch + 4 : ch + 4);
        panel(g, 0, 0, w, h);
        for (int i = 0; i < items.size(); i++) {
            ItemStack st = items.get(i);
            int x = 2 + (vert ? 0 : i * cw) + 1, y = 2 + (vert ? i * ch : 0) + 1;
            if (st.isEmpty()) { Theme.rrect(g, x + 2, y + 2, x + 14, y + 14, 3, 0x18FFFFFF); continue; }
            g.item(st, x, y);
            if (st.getCount() > 1) g.itemDecorations(font(), st, x, y);
            if (!st.isDamageableItem()) continue;
            float frac = 1f - st.getDamageValue() / (float) st.getMaxDamage();
            int col = Theme.health(frac);
            switch (durability.get()) {
                case Percent -> drawLabel(g, Math.round(frac * 100) + "%", x, y, vert, col);
                case Remaining -> drawLabel(g, String.valueOf(st.getMaxDamage() - st.getDamageValue()), x, y, vert, col);
                case Bar -> bar(g, x + 1, y + 15, 14, 2, frac, col);
                default -> {}
            }
        }
        return true;
    }

    private void drawLabel(GuiGraphicsExtractor g, String s, int x, int y, boolean vert, int col) {
        g.pose().pushMatrix();
        if (vert) { g.pose().translate(x + 18, y + 4); }
        else { g.pose().translate(x + 8 - tw(s) * 0.75f / 2, y + 17); g.pose().scale(0.75f, 0.75f); }
        g.text(font(), s, 0, 0, col, true);
        g.pose().popMatrix();
    }
}
