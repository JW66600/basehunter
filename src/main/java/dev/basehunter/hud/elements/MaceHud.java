package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.modules.combat.Mace;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Fall distance, smash ready, predicted mace damage, elytra mace phase and last hit. */
public class MaceHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> onlyWithMace = sg.add(new BoolSetting.Builder().name("only-with-mace").description("Hide unless a mace is in your hotbar.").defaultValue(true).build());

    public MaceHud() { super("mace-hud", "Fall distance, smash ready and predicted mace damage.", 0.5, 0.68, true); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        Mace m = Mace.INSTANCE;
        ItemStack mace = ItemStack.EMPTY;
        for (int i = 0; i < 9; i++) if (mc.player.getInventory().getItem(i).is(Items.MACE)) { mace = mc.player.getInventory().getItem(i); break; }
        if (mace.isEmpty() && onlyWithMace.get() && !editing()) return false;
        if (m == null) return false;
        boolean smash = m.canSmash();
        String l1 = (smash ? "§fSMASH READY" : "§7Mace") + "  §7fall §f" + String.format("%.1f", m.fall()) + "b";
        String l2 = smash && !mace.isEmpty() ? "§7~§f" + Math.round(m.predicted(mace)) + " §7dmg before armour"
            : mc.player.isFallFlying() ? "§7gliding: swap off the elytra to smash" : "§7fall 1.5+ blocks to smash";
        String l3 = m.isActive() && m.phase() != Mace.Phase.Idle && m.target() != null
            ? "§7ely mace §f" + m.phase().name().toLowerCase() + " §7→ §f" + m.target().getName().getString()
            : m.lastHit().isEmpty() ? null : "§7last §f" + m.lastHit();
        int wd = Math.max(tw(l1), Math.max(tw(l2), l3 == null ? 0 : tw(l3))) + 8;
        size(wd, l3 == null ? 24 : 35);
        panel(g, 0, 0, w, h);
        if (smash && (System.currentTimeMillis() / 250) % 2 == 0) Theme.rrect(g, 0, 0, w, h, 4, 0x30FFFFFF);
        text(g, l1, 4, 3, Theme.TEXT);
        text(g, l2, 4, 13, Theme.TEXT);
        if (l3 != null) text(g, l3, 4, 24, Theme.TEXT);
        return true;
    }
}
