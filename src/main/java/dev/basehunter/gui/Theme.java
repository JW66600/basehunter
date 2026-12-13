package dev.basehunter.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Glassy monochrome theme: translucent blacks, soft greys, white highlights. */
public final class Theme {
    private Theme() {}

    public static final int BACKDROP = 0x46000000;
    public static final int PANEL = 0x9A0C0C0E;
    public static final int PANEL_BORDER = 0x2EFFFFFF;
    public static final int SHEEN = 0x38FFFFFF;
    public static final int HEADER_TOP = 0xD0303034, HEADER_BOTTOM = 0xD0141416;
    public static final int ROW_HOVER = 0x16FFFFFF;
    public static final int ROW_ON_TOP = 0x3CFFFFFF, ROW_ON_BOTTOM = 0x18FFFFFF;
    public static final int SETTING_BG = 0x40000000;
    public static final int GROUP_BG = 0x30FFFFFF;
    public static final int TRACK = 0x30FFFFFF;
    public static final int FILL_TOP = 0xF2FFFFFF, FILL_BOTTOM = 0xC8BDBDBD;
    public static final int TEXT = 0xFFF2F2F2, TEXT_DIM = 0xFF9C9C9C, TEXT_FAINT = 0xFF6A6A6A;
    public static final int ACCENT = 0xFFFFFFFF;

    /** Rectangle with 1px rounded-off corners. */
    public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        if (x2 - x1 < 3 || y2 - y1 < 3) { g.fill(x1, y1, x2, y2, color); return; }
        g.fill(x1 + 1, y1, x2 - 1, y1 + 1, color);
        g.fill(x1, y1 + 1, x2, y2 - 1, color);
        g.fill(x1 + 1, y2 - 1, x2 - 1, y2, color);
    }

    /** Vertical gradient with rounded corners. */
    public static void roundGradient(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int top, int bottom) {
        g.fill(x1 + 1, y1, x2 - 1, y1 + 1, top);
        g.fillGradient(x1, y1 + 1, x2, y2 - 1, top, bottom);
        g.fill(x1 + 1, y2 - 1, x2 - 1, y2, bottom);
    }

    /** Thin rounded border. */
    public static void border(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
        g.fill(x1 + 1, y1, x2 - 1, y1 + 1, color);
        g.fill(x1 + 1, y2 - 1, x2 - 1, y2, color);
        g.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        g.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    /** A frosted glass card: translucent body, faint border and a white sheen along the top edge. */
    public static void glass(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        round(g, x1, y1, x2, y2, PANEL);
        border(g, x1, y1, x2, y2, PANEL_BORDER);
        g.fill(x1 + 2, y1 + 1, x2 - 2, y1 + 2, SHEEN);
    }

    /** Soft drop shadow around a window. */
    public static void shadow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        for (int i = 1; i <= 6; i++) {
            int a = (int) (0x30 * (1 - i / 7.0));
            round(g, x1 - i, y1 - i + 2, x2 + i, y2 + i + 2, a << 24);
        }
    }
}
