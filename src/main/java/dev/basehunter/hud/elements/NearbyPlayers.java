package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Players in render distance with head, health and distance. Friends in green. */
public class NearbyPlayers extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> max = sg.add(new IntSetting.Builder().name("max-players").defaultValue(8).range(1, 30).build());
    private final Setting<Boolean> health = sg.add(new BoolSetting.Builder().name("health").defaultValue(true).build());

    public NearbyPlayers() { super("nearby-players", "Players near you with health and distance.", 0, 0.18, false); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        List<Player> list = new ArrayList<>();
        for (Player p : mc.level.players()) if (p != mc.player && !dev.basehunter.util.FakeEntities.is(p)) list.add(p);
        list.sort(Comparator.comparingDouble(p -> p.distanceTo(mc.player)));
        if (list.size() > max.get()) list = list.subList(0, max.get());
        if (list.isEmpty() && !editing()) return false;
        int lh = 12, maxW = tw("Players");
        List<String> lines = new ArrayList<>();
        for (Player p : list) {
            String s = (Friends.isFriend(p) ? "§f" : "§f") + p.getName().getString() + (health.get() ? " §7" + String.format("%.0f", p.getHealth() + p.getAbsorptionAmount()) + "hp" : "") + " §8" + (int) p.distanceTo(mc.player) + "m";
            lines.add(s);
            maxW = Math.max(maxW, tw(s));
        }
        size(maxW + 22, 14 + Math.max(1, lines.size()) * lh);
        panel(g, 0, 0, w, h);
        text(g, "Players §7" + list.size(), 4, 3, 0xFFF4F4F5);
        if (lines.isEmpty()) text(g, "§8nobody nearby", 4, 14, -1);
        for (int i = 0; i < lines.size(); i++) {
            int y = 13 + i * lh;
            if (list.get(i) instanceof AbstractClientPlayer ap) PlayerFaceExtractor.extractRenderState(g, ap.getSkin(), 4, y + 1, 9);
            else Theme.rrect(g, 4, y + 1, 13, y + 10, 2, 0x40FFFFFF);
            text(g, lines.get(i), 17, y + 2, -1);
        }
        return true;
    }
}
