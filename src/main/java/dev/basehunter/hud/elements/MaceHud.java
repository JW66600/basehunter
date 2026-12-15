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
        String l3 = m.isActive() && !m.status().isEmpty() ? "§7ely mace§f " + m.status()
            : m.lastHit().isEmpty() ? null : "§7last §f" + m.lastHit();
        var t = m.isActive() && !m.status().isEmpty() ? m.target() : null;
        String l4 = t == null || !t.isAlive() ? null : String.format("§7target §f%s §7%.0f§c❤ §7%.0fm%s", t.getName().getString(),
            t.getHealth() + t.getAbsorptionAmount(), mc.player.distanceTo(t), m.combo() > 0 ? " §fcombo x" + m.combo() : "");
        java.util.List<String> lines = new java.util.ArrayList<>(java.util.List.of(l1, l2));
        if (l3 != null) lines.add(l3);
        if (l4 != null) lines.add(l4);
        int wd = 0;
        for (String l : lines) wd = Math.max(wd, tw(l));
        size(wd + 8, 3 + lines.size() * 11);
        panel(g, 0, 0, w, h);
        if (smash && (System.currentTimeMillis() / 250) % 2 == 0) Theme.rrect(g, 0, 0, w, h, 4, 0x30FFFFFF);
        for (int i = 0; i < lines.size(); i++) text(g, lines.get(i), 4, 3 + i * 11, Theme.TEXT);
        return true;
    }
}
