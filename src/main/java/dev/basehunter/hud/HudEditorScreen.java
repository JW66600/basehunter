package dev.basehunter.hud;

import dev.basehunter.gui.ClickGui;
import dev.basehunter.gui.Theme;
import dev.basehunter.module.Config;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Drag HUD elements around, drag the corner handle (or scroll) to resize, right click for settings.
 * Elements snap to the screen edges, the centre lines and each other; hold Shift to place freely.
 * The panel on the left turns elements on and off.
 */
public class HudEditorScreen extends Screen {
    private static final int SNAP = 4, PANEL_W = 130, ROW = 13;
    private static boolean panelOpen = true;

    private final Screen parent;
    private HudElement dragging, resizing, selected;
    private int grabDx, grabDy;
    private float startScale;
    private int startW, startMx;
    private int guideX = -1, guideY = -1;
    private float panelScroll;
    private long openedAt;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("HUD Editor"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        HudRenderer.editing = true;
        openedAt = System.currentTimeMillis();
    }

    @Override
    public void removed() { HudRenderer.editing = false; Config.save(); }

    @Override
    public void onClose() {
        HudRenderer.editing = false;
        Config.save();
        minecraft.gui.setScreen(parent);
    }

    @Override public boolean isPauseScreen() { return false; }

    private static List<HudElement> elements() {
        List<HudElement> l = new ArrayList<>();
        for (Module m : Modules.get().getAll()) if (m instanceof HudElement e) l.add(e);
        return l;
    }

    private static List<HudElement> visible() {
        List<HudElement> l = new ArrayList<>();
        for (HudElement e : elements()) if (e.isActive()) l.add(e);
        return l;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        // Grid so the layout is easy to judge; no blur so the HUD stays readable.
        g.fill(0, 0, width, height, 0x30000000);
        for (int x = 0; x < width; x += 20) g.fill(x, 0, x + 1, height, 0x0CFFFFFF);
        for (int y = 0; y < height; y += 20) g.fill(0, y, width, y + 1, 0x0CFFFFFF);
        g.fill(width / 2, 0, width / 2 + 1, height, 0x18FFFFFF);
        g.fill(0, height / 2, width, height / 2 + 1, 0x18FFFFFF);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        HudElement hover = hovered(mx, my);
        for (HudElement e : visible()) {
            boolean h = e == hover || e == dragging || e == resizing, sel = e == selected;
            int x1 = e.sx - 1, y1 = e.sy - 1, x2 = e.sx + e.sw + 1, y2 = e.sy + e.sh + 1;
            Theme.rborder(g, x1, y1, x2, y2, 3, h || sel ? 0xCCFFFFFF : 0x40FFFFFF);
            if (h || sel) {
                g.fill(x2 - 5, y2 - 5, x2, y2, 0xFFFFFFFF);
                String label = e.title + " §7" + Math.round(e.scale * 100) + "%";
                int lw = font.width(label) + 8;
                int ly = y1 > 14 ? y1 - 13 : y2 + 2;
                int lx = Math.max(2, Math.min(width - lw - 2, x1));
                Theme.pill(g, lx, ly, lx + lw, ly + 11, 0xE609090B);
                g.text(font, label, lx + 4, ly + 2, 0xFFF4F4F5, false);
            }
        }
        if (guideX >= 0) g.fill(guideX, 0, guideX + 1, height, 0xAAFFFFFF);
        if (guideY >= 0) g.fill(0, guideY, width, guideY + 1, 0xAAFFFFFF);

        // hint bar
        float a = Math.min(1f, (System.currentTimeMillis() - openedAt) / 300f);
        String hint = width > 520 ? "Drag to move · corner or scroll to resize · right click for settings · Shift = no snap · R reset · Esc done"
            : "Drag · scroll resizes · right click settings · R reset";
        int hw = font.width(hint) + 14, hx = (width - hw) / 2, hy = height - 22;
        Theme.pill(g, hx, hy, hx + hw, hy + 14, Theme.alpha(0xE609090B, a));
        g.text(font, hint, hx + 7, hy + 3, Theme.alpha(0xFFA1A1A6, a), false);

        drawPanel(g, mx, my);
    }

