package dev.basehunter.hud;

import dev.basehunter.gui.Theme;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.render.HudModule;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A draggable, resizable piece of the HUD. Each element is a module in the HUD category, so it gets a toggle,
 * settings and a keybind for free. Position is stored as a fraction of the free screen space (0 = left/top,
 * 1 = right/bottom) so elements keep hugging their corner at any window size; scale multiplies its size.
 * Drawing happens in local coordinates starting at (0, 0): call size() with the unscaled width and height.
 */
public abstract class HudElement extends Module {
    public double x, y;
    public float scale = 1f;
    public final double defX, defY;
    public final boolean defaultOn;

    /** Unscaled size from the last frame. */
    protected int w = 60, h = 12;
    /** Screen-space bounds from the last frame (for the editor). */
    public int sx, sy, sw, sh;
    public boolean drawnLastFrame;

    protected HudElement(String name, String description, double x, double y, boolean defaultOn) {
        super(Category.Hud, name, description);
        this.x = this.defX = x;
        this.y = this.defY = y;
        this.defaultOn = defaultOn;
        this.enabledByDefault = defaultOn;
        showInArrayList = false;
        chatFeedback = false;
    }

    /** Draw at (0,0) in local space. Return false to draw nothing this frame (e.g. no target). */
    public abstract boolean draw(GuiGraphicsExtractor g, float tickDelta);

    public void resetPosition() { x = defX; y = defY; scale = 1f; }

    public int width() { return w; }
    public int height() { return h; }

    protected void size(int w, int h) { this.w = Math.max(4, w); this.h = Math.max(4, h); }

    /** Element sits on the right half of the screen: right-align text. */
    protected boolean right() { return x > 0.5; }
    protected boolean bottom() { return y > 0.5; }

    protected static boolean editing() { return HudRenderer.editing; }

    // ---- style helpers ----

    protected Font font() { return mc.font; }
    protected int lh() { return mc.font.lineHeight + 1; }
    protected int tw(String s) { return mc.font.width(s); }

    protected static HudModule style() { return Modules.get().get(HudModule.class); }

    protected int accent() { HudModule s = style(); return s == null ? 0xFFFFFFFF : s.accent.get().getPacked(); }

    protected void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
        HudModule st = style();
        g.text(mc.font, s, x, y, color, st == null || st.shadow.get());
    }

    /** Right-aligned text ending at xr. */
    protected void textRight(GuiGraphicsExtractor g, String s, int xr, int y, int color) { text(g, s, xr - tw(s), y, color); }

    protected void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) { text(g, s, cx - tw(s) / 2, y, color); }

    /** Background card in the global HUD style. */
    protected void panel(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        HudModule st = style();
        if (st != null && !st.background.get()) return;
        int a = st == null ? 150 : st.bgOpacity.get();
        int r = st == null ? 4 : st.corner.get();
        Theme.rrect(g, x1, y1, x2, y2, r, (a << 24) | 0x09090B);
        if (st == null || st.outline.get()) Theme.rborder(g, x1, y1, x2, y2, r, 0x22FFFFFF);
        if (st != null && st.accentBar.get()) g.fill(x1 + r, y1, x2 - r, y1 + 1, accent());
    }

    protected void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, float frac, int color) {
        Theme.pill(g, x, y, x + w, y + h, 0x40FFFFFF);
        int fw = Math.round(w * Math.max(0, Math.min(1, frac)));
        if (fw >= 2) Theme.pill(g, x, y, x + fw, y + h, color);
    }
}
