package dev.basehunter.hud.elements;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.hud.Notifications;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Sliding pop-up notifications: module toggles, totem pops, players entering range, low health, base finds. */
public class NotificationsHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final SettingGroup sgEvents = settings.createGroup("Events");
    private final Setting<Integer> seconds = sg.add(new IntSetting.Builder().name("duration").description("Seconds each notification stays.").defaultValue(3).range(1, 15).build());
    private final Setting<Integer> width = sg.add(new IntSetting.Builder().name("width").defaultValue(150).range(90, 300).build());
    public final Setting<Boolean> toggles = sgEvents.add(new BoolSetting.Builder().name("module-toggles").defaultValue(true).build());
    private final Setting<Boolean> pops = sgEvents.add(new BoolSetting.Builder().name("totem-pops").defaultValue(true).build());
    private final Setting<Boolean> visualRange = sgEvents.add(new BoolSetting.Builder().name("visual-range").description("Players entering or leaving render distance.").defaultValue(true).build());
    private final Setting<Integer> lowHealth = sgEvents.add(new IntSetting.Builder().name("low-health").description("Warn below this much health (0 = off).").defaultValue(8).range(0, 20).build());
    public final Setting<Boolean> replaceToasts = sgEvents.add(new BoolSetting.Builder().name("replace-toasts").description("Base Hunter's alerts (base finds etc.) show here instead of vanilla toasts.").defaultValue(true).build());

    private final Set<String> seen = new HashSet<>();
    private boolean warnedHealth;

    public NotificationsHud() { super("notifications", "Pop-up notifications for toggles, totem pops, players and alerts.", 1, 1, true); }

    public long durationMs() { return seconds.get() * 1000L; }

    @Override
    public void onActivate() { seen.clear(); }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (visualRange.get()) {
            Set<String> now = new HashSet<>();
            for (Player p : mc.level.players()) {
                if (p == mc.player || dev.basehunter.util.FakeEntities.is(p)) continue;
                String n = p.getName().getString();
                now.add(n);
                if (!seen.contains(n) && mc.player.tickCount > 40) Notifications.push("Visual range", n + " appeared" + (Friends.isFriend(p) ? " (friend)" : ""), Friends.isFriend(p) ? Notifications.Kind.GOOD : Notifications.Kind.WARN);
            }
            for (String n : seen) if (!now.contains(n)) Notifications.push("Visual range", n + " left", Notifications.Kind.INFO);
            seen.clear();
            seen.addAll(now);
        }
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        if (lowHealth.get() > 0 && hp <= lowHealth.get() && !warnedHealth) { Notifications.push("Health", String.format("Low health: %.1f", hp), Notifications.Kind.BAD); warnedHealth = true; }
        if (hp > lowHealth.get() + 2) warnedHealth = false;
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive e) {
        if (!pops.get() || !(e.packet instanceof ClientboundEntityEventPacket p) || p.getEventId() != 35 || mc.level == null) return;
        var ent = p.getEntity(mc.level);
        if (ent instanceof Player pl) {
            boolean me = pl == mc.player;
            Notifications.push("Totem pop", me ? "You popped a totem!" : pl.getName().getString() + " popped a totem", me ? Notifications.Kind.BAD : Notifications.Kind.GOOD);
        }
    }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        List<Notifications.Note> list = Notifications.snapshot();
        if (list.isEmpty() && editing()) {
            size(width.get(), 26);
            card(g, 0, "Notifications", "Pop-ups appear here", Notifications.Kind.INFO, 1, 1);
            return true;
        }
        if (list.isEmpty()) return false;
        int W = width.get(), ch = 26, gap = 3;
        size(W, list.size() * (ch + gap) - gap);
        boolean up = bottom();
        for (int i = 0; i < list.size(); i++) {
            var n = list.get(up ? list.size() - 1 - i : i);
            float age = n.age();
            float in = Math.min(1f, age * n.life / 180f), out = Math.min(1f, (1 - age) * n.life / 180f);
            float s = Math.min(in, out);
            s = 1 - (1 - s) * (1 - s);
            int y = i * (ch + gap);
            g.pose().pushMatrix();
            g.pose().translate((right() ? 1 : -1) * (1 - s) * (W + 10), 0);
            card(g, y, n.title, n.text, n.kind, s, 1 - age);
            g.pose().popMatrix();
        }
        return true;
    }

    private void card(GuiGraphicsExtractor g, int y, String title, String text, Notifications.Kind kind, float alpha, float progress) {
        int W = width.get(), ch = 26;
        int col = switch (kind) { case GOOD -> 0xFF5BE08A; case WARN -> 0xFFFFD166; case BAD -> 0xFFFF5C5C; default -> 0xFFF4F4F5; };
        Theme.rrect(g, 0, y, W, y + ch, 5, Theme.alpha(0xE609090B, alpha));
        Theme.rborder(g, 0, y, W, y + ch, 5, Theme.alpha(0x26FFFFFF, alpha));
        Theme.pill(g, 4, y + 5, 7, y + ch - 5, Theme.alpha(col, alpha));
        g.text(font(), trim(title, W - 16), 11, y + 4, Theme.alpha(0xFFF4F4F5, alpha), false);
        g.text(font(), trim(text, W - 16), 11, y + 14, Theme.alpha(0xFFA1A1A6, alpha), false);
        g.fill(5, y + ch - 2, 5 + Math.round((W - 10) * Math.max(0, progress)), y + ch - 1, Theme.alpha(col, alpha * 0.6f));
    }

    private String trim(String s, int max) {
        if (tw(s) <= max) return s;
        while (s.length() > 1 && tw(s + "..") > max) s = s.substring(0, s.length() - 1);
        return s + "..";
    }
}
