package dev.basehunter.modules.fun;

import dev.basehunter.gui.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Radial emote picker. Point at an emote and let go of the key (or click it). */
public class EmoteWheelScreen extends Screen {
    private final Emotes emotes;
    private final long opened = System.currentTimeMillis();
    private int hovered = -1, page;
    private boolean closing, held;
    private final java.util.List<Emotes.Emote> combo = new java.util.ArrayList<>();

    public EmoteWheelScreen(Emotes e) { this(e, false); }
    public EmoteWheelScreen(Emotes e, boolean fromKey) { super(Component.literal("Emotes")); emotes = e; held = fromKey; }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) {
        float a = Math.min(1, (System.currentTimeMillis() - opened) / 150f);
        g.fill(0, 0, width, height, (int) (0x70 * a) << 24);
    }

    private static final Emotes.Emote[] ALL = Emotes.Emote.values();
    private static final int PAGES = (ALL.length + Emotes.Emote.PAGE - 1) / Emotes.Emote.PAGE;
    private Emotes.Emote[] LIST = java.util.Arrays.copyOfRange(ALL, 0, Math.min(ALL.length, Emotes.Emote.PAGE));

    private void setPage(int p) {
        page = ((p % PAGES) + PAGES) % PAGES;
        LIST = java.util.Arrays.copyOfRange(ALL, page * Emotes.Emote.PAGE, Math.min(ALL.length, (page + 1) * Emotes.Emote.PAGE));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        float a = Math.min(1, (System.currentTimeMillis() - opened) / 150f);
        float ease = 1 - (1 - a) * (1 - a);
        int cx = width / 2, cy = height / 2;
        float grow = 0.85f + 0.15f * ease;
        int rx = Math.round(Math.min(width * 0.36f, 200) * grow), ry = Math.round(Math.min(height * 0.36f, 150) * grow);
        int n = LIST.length;
        double dx = mx - cx, dy = my - cy;
        hovered = -1;
        if (dx * dx + dy * dy > 24 * 24) {
            double ang = Math.atan2(dy, dx) + Math.PI / 2;
            if (ang < 0) ang += Math.PI * 2;
            hovered = (int) Math.round(ang / (Math.PI * 2 / n)) % n;
        }
        // centre
        Theme.rrect(g, cx - 34, cy - 14, cx + 34, cy + 14, 14, 0xE6060607);
        Theme.rborder(g, cx - 34, cy - 14, cx + 34, cy + 14, 14, 0x40FFFFFF);
        String mid = hovered >= 0 ? LIST[hovered].title : !combo.isEmpty() ? "Play combo" : emotes.playing() != null ? "Stop" : "Emotes";
        g.text(font, mid, cx - font.width(mid) / 2, cy - 4, Theme.TEXT, false);
        for (int i = 0; i < n; i++) {
            double ang = i * Math.PI * 2 / n - Math.PI / 2;
            int x = cx + (int) Math.round(Math.cos(ang) * rx), y = cy + (int) Math.round(Math.sin(ang) * ry);
            String t = LIST[i].title;
            int w = font.width(t) + 14, h = 18;
            boolean hv = i == hovered, on = emotes.playing() == LIST[i];
            if (hv) Theme.glow(g, x - w / 2, y - h / 2, x + w / 2, y + h / 2, 1f);
            Theme.rrect(g, x - w / 2, y - h / 2, x + w / 2, y + h / 2, 9, hv ? 0xF0F4F4F5 : on ? 0xE6303034 : 0xE6060607);
            Theme.rborder(g, x - w / 2, y - h / 2, x + w / 2, y + h / 2, 9, hv ? 0xFFFFFFFF : 0x30FFFFFF);
            g.text(font, t, x - font.width(t) / 2, y - 4, hv ? Theme.ON_FOCUS : Theme.TEXT, false);
        }
        // page dots
        if (PAGES > 1) {
            for (int i = 0; i < PAGES; i++) {
                int dx0 = cx - PAGES * 6 + i * 12 + 3;
                Theme.rrect(g, dx0, cy + 20, dx0 + 6, cy + 26, 3, i == page ? 0xFFF4F4F5 : 0x50FFFFFF);
            }
            String pg = "Page " + (page + 1) + "/" + PAGES + " · scroll or Tab";
            g.text(font, pg, cx - font.width(pg) / 2, cy + 30, Theme.TEXT_DIM, false);
        }
        // combo being built
        if (!combo.isEmpty()) {
            StringBuilder sb = new StringBuilder("Combo: ");
            for (int i = 0; i < combo.size(); i++) sb.append(i == 0 ? "" : " → ").append(combo.get(i).title);
            String cs = sb.toString();
            int cw = font.width(cs) + 16;
            Theme.rrect(g, cx - cw / 2, height - 40, cx + cw / 2, height - 24, 8, 0xE6060607);
            Theme.rborder(g, cx - cw / 2, height - 40, cx + cw / 2, height - 24, 8, 0x40FFFFFF);
            g.text(font, cs, cx - font.width(cs) / 2, height - 36, Theme.TEXT, false);
        }
        String hint = "Point and let go · click · Shift+click to build a combo · Esc to cancel";
        if (hovered >= 0 && LIST[hovered].note != null) hint = LIST[hovered].title + ": " + LIST[hovered].note;
        else if (hovered >= 0) hint = LIST[hovered].title + ": you and other Base Hunter players see it";
        g.text(font, hint, cx - font.width(hint) / 2, height - 12, Theme.TEXT_DIM, true);
    }

    @Override
    public void tick() {
        // let go of the key = pick
        if (emotes.wheelKey.get() <= 0 || closing) return;
        if (emotes.wheelKey.isDown()) held = true;
        else if (held) pick();
    }

    private void pick() {
        closing = true;
        onClose();
        if (!combo.isEmpty()) {
            if (hovered >= 0 && combo.get(combo.size() - 1) != LIST[hovered] && !shiftDown()) combo.add(LIST[hovered]);
            emotes.playCombo(combo);
        } else if (hovered >= 0) emotes.play(LIST[hovered]);
        else if (emotes.playing() != null) emotes.stop();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (e.button() == 0 && shiftDown()) {
            if (hovered >= 0 && combo.size() < 12) { combo.add(LIST[hovered]); dev.basehunter.modules.misc.MenuSettings.click(1.3f); }
            return true;
        }
        if (e.button() == 1) { setPage(page + 1); return true; }
        if (e.button() == 0) { pick(); return true; }
        return super.mouseClicked(e, dbl);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { closing = true; onClose(); return true; }
        if (e.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) { setPage(page + 1); return true; }
        if (e.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE && !combo.isEmpty()) { combo.remove(combo.size() - 1); return true; }
        return super.keyPressed(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (v != 0) setPage(page + (v < 0 ? 1 : -1));
        return true;
    }

    private boolean shiftDown() {
        long w = minecraft.getWindow().handle();
        return org.lwjgl.glfw.GLFW.glfwGetKey(w, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT) == 1 || org.lwjgl.glfw.GLFW.glfwGetKey(w, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT) == 1;
    }

    /** Test hook. */
    public void showPage(int p) { setPage(p); }
}
