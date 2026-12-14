package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/** Elytra durability, flight time left, rockets, speed and altitude, with a warning before it breaks. */
public class ElytraHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> onlyFlying = sg.add(new BoolSetting.Builder().name("only-while-flying").description("Hide when you're not gliding.").defaultValue(false).build());
    private final Setting<Integer> warnPercent = sg.add(new IntSetting.Builder().name("warn-at").description("Flash a warning at this durability percent.").defaultValue(10).range(1, 50).build());
    private final Setting<Boolean> warnSound = sg.add(new BoolSetting.Builder().name("warn-sound").defaultValue(true).build());

    private double lastX, lastY, lastZ, speed;
    private long lastWarn;

    public ElytraHud() { super("elytra-hud", "Elytra durability, flight time left, rockets, speed and altitude.", 0.5, 0.6, true); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        var p = mc.player;
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        boolean wearing = chest.is(Items.ELYTRA);
        if (!editing() && (!wearing || (onlyFlying.get() && !p.isFallFlying()))) return false;

        double dx = p.getX() - p.xOld, dy = p.getY() - p.yOld, dz = p.getZ() - p.zOld;
        speed += (Math.sqrt(dx * dx + dy * dy + dz * dz) * 20 - speed) * 0.2;

        int left = wearing ? chest.getMaxDamage() - chest.getDamageValue() : 432;
        int max = wearing ? chest.getMaxDamage() : 432;
        float frac = left / (float) max;
        int unbreaking = 0;
        if (wearing && mc.level != null) {
            var reg = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            unbreaking = EnchantmentHelper.getItemEnchantmentLevel(reg.getOrThrow(Enchantments.UNBREAKING), chest);
        }
        // An elytra loses 1 durability per second of gliding; Unbreaking N skips that 1/(N+1) of the time... on average N+1 seconds per point.
        long seconds = (long) Math.max(0, left - 1) * (unbreaking + 1);
        int rockets = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.FIREWORK_ROCKET)) rockets += s.getCount();
        }

        String time = seconds >= 3600 ? (seconds / 3600) + "h " + (seconds % 3600 / 60) + "m" : (seconds / 60) + "m " + (seconds % 60) + "s";
        String l1 = "Elytra " + Math.round(frac * 100) + "%  §7" + time + " left";
        String l2 = "§7Rockets §f" + rockets + "  §7Speed §f" + String.format("%.0f", speed) + " b/s  §7Y §f" + p.getBlockY();
        int wd = Math.max(tw(l1), tw(l2)) + 8;
        size(wd, 30);
        boolean warn = wearing && frac * 100 <= warnPercent.get();
        boolean flash = warn && (System.currentTimeMillis() / 300) % 2 == 0;
        panel(g, 0, 0, w, h);
        if (flash) Theme.rrect(g, 0, 0, w, h, 4, 0x40FFFFFF);
        text(g, l1, 4, 3, Theme.TEXT);
        bar(g, 4, 13, w - 8, 3, frac, Theme.health(frac));
        text(g, l2, 4, 19, Theme.TEXT);
        if (warn && warnSound.get() && p.isFallFlying() && System.currentTimeMillis() - lastWarn > 4000) {
            lastWarn = System.currentTimeMillis();
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.ANVIL_LAND, 1.6f, 0.4f));
            dev.basehunter.hud.Notifications.push("Elytra", Math.round(frac * 100) + "% left, land soon", dev.basehunter.hud.Notifications.Kind.BAD);
        }
        if (rockets == 0 && p.isFallFlying() && wearing && System.currentTimeMillis() - lastWarn > 8000) {
            lastWarn = System.currentTimeMillis();
            dev.basehunter.hud.Notifications.push("Elytra", "Out of rockets", dev.basehunter.hud.Notifications.Kind.WARN);
        }
        return true;
    }
}
