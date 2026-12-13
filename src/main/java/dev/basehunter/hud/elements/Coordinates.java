package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class Coordinates extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> other = sg.add(new BoolSetting.Builder().name("other-dimension").description("Show the matching nether/overworld coords.").defaultValue(true).build());
    private final Setting<Boolean> facing = sg.add(new BoolSetting.Builder().name("facing").description("Show the direction you're facing.").defaultValue(true).build());
    private final Setting<Boolean> decimals = sg.add(new BoolSetting.Builder().name("decimals").defaultValue(false).build());
    private final Setting<Boolean> hideInChat = sg.add(new BoolSetting.Builder().name("hide-in-chat").description("Hide while chat is open (it covers the bottom left).").defaultValue(true).build());

    public Coordinates() { super("coordinates", "Your position, nether/overworld conversion and facing.", 0, 1, true); }

    private String fmt(double v) { return decimals.get() ? String.format("%.1f", v) : String.valueOf((int) Math.floor(v)); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        if (hideInChat.get() && !editing() && mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen) return false;
        double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
        String line = "§7XYZ §f" + fmt(x) + " " + fmt(y) + " " + fmt(z);
        if (other.get()) {
            if (Dims.isNether(mc.level)) line += " §8[§7" + fmt(x * 8) + " " + fmt(z * 8) + "§8]";
            else if (Dims.isOverworld(mc.level)) line += " §8[§f" + fmt(x / 8) + " " + fmt(z / 8) + "§8]";
        }
        String line2 = null;
        if (facing.get()) {
            String[] dirs = {"South +Z", "South West", "West -X", "North West", "North -Z", "North East", "East +X", "South East"};
            int idx = Math.floorMod(Math.round(net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()) / 45f), 8);
            line2 = "§7Facing §f" + dirs[idx] + " §8(" + String.format("%.1f", net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot())) + ")";
        }
        int width = Math.max(tw(line), line2 == null ? 0 : tw(line2)) + 8;
        int height = (line2 == null ? 1 : 2) * lh() + 5;
        size(width, height);
        panel(g, 0, 0, w, h);
        int yy = 3;
        if (line2 != null && bottom()) { text(g, line2, 4, yy, -1); yy += lh(); text(g, line, 4, yy, -1); }
        else { text(g, line, 4, yy, -1); if (line2 != null) text(g, line2, 4, yy + lh(), -1); }
        return true;
    }
}