    private int panelX() { return 6; }
    private int panelY() { return 30; }
    private int panelH() { return panelOpen ? Math.min(height - 70, 18 + elements().size() * ROW + 4) : 18; }

    private void drawPanel(GuiGraphicsExtractor g, int mx, int my) {
        int x = panelX(), y = panelY(), h = panelH();
        Theme.shadow(g, x, y, x + PANEL_W, y + h);
        Theme.rrect(g, x, y, x + PANEL_W, y + h, 6, 0xEE09090B);
        Theme.rborder(g, x, y, x + PANEL_W, y + h, 6, 0x26FFFFFF);
        g.text(font, "HUD ELEMENTS", x + 8, y + 5, 0xFFF4F4F5, false);
        g.text(font, panelOpen ? "−" : "+", x + PANEL_W - 12, y + 5, 0xFFA1A1A6, false);
        if (!panelOpen) return;
        List<HudElement> all = elements();
        int top = y + 18, bottom = y + h - 3;
        int content = all.size() * ROW;
        panelScroll = Math.max(0, Math.min(panelScroll, Math.max(0, content - (bottom - top))));
        g.enableScissor(x, top, x + PANEL_W, bottom);
        int ry = top - Math.round(panelScroll);
        for (HudElement e : all) {
            boolean hv = mx >= x && mx < x + PANEL_W && my >= ry && my < ry + ROW && my >= top && my < bottom;
            if (hv) Theme.rrect(g, x + 3, ry, x + PANEL_W - 3, ry + ROW, 3, 0x16FFFFFF);
            g.text(font, e.title, x + 8, ry + 3, e.isActive() ? 0xFFF4F4F5 : 0xFF636368, false);
            int sx = x + PANEL_W - 24;
            Theme.pill(g, sx, ry + 2, sx + 16, ry + 10, e.isActive() ? 0xF0F4F4F5 : 0x30FFFFFF);
            int kx = e.isActive() ? sx + 9 : sx + 1;
            Theme.pill(g, kx, ry + 3, kx + 6, ry + 9, e.isActive() ? 0xFF09090B : 0xFFBDBDBD);
            ry += ROW;
        }
        g.disableScissor();
    }

    private HudElement hovered(double mx, double my) {
        List<HudElement> v = visible();
        for (int i = v.size() - 1; i >= 0; i--) {
            HudElement e = v.get(i);
            if (mx >= e.sx - 1 && mx <= e.sx + e.sw + 1 && my >= e.sy - 1 && my <= e.sy + e.sh + 1) return e;
        }
        return null;
    }

    private boolean inPanel(double mx, double my) {
        return mx >= panelX() && mx < panelX() + PANEL_W && my >= panelY() && my < panelY() + panelH();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent ev, boolean dbl) {
        double mx = ev.x(), my = ev.y();
        int b = ev.button();
        if (inPanel(mx, my)) {
            if (my < panelY() + 18) { panelOpen = !panelOpen; return true; }
            int ry = panelY() + 18 - Math.round(panelScroll);
            for (HudElement e : elements()) {
                if (my >= ry && my < ry + ROW) {
                    if (b == 0) e.toggle();
                    else if (b == 1) openSettings(e);
                    return true;
                }
                ry += ROW;
            }
            return true;
        }
        HudElement e = hovered(mx, my);
        if (e == null) { selected = null; return super.mouseClicked(ev, dbl); }
        selected = e;
        if (b == 1) { openSettings(e); return true; }
        if (b != 0) return true;
        if (mx >= e.sx + e.sw - 5 && my >= e.sy + e.sh - 5) {
            resizing = e;
            startScale = e.scale;
            startW = Math.max(1, e.sw);
            startMx = (int) mx;
        } else {
            dragging = e;
            grabDx = (int) mx - e.sx;
            grabDy = (int) my - e.sy;
        }
        return true;
    }

