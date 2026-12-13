package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Active effects with level and time left; flashes when about to run out. */
public class PotionHud extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> colors = sg.add(new BoolSetting.Builder().name("effect-colors").defaultValue(false).build());
    private final Setting<Boolean> hideVanilla = sg.add(new BoolSetting.Builder().name("hide-ambient").description("Hide beacon / conduit effects.").defaultValue(false).build());

    public PotionHud() { super("potion-effects", "Your active effects with time left.", 1, 0.25, true); }

    private static String roman(int n) { return switch (n) { case 1 -> ""; case 2 -> " II"; case 3 -> " III"; case 4 -> " IV"; case 5 -> " V"; default -> " " + n; }; }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        List<MobEffectInstance> list = new ArrayList<>(mc.player.getActiveEffects());
        if (hideVanilla.get()) list.removeIf(MobEffectInstance::isAmbient);
        if (list.isEmpty() && !editing()) return false;
        list.sort(Comparator.comparingInt(MobEffectInstance::getDuration));
        List<String> names = new ArrayList<>(), times = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        for (MobEffectInstance e : list) {
            names.add(e.getEffect().value().getDisplayName().getString() + roman(e.getAmplifier() + 1));
            int t = e.getDuration() / 20;
            times.add(e.isInfiniteDuration() ? "∞" : String.format("%d:%02d", t / 60, t % 60));
            int c = colors.get() ? 0xFF000000 | e.getEffect().value().getColor() : 0xFFF4F4F5;
            if (!e.isInfiniteDuration() && e.getDuration() < 200 && (System.currentTimeMillis() / 300) % 2 == 0) c = 0xFF8A8A90;
            cols.add(c);
        }
        if (list.isEmpty()) { names.add("Speed II"); times.add("1:30"); cols.add(0xFFB4B4B4); }
        int maxN = 0, maxT = 0;
        for (String n : names) maxN = Math.max(maxN, tw(n));
        for (String t : times) maxT = Math.max(maxT, tw(t));
        int lh = lh() + 1;
        size(maxN + maxT + 22, names.size() * lh + 5);
        panel(g, 0, 0, w, h);
        for (int i = 0; i < names.size(); i++) {
            int y = 3 + i * lh;
            g.fill(4, y + 2, 7, y + 7, cols.get(i) | 0xFF000000);
            text(g, names.get(i), 10, y, cols.get(i));
            textRight(g, times.get(i), w - 4, y, 0xFFA1A1A6);
        }
        return true;
    }
}
