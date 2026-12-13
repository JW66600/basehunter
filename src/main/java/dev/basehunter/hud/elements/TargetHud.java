package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.combat.KillAura;
import dev.basehunter.settings.*;
import dev.basehunter.util.InputStats;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Who you're fighting: head, name, health bar, armor, distance and whether you're winning. */
public class TargetHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> players = sg.add(new BoolSetting.Builder().name("players-only").defaultValue(false).build());
    private final Setting<Boolean> crosshair = sg.add(new BoolSetting.Builder().name("crosshair-target").description("Also show whatever you're looking at.").defaultValue(true).build());
    private final Setting<Integer> keep = sg.add(new IntSetting.Builder().name("keep-seconds").description("How long a target you hit stays shown.").defaultValue(5).range(1, 30).build());
    private final Setting<Boolean> armor = sg.add(new BoolSetting.Builder().name("armor").defaultValue(true).build());
    private final Setting<Boolean> compare = sg.add(new BoolSetting.Builder().name("win-indicator").description("Shows if you have more health than them.").defaultValue(true).build());

    private float shownHealth = -1;
    private Entity lastTarget;
    private long lastSeen;

    public TargetHud() { super("target-hud", "Shows your current target's head, health, armor and distance.", 0.75, 0.5, true); }

    private LivingEntity find() {
        KillAura ka = Modules.get().get(KillAura.class);
        if (ka != null && ka.isActive() && ka.getTarget() instanceof LivingEntity le) return le;
        long now = System.currentTimeMillis();
        if (InputStats.lastAttacked instanceof LivingEntity le && le.isAlive() && now - InputStats.lastAttackedTime < keep.get() * 1000L && le.distanceTo(mc.player) < 24) return le;
        if (crosshair.get() && mc.crosshairPickEntity instanceof LivingEntity le) return le;
        if (lastTarget instanceof LivingEntity le && le.isAlive() && now - lastSeen < 600) return le;
        return null;
    }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        LivingEntity t = find();
        if (t != null && players.get() && !(t instanceof Player)) t = null;
        if (t == null && editing()) t = mc.player;
        if (t == null) { shownHealth = -1; return false; }
        if (t != lastTarget) shownHealth = t.getHealth();
        lastTarget = t;
        lastSeen = System.currentTimeMillis();

        String name = t.getName().getString();
        float hp = t.getHealth(), max = Math.max(1, t.getMaxHealth()), abs = t.getAbsorptionAmount();
        shownHealth += (hp - shownHealth) * 0.15f;
        int width = Math.max(120, 36 + tw(name) + (compare.get() ? tw("Winning") + 8 : 0) + 8);
        size(width, armor.get() ? 46 : 36);
        panel(g, 0, 0, w, h);
        // head / icon
        if (t instanceof AbstractClientPlayer p) PlayerFaceExtractor.extractRenderState(g, p.getSkin(), 4, 4, 28);
        else {
            Theme.rrect(g, 4, 4, 32, 32, 4, 0x40FFFFFF);
            centered(g, name.substring(0, 1).toUpperCase(), 18, 14, 0xFFF4F4F5);
        }
        int hurt = t.hurtTime;
        if (hurt > 0) Theme.rrect(g, 4, 4, 32, 32, 4, (hurt * 12) << 24 | 0xFF2020);
        text(g, name, 36, 5, 0xFFF4F4F5);
        String dist = String.format("%.1fm", mc.player.distanceTo(t));
        String hpText = String.format("%.1f", hp + abs) + " ❤";
        text(g, hpText, 36, 15, Theme.health(hp / max));
        textRight(g, dist, w - 4, 15, 0xFF8A8A90);
        if (compare.get() && t != mc.player) {
            float mine = mc.player.getHealth() + mc.player.getAbsorptionAmount();
            String s = mine > hp + abs + 0.5f ? "§aWinning" : mine < hp + abs - 0.5f ? "§cLosing" : "§eEven";
            textRight(g, s, w - 4, 5, -1);
        }
        bar(g, 36, 26, w - 40, 4, shownHealth / max, Theme.health(hp / max));
        if (abs > 0) bar(g, 36, 26, Math.round((w - 40) * Math.min(1, abs / max)), 2, 1, 0xFFFFD166);
        if (armor.get()) {
            int x = 36;
            for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                ItemStack st = t.getItemBySlot(s);
                if (!st.isEmpty()) {
                    g.pose().pushMatrix();
                    g.pose().translate(x, 32);
                    g.pose().scale(0.75f, 0.75f);
                    g.item(st, 0, 0);
                    g.itemDecorations(font(), st, 0, 0);
                    g.pose().popMatrix();
                }
                x += 13;
            }
        }
        return true;
    }
}
