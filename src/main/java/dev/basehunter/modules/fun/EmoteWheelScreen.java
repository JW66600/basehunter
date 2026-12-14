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
    private int hovered = -1;
    private boolean closing, held;

    public EmoteWheelScreen(Emotes e) { this(e, false); }
    public EmoteWheelScreen(Emotes e, boolean fromKey) { super(Component.literal("Emotes")); emotes = e; held = fromKey; }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) {
        float a = Math.min(1, (System.currentTimeMillis() - opened) / 150f);
        g.fill(0, 0, width, height, (int) (0x70 * a) << 24);
    }

    private static final Emotes.Emote[] LIST = Emotes.Emote.values();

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
        String mid = hovered >= 0 ? LIST[hovered].title : emotes.playing() != null ? "Stop" : "Emotes";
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
        String hint = "Point and let go · click · Esc to cancel";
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
        if (hovered >= 0) emotes.play(LIST[hovered]);
        else if (emotes.playing() != null) emotes.stop();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (e.button() == 0) { pick(); return true; }
        return super.mouseClicked(e, dbl);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { closing = true; onClose(); return true; }
        return super.keyPressed(e);
    }
}
