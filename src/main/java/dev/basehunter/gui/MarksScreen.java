package dev.basehunter.gui;

import dev.basehunter.modules.base.BaseMarking;
import dev.basehunter.util.BaseMarks;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Review of everything you marked while hunting: good bases, destroyed bases and spots that weren't bases.
 * Filter by verdict, sort by newest or nearest, change a verdict, delete it, copy coordinates or open it on the map.
 */
public class MarksScreen extends Screen {
    private static int filter = 0;      // 0 all, 1 good, 2 destroyed, 3 not a base
    private static boolean allDims = false, nearest = false;
    private static final String[] TABS = {"All", "Good", "Destroyed", "Not a base"};
    private static final BaseMarks.Status[] TAB_STATUS = {null, BaseMarks.Status.GOOD, BaseMarks.Status.DESTROYED, BaseMarks.Status.NOT_BASE};

    private final Screen parent;
    private float scroll;
    private long openedAt;
    private List<BaseMarks.Mark> rows = List.of();
    private String toast = "";
    private long toastUntil;

    // layout, worked out each frame
    private int wx, wy, ww, wh, listTop, listBottom;
    private static final int ROW = 30;

    public MarksScreen(Screen parent) {
        super(Component.literal("Marked Bases"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        FindStore.ensureLoaded();
        openedAt = System.currentTimeMillis();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) {
        g.fill(0, 0, width, height, 0xC0050506);
    }

    private void refresh() {
        String dim = minecraft.level == null ? "" : Dims.name(minecraft.level);
        BaseMarks.Status want = TAB_STATUS[filter];
        List<BaseMarks.Mark> list = new ArrayList<>();
        for (BaseMarks.Mark m : BaseMarks.MARKS) {
            if (want != null && m.status() != want) continue;
            if (!allDims && !m.dimension().equals(dim)) continue;
            list.add(m);
        }
        if (nearest && minecraft.player != null) {
            double px = minecraft.player.getX(), pz = minecraft.player.getZ();
            list.sort(Comparator.comparingDouble((BaseMarks.Mark m) -> m.dimension().equals(dim) ? m.distanceTo(px, pz) : Double.MAX_VALUE));
        } else list.sort(Comparator.comparingLong(BaseMarks.Mark::time).reversed());
        rows = list;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        refresh();
        float a = Math.min(1f, (System.currentTimeMillis() - openedAt) / 200f);
        ww = Math.min(width - 24, 560);
        wh = height - 24;
        wx = (width - ww) / 2;
        wy = 12 + Math.round((1 - a) * 10);

        Theme.shadow(g, wx, wy, wx + ww, wy + wh);
        Theme.rrect(g, wx, wy, wx + ww, wy + wh, 8, Theme.alpha(0xF209090B, a));
        Theme.rborder(g, wx, wy, wx + ww, wy + wh, 8, 0x26FFFFFF);

        // header
        g.text(font, "MARKED BASES", wx + 12, wy + 10, Theme.TEXT, false);
        g.text(font, FindStore.worldName(), wx + 12 + font.width("MARKED BASES  "), wy + 10, Theme.TEXT_FAINT, false);
        int good = BaseMarks.count(BaseMarks.Status.GOOD), dead = BaseMarks.count(BaseMarks.Status.DESTROYED), no = BaseMarks.count(BaseMarks.Status.NOT_BASE);
        int total = good + dead + no;
        String sum = "§a" + good + " good  §6" + dead + " destroyed  §c" + no + " not a base";
        g.text(font, sum, wx + ww - 12 - font.width(sum), wy + 10, -1, false);
        // hit-rate bar: how many of your checked finds were real bases
        int bx1 = wx + 12, bx2 = wx + ww - 12, by = wy + 23;
        g.fill(bx1, by, bx2, by + 3, 0x30FFFFFF);
        if (total > 0) {
            int gw = (bx2 - bx1) * good / total, dw = (bx2 - bx1) * dead / total;
            g.fill(bx1, by, bx1 + gw, by + 3, 0xFF55FF55);
            g.fill(bx1 + gw, by, bx1 + gw + dw, by + 3, 0xFFFFAA33);
            g.fill(bx1 + gw + dw, by, bx2, by + 3, 0xFFFF4444);
        }

        // tabs + toggles (toggles drop to a second row when the window is narrow)
        hits.clear();
        int tx = wx + 12, ty = wy + 32;
        for (int i = 0; i < TABS.length; i++) {
            BaseMarks.Status st = TAB_STATUS[i];
            String label = TABS[i] + " " + (st == null ? total : BaseMarks.count(st));
            int tw = font.width(label) + 14;
            boolean on = filter == i, hov = in(mx, my, tx, ty, tw, 16);
            int col = st == null ? 0xFFF4F4F5 : st.argb;
            Theme.rrect(g, tx, ty, tx + tw, ty + 16, 5, on ? Theme.alpha(col, 0.22f) : hov ? 0x20FFFFFF : 0x10FFFFFF);
            if (on) Theme.rborder(g, tx, ty, tx + tw, ty + 16, 5, Theme.alpha(col, 0.8f));
            g.text(font, label, tx + 7, ty + 4, on ? col : Theme.TEXT_DIM, false);
            final int fi = i;
            hits.add(new Hit(tx, ty, tw, 16, false, () -> { filter = fi; scroll = 0; }));
            tx += tw + 4;
        }
        String[] toggles = {allDims ? "All dimensions" : "This dimension", nearest ? "Nearest first" : "Newest first"};
        int togglesW = font.width(toggles[0]) + font.width(toggles[1]) + 32;
        boolean secondRow = tx + 8 + togglesW > wx + ww - 12;
        int toy = secondRow ? ty + 20 : ty;
        int rx = wx + ww - 12;
        for (int i = toggles.length - 1; i >= 0; i--) {
            int tw = font.width(toggles[i]) + 14;
            rx -= tw;
            boolean hov = in(mx, my, rx, toy, tw, 16);
            Theme.rrect(g, rx, toy, rx + tw, toy + 16, 5, hov ? 0x30FFFFFF : 0x14FFFFFF);
            g.text(font, toggles[i], rx + 7, toy + 4, Theme.TEXT, false);
            final int fi = i;
            hits.add(new Hit(rx, toy, tw, 16, false, () -> { if (fi == 0) allDims = !allDims; else nearest = !nearest; scroll = 0; }));
            rx -= 4;
        }

        // list
        listTop = wy + (secondRow ? 74 : 54);
        listBottom = wy + wh - 22;
        int listH = listBottom - listTop;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() * ROW - listH)));
        if (rows.isEmpty()) {
            String e = total == 0 ? "Nothing marked yet. In free cam, aim at a find and click." : "No marks match this filter.";
            int ew = font.width(e);
            g.text(font, e, wx + (ww - ew) / 2, listTop + 30, Theme.TEXT_FAINT, false);
            if (total == 0) {
                String e2 = "§aLMB §7good   §6MMB §7destroyed   §cRMB §7not a base";
                g.text(font, e2, wx + (ww - font.width(e2)) / 2, listTop + 44, -1, false);
            }
        }
        g.enableScissor(wx + 2, listTop, wx + ww - 2, listBottom);
        String hover = null;
        String curDim = minecraft.level == null ? "" : Dims.name(minecraft.level);
        for (int i = 0; i < rows.size(); i++) {
            int ry = listTop + i * ROW - Math.round(scroll);
            if (ry + ROW < listTop || ry > listBottom) continue;
            BaseMarks.Mark m = rows.get(i);
            boolean rowHov = in(mx, my, wx + 8, ry, ww - 16, ROW - 2) && my >= listTop && my < listBottom;
            Theme.rrect(g, wx + 8, ry, wx + ww - 8, ry + ROW - 2, 5, rowHov ? 0x16FFFFFF : 0x0AFFFFFF);
            g.fill(wx + 8, ry + 3, wx + 10, ry + ROW - 5, m.status().argb);

            // actions first, so the text knows how much room it has
            String[] acts = {"Good", "Dest.", "Not", "Map", wpLabel(m), "✕"};
            int ax = wx + ww - 14;
            for (int k = acts.length - 1; k >= 0; k--) {
                int aw = font.width(acts[k]) + 10;
                ax -= aw;
                int ay = ry + 7;
                boolean hov = rowHov && in(mx, my, ax, ay, aw, 14);
                boolean cur = k < 3 && m.status() == BaseMarks.Status.values()[k];
                int col = k < 3 ? BaseMarks.Status.values()[k].argb : k == 5 ? 0xFFFF6666 : 0xFFF4F4F5;
                boolean disabled = k == 3 && !m.dimension().equals(curDim);
                Theme.rrect(g, ax, ay, ax + aw, ay + 14, 4, cur ? Theme.alpha(col, 0.28f) : hov && !disabled ? 0x30FFFFFF : 0x12FFFFFF);
                if (cur) Theme.rborder(g, ax, ay, ax + aw, ay + 14, 4, Theme.alpha(col, 0.9f));
                g.text(font, acts[k], ax + 5, ay + 3, disabled ? Theme.TEXT_FAINT : cur || hov ? col : Theme.TEXT_DIM, false);
                if (hov) hover = switch (k) {
                    case 0 -> "Mark as good base"; case 1 -> "Mark as destroyed base"; case 2 -> "Mark as not a base";
                    case 3 -> disabled ? "Only for this dimension" : "Show on the base map";
                    case 4 -> hasWaypoint(m) ? "Remove its waypoint" : "Add a waypoint here";
                    default -> "Delete this mark";
                };
                final int fk = k;
                if (!disabled) hits.add(new Hit(ax, ay, aw, 14, true, () -> action(m, fk)));
                ax -= 3;
            }
            int textMax = ax - (wx + 16) - 8;

            String title = colour(m.status()) + cap(m.status().label) + (m.type().isEmpty() ? "" : " §8· §f" + cap(m.type()));
            String coords = m.x() + ", " + m.y() + ", " + m.z() + (m.dimension().equals(curDim) ? "" : " " + m.dimension());
            boolean coordsBelow = font.width(title) + 10 + font.width(coords) > textMax;
            if (font.width(title) > textMax) title = font.plainSubstrByWidth(title, textMax - 6) + "…";
            g.text(font, title, wx + 16, ry + 4, -1, false);
            int cx = coordsBelow ? wx + 16 : wx + 16 + font.width(title) + 10, cy = coordsBelow ? ry + 16 : ry + 4;
            int cw = font.width(coords);
            boolean coordHov = rowHov && in(mx, my, cx, cy - 2, cw, 11);
            g.text(font, coords, cx, cy, coordHov ? 0xFFFFFFFF : Theme.TEXT_DIM, false);
            if (coordHov) hover = "Click to copy coordinates";
            hits.add(new Hit(cx, cy - 2, cw, 11, true, () -> {
                minecraft.keyboardHandler.setClipboard(m.x() + " " + m.y() + " " + m.z());
                say("Copied " + m.x() + " " + m.y() + " " + m.z());
            }));

            StringBuilder sub = new StringBuilder();
            if (minecraft.player != null && m.dimension().equals(curDim)) sub.append(dist(m.distanceTo(minecraft.player.getX(), minecraft.player.getZ()))).append(" away · ");
            sub.append(ago(m.time()));
            if (!m.blocks().isEmpty()) sub.append(" · ").append(m.blocks().replace("_", " ").replace(",", ", "));
            String s = sub.toString();
            int sx = coordsBelow ? cx + cw + 8 : wx + 16;
            int maxW = textMax - (sx - (wx + 16));
            if (maxW > 20) {
                if (font.width(s) > maxW) s = font.plainSubstrByWidth(s, maxW - 6) + "…";
                g.text(font, s, sx, ry + 16, Theme.TEXT_FAINT, false);
            }
        }
        g.disableScissor();
        // scrollbar
        int content = rows.size() * ROW;
        if (content > listH) {
            int barH = Math.max(20, listH * listH / content);
            int barY = listTop + Math.round((listH - barH) * (scroll / (content - listH)));
            g.fill(wx + ww - 5, barY, wx + ww - 3, barY + barH, 0x60FFFFFF);
        }