    private void openSettings(HudElement e) {
        ClickGui.expandForPreview(e);
        minecraft.gui.setScreen(new ClickGui());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent ev, double dx, double dy) {
        boolean free = hasShift();
        if (resizing != null) {
            float s = startScale * (startW + (float) (ev.x() - startMx)) / startW;
            resizing.scale = clampScale(Math.round(s * 20) / 20f);
            Config.markDirty();
            return true;
        }
        if (dragging != null) {
            int nx = (int) ev.x() - grabDx, ny = (int) ev.y() - grabDy;
            guideX = guideY = -1;
            if (!free) {
                int[] sx = snap(nx, dragging.sw, width, true);
                int[] sy = snap(ny, dragging.sh, height, false);
                nx = sx[0]; guideX = sx[1];
                ny = sy[0]; guideY = sy[1];
            }
            int freeW = Math.max(1, width - dragging.sw), freeH = Math.max(1, height - dragging.sh);
            dragging.x = Math.max(0, Math.min(1, nx / (double) freeW));
            dragging.y = Math.max(0, Math.min(1, ny / (double) freeH));
            Config.markDirty();
            return true;
        }
        return super.mouseDragged(ev, dx, dy);
    }

    private boolean hasShift() {
        var w = minecraft.getWindow();
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(w, GLFW.GLFW_KEY_LEFT_SHIFT) || com.mojang.blaze3d.platform.InputConstants.isKeyDown(w, GLFW.GLFW_KEY_RIGHT_SHIFT);
    }

    /** Snaps a position to screen edges, centre and other elements' edges. Returns {pos, guideLine or -1}. */
    private int[] snap(int pos, int size, int screen, boolean horizontal) {
        List<int[]> targets = new ArrayList<>(); // {targetPos for element start, guide line}
        targets.add(new int[]{0, -1});
        targets.add(new int[]{screen - size, -1});
        targets.add(new int[]{screen / 2 - size / 2, screen / 2});
        for (HudElement o : visible()) {
            if (o == dragging) continue;
            int s = horizontal ? o.sx : o.sy, len = horizontal ? o.sw : o.sh;
            targets.add(new int[]{s, s});
            targets.add(new int[]{s + len - size, s + len});
            targets.add(new int[]{s + len + 2, s + len + 1});
            targets.add(new int[]{s - size - 2, s - 1});
        }
        int best = pos, guide = -1, bestD = SNAP + 1;
        for (int[] t : targets) {
            int d = Math.abs(pos - t[0]);
            if (d < bestD) { bestD = d; best = t[0]; guide = t[1]; }
        }
        return new int[]{best, guide};
    }

    private static float clampScale(float s) { return Math.max(0.4f, Math.min(3f, s)); }

    @Override
    public boolean mouseReleased(MouseButtonEvent ev) {
        dragging = null;
        resizing = null;
        guideX = guideY = -1;
        return super.mouseReleased(ev);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (inPanel(mx, my)) { panelScroll -= (float) v * 20; return true; }
        HudElement e = hovered(mx, my);
        if (e != null) {
            e.scale = clampScale(Math.round((e.scale + (float) v * 0.05f) * 20) / 20f);
            Config.markDirty();
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean keyPressed(KeyEvent ev) {
        int k = ev.key();
        HudElement s = selected;
        if (s != null) {
            int freeW = Math.max(1, width - s.sw), freeH = Math.max(1, height - s.sh);
            switch (k) {
                case GLFW.GLFW_KEY_LEFT -> { s.x = Math.max(0, s.x - 1.0 / freeW); Config.markDirty(); return true; }
                case GLFW.GLFW_KEY_RIGHT -> { s.x = Math.min(1, s.x + 1.0 / freeW); Config.markDirty(); return true; }
                case GLFW.GLFW_KEY_UP -> { s.y = Math.max(0, s.y - 1.0 / freeH); Config.markDirty(); return true; }
                case GLFW.GLFW_KEY_DOWN -> { s.y = Math.min(1, s.y + 1.0 / freeH); Config.markDirty(); return true; }
                case GLFW.GLFW_KEY_R -> { s.resetPosition(); Config.markDirty(); return true; }
                case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> { if (s.isActive()) s.toggle(); selected = null; return true; }
                default -> {}
            }
        }
        return super.keyPressed(ev);
    }
}
