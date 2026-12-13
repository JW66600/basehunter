package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import dev.basehunter.util.InputStats;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.HashMap;
import java.util.Map;

/** WASD, jump and mouse buttons with press animations and CPS. */
public class Keystrokes extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> mouse = sg.add(new BoolSetting.Builder().name("mouse-buttons").defaultValue(true).build());
    private final Setting<Boolean> space = sg.add(new BoolSetting.Builder().name("space-bar").defaultValue(true).build());
    private final Setting<Boolean> cps = sg.add(new BoolSetting.Builder().name("show-cps").defaultValue(true).visible(mouse::get).build());

    private final Map<String, Float> anim = new HashMap<>();
    private long last = System.currentTimeMillis();
    private float dt;

    public Keystrokes() { super("keystrokes", "Shows the movement keys and mouse buttons you press.", 0, 0.45, false); }

    private void key(GuiGraphicsExtractor g, String id, String label, int x, int y, int kw, int kh, boolean down) {
        float a = anim.getOrDefault(id, 0f);
        a += ((down ? 1f : 0f) - a) * Math.min(1f, dt * 18);
        anim.put(id, a);
        Theme.rrect(g, x, y, x + kw, y + kh, 4, Theme.lerpColor(0x9009090B, 0xF0F4F4F5, a));
        Theme.rborder(g, x, y, x + kw, y + kh, 4, 0x22FFFFFF);
        int col = Theme.lerpColor(0xFFF4F4F5, 0xFF09090B, a);
        String[] lines = label.split("\n");
        int ty = y + (kh - lines.length * 9) / 2 + 1;
        for (String l : lines) { g.text(font(), l, x + (kw - tw(l)) / 2, ty, col, false); ty += 9; }
    }

    private static boolean d(KeyMapping k) { return k.isDown(); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        long now = System.currentTimeMillis();
        dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        int k = 20, gap = 2;
        var o = mc.options;
        key(g, "w", "W", k + gap, 0, k, k, d(o.keyUp));
        key(g, "a", "A", 0, k + gap, k, k, d(o.keyLeft));
        key(g, "s", "S", k + gap, k + gap, k, k, d(o.keyDown));
        key(g, "d", "D", (k + gap) * 2, k + gap, k, k, d(o.keyRight));
        int y = (k + gap) * 2, full = k * 3 + gap * 2;
        if (mouse.get()) {
            int mw = (full - gap) / 2;
            key(g, "lmb", cps.get() ? "LMB\n" + InputStats.cps(0) + " CPS" : "LMB", 0, y, mw, k + 2, d(o.keyAttack));
            key(g, "rmb", cps.get() ? "RMB\n" + InputStats.cps(1) + " CPS" : "RMB", mw + gap, y, full - mw - gap, k + 2, d(o.keyUse));
            y += k + 2 + gap;
        }
        if (space.get()) { key(g, "space", "———", 0, y, full, 10, d(o.keyJump)); y += 10; }
        size(full, y);
        return true;
    }
}
