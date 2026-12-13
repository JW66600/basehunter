package dev.basehunter.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Console-style monochrome theme: deep blacks, soft greys, white focus states, real rounded corners.
 * Every shape is built from fills so it works with the vanilla GUI renderer.
 */
public final class Theme {
    private Theme() {}

    public static final int BACKDROP = 0x46000000;
    public static final int WINDOW = 0xE6060607;
    public static final int PANEL = 0xB009090B;
    public static final int PANEL_BORDER = 0x24FFFFFF;
    public static final int SHEEN = 0x30FFFFFF;
    public static final int HEADER_TOP = 0xD0303034, HEADER_BOTTOM = 0xD0141416;
    public static final int ROW_HOVER = 0x14FFFFFF;
    public static final int ROW_ON_TOP = 0x3CFFFFFF, ROW_ON_BOTTOM = 0x18FFFFFF;
    public static final int SETTING_BG = 0x40000000;
    public static final int GROUP_BG = 0x30FFFFFF;
    public static final int TRACK = 0x2AFFFFFF;
    public static final int FILL_TOP = 0xF2FFFFFF, FILL_BOTTOM = 0xC8BDBDBD;
    public static final int TEXT = 0xFFF4F4F5, TEXT_DIM = 0xFFA1A1A6, TEXT_FAINT = 0xFF636368;
    public static final int ACCENT = 0xFFFFFFFF;
    public static final int FOCUS = 0xFFF4F4F5, ON_FOCUS = 0xFF09090B;

    /** Default corner radius for a box of this size. */
    private static int radiusFor(int w, int h) {
        return Math.max(0, Math.min(4, Math.min(w, h) / 2));
    }

    private static int inset(int r, int i) {
        double dy = r - i - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
    }

    /** Filled rectangle with rounded corners of radius r. */
    public static void rrect(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int color) {
        int w = x2 - x1, h = y2 - y1;
        if (w <= 0 || h <= 0) return;
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) { g.fill(x1, y1, x2, y2, color); return; }
        for (int i = 0; i < r; i++) {
            int in = inset(r, i);
            g.fill(x1 + in, y1 + i, x2 - in, y1 + i + 1, color);
            g.fill(x1 + in, y2 - i - 1, x2 - in, y2 - i, color);
        }
        g.fill(x1, y1 + r, x2, y2 - r, color);
    }

    /** Rounded outline (1px) of radius r. */
    public static void rborder(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int r, int color) {
        int w = x2 - x1, h = y2 - y1;
        if (w <= 1 || h <= 1) return;
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) { g.outline(x1, y1, w, h, color); return; }
        g.fill(x1 + r, y1, x2 - r, y1 + 1, color);
        g.fill(x1 + r, y2 - 1, x2 - r, y2, color);
        g.fill(x1, y1 + r, x1 + 1, y2 - r, color);
        g.fill(x2 - 1, y1 + r, x2, y2 - r, color);
        int prev = r;
        for (int i = 0; i < r; i++) {
            int in = inset(r, i);
            int end = Math.max(in + 1, prev);
            g.fill(x1 + in, y1 + i, x1 + end, y1 + i + 1, color);
            g.fill(x2 - end, y1 + i, x2 - in, y1 + i + 1, color);
            g.fill(x1 + in, y2 - i - 1, x1 + end, y2 - i, color);
            g.fill(x2 - end, y2 - i - 1, x2 - in, y2 - i, color);
            prev = in;
        }
    }

    /** Rectangle with automatically sized rounded corners. */
    public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        rrect(g, x1, y1, x2, y2, radiusFor(x2 - x1, y2 - y1), color);
    }

    /** Fully round ends (a pill). */
    public static void pill(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        rrect(g, x1, y1, x2, y2, (y2 - y1) / 2, color);
    }

    /** Vertical gradient with rounded corners (corners take the nearest end colour). */
    public static void roundGradient(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int top, int bottom) {
        int r = radiusFor(x2 - x1, y2 - y1);
        for (int i = 0; i < r; i++) {
            int in = inset(r, i);
            g.fill(x1 + in, y1 + i, x2 - in, y1 + i + 1, top);
            g.fill(x1 + in, y2 - i - 1, x2 - in, y2 - i, bottom);
        }
        g.fillGradient(x1, y1 + r, x2, y2 - r, top, bottom);
    }

    /** Thin rounded border. */
    public static void border(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        rborder(g, x1, y1, x2, y2, radiusFor(x2 - x1, y2 - y1), color);
    }

    /** A frosted card: translucent body, faint border and a white sheen along the top edge. */
    public static void glass(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        round(g, x1, y1, x2, y2, PANEL);
        border(g, x1, y1, x2, y2, PANEL_BORDER);
        int r = radiusFor(x2 - x1, y2 - y1);
        g.fill(x1 + r, y1 + 1, x2 - r, y1 + 2, SHEEN);
    }

    /** Soft white glow around a focused element (console style focus ring). */
    public static void glow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, float strength) {
        if (strength <= 0.01f) return;
        for (int i = 1; i <= 3; i++) {
            int a = (int) (0x26 * strength * (1 - i / 4.0));
            rborder(g, x1 - i, y1 - i, x2 + i, y2 + i, radiusFor(x2 - x1, y2 - y1) + i, a << 24 | 0xFFFFFF);
        }
    }

    /** Soft drop shadow around a window. */
    public static void shadow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        for (int i = 1; i <= 8; i++) {
            int a = (int) (0x2A * (1 - i / 9.0));
            rrect(g, x1 - i, y1 - i + 3, x2 + i, y2 + i + 3, 6 + i, a << 24);
        }
    }

    public static int lerpColor(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return (int) (aa + (ba - aa) * t) << 24 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    public static int alpha(int color, float a) {
        return ((int) ((color >>> 24) * Math.max(0, Math.min(1, a))) << 24) | (color & 0xFFFFFF);
    }

    /** Green → yellow → red for a 0..1 fraction (1 = full/healthy). */
    public static int health(float frac) {
        frac = Math.max(0, Math.min(1, frac));
        int r = (int) (frac < 0.5f ? 255 : 255 * (1 - frac) * 2);
        int gr = (int) (frac > 0.5f ? 255 : 255 * frac * 2);
        return 0xFF000000 | r << 16 | gr << 8 | 60;
    }
}