        // footer
        String foot = rows.size() + " shown · scroll · Esc to close";
        g.text(font, foot, wx + 12, wy + wh - 15, Theme.TEXT_FAINT, false);
        if (System.currentTimeMillis() < toastUntil) g.text(font, toast, wx + ww - 12 - font.width(toast), wy + wh - 15, 0xFFF4F4F5, false);
        if (hover != null) {
            int w = font.width(hover) + 10;
            int x = Math.min(mx + 10, width - w - 4), y = Math.max(4, my - 16);
            Theme.rrect(g, x, y, x + w, y + 13, 4, 0xF0101012);
            g.text(font, hover, x + 5, y + 3, 0xFFF4F4F5, false);
        }
    }

    /** A clickable area from the last frame, so clicks always match what was drawn. */
    private record Hit(int x, int y, int w, int h, boolean inList, Runnable action) {}
    private final List<Hit> hits = new ArrayList<>();

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (e.button() != 0) return true;
        double mx = e.x(), my = e.y();
        for (Hit h : new ArrayList<>(hits)) {
            if (h.inList() && (my < listTop || my >= listBottom)) continue;
            if (in(mx, my, h.x(), h.y(), h.w(), h.h())) { click(); h.action().run(); return true; }
        }
        return true;
    }

    private void action(BaseMarks.Mark m, int k) {
        switch (k) {
            case 0, 1, 2 -> {
                BaseMarks.Status s = BaseMarks.Status.values()[k];
                if (s != m.status()) { BaseMarking.changeStatus(m, s); say(cap(s.label) + " · " + m.x() + ", " + m.z()); }
            }
            case 3 -> minecraft.gui.setScreen(BaseMapScreen.focused(m.x(), m.z()));
            case 4 -> {
                if (hasWaypoint(m)) {
                    dev.basehunter.util.Waypoints.ALL.removeIf(w -> sameSpot(w, m));
                    dev.basehunter.module.Config.markDirty();
                    say("Waypoint removed");
                } else {
                    dev.basehunter.util.Waypoints.add(cap(m.status().label) + " " + m.x() + "," + m.z(), m.dimension(), m.x(), m.y(), m.z());
                    say("Waypoint added at " + m.x() + ", " + m.z());
                }
            }
            default -> { BaseMarking.deleteMark(m); say("Deleted mark at " + m.x() + ", " + m.z()); }
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= (float) v * ROW;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (e.key() == GLFW.GLFW_KEY_DOWN || e.key() == GLFW.GLFW_KEY_PAGE_DOWN) { scroll += e.key() == GLFW.GLFW_KEY_DOWN ? ROW : ROW * 8; return true; }
        if (e.key() == GLFW.GLFW_KEY_UP || e.key() == GLFW.GLFW_KEY_PAGE_UP) { scroll -= e.key() == GLFW.GLFW_KEY_UP ? ROW : ROW * 8; return true; }
        return super.keyPressed(e);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private static boolean hasWaypoint(BaseMarks.Mark m) {
        for (var w : dev.basehunter.util.Waypoints.ALL) if (sameSpot(w, m)) return true;
        return false;
    }

    private static boolean sameSpot(dev.basehunter.util.Waypoints.Waypoint w, BaseMarks.Mark m) {
        return w.server().equals(FindStore.worldName()) && w.dimension().equals(m.dimension())
            && Math.abs(w.x() - m.x()) <= 2 && Math.abs(w.z() - m.z()) <= 2;
    }

    private static String wpLabel(BaseMarks.Mark m) { return hasWaypoint(m) ? "-WP" : "+WP"; }

    private void say(String s) { toast = s; toastUntil = System.currentTimeMillis() + 2000; }

    private static void click() { dev.basehunter.modules.misc.MenuSettings.click(1f); }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static String colour(BaseMarks.Status s) {
        return switch (s) { case GOOD -> "§a"; case DESTROYED -> "§6"; case NOT_BASE -> "§c"; };
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String dist(double d) {
        return d >= 1000 ? String.format("%.1fk", d / 1000) : (int) d + "m";
    }

    static String ago(long t) {
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        if (s < 60) return "just now";
        if (s < 3600) return s / 60 + " min ago";
        if (s < 86400) return s / 3600 + " h ago";
        return s / 86400 + " d ago";
    }
}
