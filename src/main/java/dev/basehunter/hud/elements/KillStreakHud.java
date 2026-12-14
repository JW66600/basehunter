package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.hud.Notifications;
import dev.basehunter.settings.*;
import dev.basehunter.util.KillTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Current kill streak, best streak and K/D, with a big "Triple Kill" style callout. */
public class KillStreakHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> callouts = sg.add(new BoolSetting.Builder().name("callouts").description("Big \"Double Kill\", \"Rampage\"... text in the middle of the screen.").defaultValue(true).build());
    private final Setting<Boolean> sound = sg.add(new BoolSetting.Builder().name("callout-sound").defaultValue(true).build());
    private final Setting<Boolean> kd = sg.add(new BoolSetting.Builder().name("show-kd").defaultValue(true).build());

    private String callout;
    private long calloutAt;

    public KillStreakHud() {
        super("kill-streak", "Your kill streak, best streak and K/D, with Double Kill / Rampage callouts.", 0.0, 0.62, false);
        KillTracker.onKill(v -> {
            if (!isActive()) return;
            String name = KillTracker.streakName(KillTracker.streak);
            Notifications.push("Kill", v.getName().getString() + (KillTracker.streak > 1 ? " · streak " + KillTracker.streak : ""), Notifications.Kind.GOOD);
            if (name != null && callouts.get()) {
                callout = name;
                calloutAt = System.currentTimeMillis();
                if (sound.get()) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.2f, 0.6f));
            }
        });
    }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        KillTracker.tick();
        String l1 = "Streak " + KillTracker.streak + "  §7best " + KillTracker.best;
        String l2 = kd.get() ? "§7K/D §f" + KillTracker.kills + "§7/§f" + KillTracker.deaths
            + (KillTracker.deaths > 0 ? " §7(" + String.format("%.2f", KillTracker.kills / (double) KillTracker.deaths) + ")" : "") : null;
        int wd = Math.max(tw(l1), l2 == null ? 0 : tw(l2)) + 8;
        size(wd, l2 == null ? 13 : 24);
        panel(g, 0, 0, w, h);
        text(g, l1, 4, 3, Theme.TEXT);
        if (l2 != null) text(g, l2, 4, 13, Theme.TEXT);
        drawCallout(g);
        return true;
    }

    private void drawCallout(GuiGraphicsExtractor g) {
        if (callout == null) return;
        float age = (System.currentTimeMillis() - calloutAt) / 1600f;
        if (age > 1) { callout = null; return; }
        float pop = age < 0.12f ? age / 0.12f : 1;
        float alpha = age > 0.75f ? (1 - age) / 0.25f : 1;
        float scale = 2.2f + (1 - pop) * 1.5f;
        int a = Math.max(4, Math.round(alpha * 255));
        // drawn in screen space, outside this element's box
        g.pose().pushMatrix();
        g.pose().identity();
        g.pose().translate(g.guiWidth() / 2f, g.guiHeight() * 0.3f);
        g.pose().scale(scale, scale);
        int tw = tw(callout);
        g.text(font(), callout, -tw / 2, 0, (a << 24) | 0xFFFFFF, true);
        g.pose().popMatrix();
    }
}
