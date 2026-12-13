package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.*;

/** Active modules with slide in/out animations. Right-aligns when placed on the right half. */
public class ModuleListHud extends HudElement {
    public enum Sort { Width, Alphabetical, Category }
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Sort> sort = sg.add(new EnumSetting.Builder<Sort>().name("sort").defaultValue(Sort.Width).build());
    private final Setting<Boolean> info = sg.add(new BoolSetting.Builder().name("info").description("Show extra info like targets and modes.").defaultValue(true).build());
    private final Setting<Boolean> sideBar = sg.add(new BoolSetting.Builder().name("side-bar").defaultValue(true).build());
    private final Setting<Boolean> fade = sg.add(new BoolSetting.Builder().name("fade").description("Lines fade from white to grey down the list.").defaultValue(true).build());
    private final Setting<Boolean> rowBg = sg.add(new BoolSetting.Builder().name("row-background").defaultValue(true).build());

    private final Map<Module, Float> slide = new HashMap<>();
    private long last = System.currentTimeMillis();

    public ModuleListHud() { super("module-list", "Active modules, sorted and animated.", 1, 0, true); }

    private String label(Module m) {
        String i = info.get() ? m.getInfoString() : null;
        return i == null ? m.title : m.title + " §7" + i;
    }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        List<Module> shown = new ArrayList<>();
        for (Module m : Modules.get().getAll()) {
            boolean on = m.isActive() && m.showInArrayList;
            float s = slide.getOrDefault(m, 0f);
            s += ((on ? 1f : 0f) - s) * Math.min(1f, dt * 12);
            if (!on && s < 0.02f) { slide.remove(m); continue; }
            slide.put(m, s);
            shown.add(m);
        }
        if (shown.isEmpty() && editing()) {
            size(80, lh());
            text(g, "Module list", 0, 0, 0xFF8A8A90);
            return true;
        }
        switch (sort.get()) {
            case Width -> shown.sort(Comparator.comparingInt((Module m) -> -tw(label(m))));
            case Alphabetical -> shown.sort(Comparator.comparing(m -> m.title));
            case Category -> shown.sort(Comparator.comparing((Module m) -> m.category.ordinal()).thenComparing(m -> m.title));
        }
        int maxW = 0;
        for (Module m : shown) maxW = Math.max(maxW, tw(label(m)));
        int lh = lh() + 1;
        int width = maxW + 8, y = 0;
        boolean rt = right();
        int accent = accent();
        for (int i = 0; i < shown.size(); i++) {
            Module m = shown.get(i);
            float s = slide.get(m);
            String l = label(m);
            int lw = tw(l) + 8;
            int off = Math.round((1 - s) * (lw + 4));
            int x1 = rt ? width - lw + off : -off, x2 = x1 + lw;
            int rowH = Math.round(lh * Math.min(1f, s * 1.4f));
            if (rowBg.get()) g.fill(x1, y, x2, y + rowH, (int) (0x90 * s) << 24 | 0x09090B);
            if (sideBar.get()) g.fill(rt ? x2 - 1 : x1, y, rt ? x2 : x1 + 1, y + rowH, dev.basehunter.gui.Theme.alpha(accent, s));
            float t = shown.size() <= 1 ? 0 : i / (float) (shown.size() - 1);
            int col = fade.get() ? dev.basehunter.gui.Theme.lerpColor(accent, 0xFF8A8A90, t * 0.7f) : accent;
            if (s > 0.3f) text(g, l, x1 + 4, y + (rowH - lh) + 1 + 1, dev.basehunter.gui.Theme.alpha(col, s));
            y += rowH;
        }
        size(width, Math.max(lh, y));
        return true;
    }
}
