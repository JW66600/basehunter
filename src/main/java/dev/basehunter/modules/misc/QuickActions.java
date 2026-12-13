package dev.basehunter.modules.misc;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.InvUtils;
import dev.basehunter.util.Waypoints;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Extra keybinds for common actions: throw a pearl, throw XP, swap a totem or gapple to your offhand,
 * drop your held stack, drop a waypoint, copy coords, switch perspective. Bind each in this module's settings.
 */
public class QuickActions extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> pearl = key("throw-pearl", "Throws an ender pearl from your hotbar and switches back.");
    private final Setting<Integer> xp = key("throw-xp", "Throws XP bottles while held (looking down is up to you).");
    private final Setting<Integer> totem = key("offhand-totem", "Moves a totem into your offhand.");
    private final Setting<Integer> gapple = key("offhand-gapple", "Moves a golden apple into your offhand.");
    private final Setting<Integer> drop = key("drop-stack", "Drops the whole stack you're holding.");
    private final Setting<Integer> waypoint = key("add-waypoint", "Saves a waypoint where you stand.");
    private final Setting<Integer> coords = key("copy-coords", "Copies your coordinates to the clipboard.");
    private final Setting<Integer> perspective = key("cycle-perspective", "First person / third person back / front.");
    private final Setting<Integer> xpDelay = sg.add(new IntSetting.Builder().name("xp-delay").description("Ticks between XP throws.").defaultValue(2).range(0, 10).build());

    private int xpTimer;

    private Setting<Integer> key(String n, String d) { return sg.add(new KeybindSetting.Builder().name(n).description(d).build()); }

    public QuickActions() {
        super(Category.Misc, "quick-actions", "Extra keybinds: pearl, XP, offhand swaps, drop stack, waypoint, copy coords.");
        showInArrayList = false;
    }

    private static boolean pressed(Setting<Integer> s) { return ((KeybindSetting) s).pressed(); }
    private static boolean down(Setting<Integer> s) { return ((KeybindSetting) s).isDown(); }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (mc.gui.screen() != null) { pressed(pearl); pressed(totem); pressed(gapple); pressed(drop); pressed(waypoint); pressed(coords); pressed(perspective); return; }
        if (pressed(pearl)) use(Items.ENDER_PEARL);
        if (down(xp)) { if (xpTimer-- <= 0) { use(Items.EXPERIENCE_BOTTLE); xpTimer = xpDelay.get(); } } else xpTimer = 0;
        if (pressed(totem)) offhand(Items.TOTEM_OF_UNDYING);
        if (pressed(gapple)) { if (!offhand(Items.ENCHANTED_GOLDEN_APPLE)) offhand(Items.GOLDEN_APPLE); }
        if (pressed(drop) && !mc.player.getMainHandItem().isEmpty()) { mc.player.drop(true); mc.player.swing(InteractionHand.MAIN_HAND); }
        if (pressed(waypoint)) {
            var p = mc.player.blockPosition();
            String name = "Quick " + (Waypoints.ALL.size() + 1);
            Waypoints.add(name, Dims.name(mc.level), p.getX(), p.getY(), p.getZ());
            Notifications.push("Waypoint", name + " at " + p.getX() + ", " + p.getY() + ", " + p.getZ(), Notifications.Kind.GOOD);
            info("Saved (highlight)%s(default) at %d, %d, %d", name, p.getX(), p.getY(), p.getZ());
        }
        if (pressed(coords)) {
            var p = mc.player.blockPosition();
            String c = p.getX() + " " + p.getY() + " " + p.getZ();
            mc.keyboardHandler.setClipboard(c);
            Notifications.push("Coords", "Copied " + c, Notifications.Kind.INFO);
        }
        if (pressed(perspective)) mc.options.setCameraType(mc.options.getCameraType().cycle());
    }

    private void use(Item item) {
        var r = InvUtils.findInHotbar(item);
        if (!r.found()) { Notifications.push(title, "No " + new net.minecraft.world.item.ItemStack(item).getHoverName().getString() + " in hotbar", Notifications.Kind.WARN); return; }
        if (r.isOffhand()) { mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND); return; }
        InvUtils.swap(r.slot(), true);
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        InvUtils.swapBack();
    }

    private boolean offhand(Item item) {
        if (mc.player.getOffhandItem().is(item)) return true;
        var r = InvUtils.find(s -> s.is(item), 0, 35);
        if (!r.found()) return false;
        return InvUtils.swapToOffhand(r.slot());
    }
}
