package dev.basehunter.gui;

import dev.basehunter.modules.base.BaseFinder;
import dev.basehunter.modules.base.BaseMap;
import dev.basehunter.util.ChunkHistory;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.util.Friends;
import dev.basehunter.util.Waypoints;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;

/**
 * Map of your search history: every chunk you've loaded (grey), new chunks (red), old/visited chunks (green),
 * old generation (orange), recent activity (purple), your route, base finds, waypoints and nearby players.
 * Scroll to zoom, drag to pan, right click to drop a waypoint, middle click to copy coordinates.
 */
public class BaseMapScreen extends Screen {
    private static double zoom = 4; // pixels per chunk
    private static boolean showSeen = true, showNew = true, showOld = true, showOldGen = true, showActivity = true, showPath = true, showFinds = true, showWaypoints = true, showMarks = true;

    private double camX, camZ; // block coords at the screen centre
    private boolean follow = true, dragging;
    private double lastMx, lastMy;
    private String hoverText;
    private static java.util.List<dev.basehunter.util.Hotspots.Spot> hotspots = java.util.List.of();
    private static String hotspotKey;
    private float listScroll;
    private long openedAt;

    private Integer focusX, focusZ;

    public BaseMapScreen() { super(Component.literal("Base Map")); }

    /** Opens the map centred on a spot (not following you), zoomed in. */
    public static BaseMapScreen focused(int x, int z) {
        BaseMapScreen s = new BaseMapScreen();
        s.focusX = x; s.focusZ = z;
        return s;
    }

    @Override
    protected void init() {
        BaseMap.ensureWorld();
        if (hotspotKey != null && !hotspotKey.equals(ChunkHistory.currentKey())) hotspots = java.util.List.of();
        if (minecraft.player != null) { camX = minecraft.player.getX(); camZ = minecraft.player.getZ(); }
        if (focusX != null) { camX = focusX; camZ = focusZ; follow = false; zoom = Math.max(zoom, 8); focusX = null; }
        openedAt = System.currentTimeMillis();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) {
        g.fill(0, 0, width, height, 0xFF070708);
    }

    private double sx(double blockX) { return width / 2.0 + (blockX - camX) / 16.0 * zoom; }
    private double sy(double blockZ) { return height / 2.0 + (blockZ - camZ) / 16.0 * zoom; }
    private double bx(double screenX) { return camX + (screenX - width / 2.0) / zoom * 16; }
    private double bz(double screenY) { return camZ + (screenY - height / 2.0) / zoom * 16; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        hoverText = null;
        var p = minecraft.player;
        if (p == null) return;
        if (follow) { camX = p.getX(); camZ = p.getZ(); }

        // region grid (512 blocks) and chunk grid when zoomed in
        drawGrid(g);

        // chunks
        int cs = Math.max(1, (int) Math.ceil(zoom));
        double minCX = bx(0) / 16 - 1, maxCX = bx(width) / 16 + 1, minCZ = bz(0) / 16 - 1, maxCZ = bz(height) / 16 + 1;
        int seen = 0, newC = 0, oldC = 0, act = 0;
        for (Map.Entry<Long, Byte> e : ChunkHistory.chunks().entrySet()) {
            byte f = e.getValue();
            seen++;
            if ((f & ChunkHistory.NEW) != 0) newC++;
            if ((f & ChunkHistory.OLD) != 0) oldC++;
            if ((f & ChunkHistory.ACTIVITY) != 0) act++;
            long k = e.getKey();
            int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
            if (cx < minCX || cx > maxCX || cz < minCZ || cz > maxCZ) continue;
            int col = color(f);
            if (col == 0) continue;
            int x = (int) Math.floor(sx(cx * 16)), y = (int) Math.floor(sy(cz * 16));
            g.fill(x, y, x + cs, y + cs, col);
        }

        // path
        if (showPath) {
            List<int[]> path = ChunkHistory.path();
            for (int i = 1; i < path.size(); i++) {
                int[] a = path.get(i - 1), b = path.get(i);
                if (Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) > 2000) continue; // teleport / pearl
                line(g, sx(a[0]), sy(a[1]), sx(b[0]), sy(b[1]), 0x90F0F0F0);
            }
        }

        String dim = Dims.name(minecraft.level);
        // waypoints
        if (showWaypoints) for (Waypoints.Waypoint w : Waypoints.current(dim)) {
            int x = (int) sx(w.x()), y = (int) sy(w.z());
            Theme.rrect(g, x - 3, y - 3, x + 4, y + 4, 3, 0xFFF4F4F5);
            g.fill(x - 1, y - 1, x + 2, y + 2, 0xFF09090B);
            if (near(mx, my, x, y, 6)) hoverText = "Waypoint " + w.name() + " · " + w.x() + ", " + w.y() + ", " + w.z();
            if (zoom >= 3) g.text(font, w.name(), x + 6, y - 4, 0xFFF4F4F5, true);
        }
        // finds
        if (showFinds) for (FindStore.Find f : FindStore.FINDS) {
            if (!f.dimension().equals(dim)) continue;
            int x = (int) sx(f.x()), y = (int) sy(f.z());
            if (x < -10 || y < -10 || x > width + 10 || y > height + 10) continue;
            dev.basehunter.util.BaseMarks.Status st = showMarks ? dev.basehunter.util.BaseMarks.statusOf(f) : null;
            int col = st != null ? st.argb : f.score() >= 400 ? 0xFF6A6A6A : f.score() >= 150 ? 0xFFE6E6E6 : 0xFFD8D8D8;
            for (int i = 0; i <= 4; i++) g.fill(x - i, y - 4 + i, x + i + 1, y - 3 + i, col);
            for (int i = 0; i < 4; i++) g.fill(x - 3 + i, y + 1 + i, x + 4 - i, y + 2 + i, col);
            if (st != null && zoom >= 2) g.text(font, st == dev.basehunter.util.BaseMarks.Status.GOOD ? "✔" : "✖", x + 5, y - 4, st.argb, true);
            if (near(mx, my, x, y, 6)) hoverText = (st != null ? "[" + st.label + "] " : "") + BaseFinder.label(f) + " · " + f.x() + ", " + f.y() + ", " + f.z() + " · score " + f.score() + (f.details() == null ? "" : " · " + f.details());
        }
        // marks without a find (spots you said weren't bases)
        if (showMarks) for (dev.basehunter.util.BaseMarks.Mark m : dev.basehunter.util.BaseMarks.MARKS) {
            if (!m.dimension().equals(dim)) continue;
            boolean hasFind = false;
            for (FindStore.Find f : FindStore.FINDS) if (f.dimension().equals(dim) && f.distanceTo(m.x(), m.z()) <= 16) { hasFind = true; break; }
            if (hasFind) continue;
            int x = (int) sx(m.x()), y = (int) sy(m.z());
            if (x < -10 || y < -10 || x > width + 10 || y > height + 10) continue;
            int col = m.status().argb;
            for (int i = -3; i <= 3; i++) { g.fill(x + i, y + i, x + i + 1, y + i + 1, col); g.fill(x + i, y - i, x + i + 1, y - i + 1, col); }
            if (near(mx, my, x, y, 6)) hoverText = "[" + m.status().label + "] " + (m.type().isEmpty() ? "" : m.type() + " · ") + m.x() + ", " + m.y() + ", " + m.z();
        }
        // players
        if (BaseMap.INSTANCE == null || BaseMap.INSTANCE.showPlayers.get()) for (Player o : minecraft.level.players()) {
            if (o == p || dev.basehunter.util.FakeEntities.is(o)) continue;
            int x = (int) sx(o.getX()), y = (int) sy(o.getZ());
            g.fill(x - 2, y - 2, x + 3, y + 3, Friends.isFriend(o) ? 0xFFD8D8D8 : 0xFF6A6A6A);
            if (near(mx, my, x, y, 5)) hoverText = o.getName().getString() + " · " + (int) o.getX() + ", " + (int) o.getZ() + " · " + (int) o.distanceTo(p) + "m";
        }
        // hotspots
        for (int i = 0; i < hotspots.size(); i++) {
            var h = hotspots.get(i);
            int x = (int) sx(h.x()), y = (int) sy(h.z());
            int r = 5 + (int) Math.min(10, Math.sqrt(h.chunks()) * zoom / 3);
            Theme.rborder(g, x - r, y - r, x + r + 1, y + r + 1, r, 0xE0FFFFFF);
            g.text(font, String.valueOf(i + 1), x - font.width(String.valueOf(i + 1)) / 2 + 1, y - 3, 0xFFFFFFFF, true);
            if (near(mx, my, x, y, r)) hoverText = "#" + (i + 1) + " " + h.kind() + " · " + h.x() + ", " + h.z() + " · " + h.chunks() + " chunks · " + Math.round(h.newRatio() * 100) + "% new around" + (h.activity() > 0 ? " · " + h.activity() + " activity" : "");
        }
        // you
        drawPlayerArrow(g, sx(p.getX()), sy(p.getZ()), p.getYRot());
        drawHotspotPanel(g, mx, my);

        drawHud(g, mx, my, seen, newC, oldC, act);
        if (hoverText != null) tooltip(g, hoverText, mx, my);
    }

    private int color(byte f) {
        if (showActivity && (f & ChunkHistory.ACTIVITY) != 0) return 0xC0FFFFFF;
        if (showOldGen && (f & ChunkHistory.OLD_GEN) != 0) return 0xB0969696;
        if (showNew && (f & ChunkHistory.NEW) != 0) return 0x905A5A5A;
        if (showOld && (f & ChunkHistory.OLD) != 0) return 0x90C8C8C8;
        if (showSeen && (f & ChunkHistory.SEEN) != 0) return 0x40FFFFFF;
        return 0;
    }

    private void drawGrid(GuiGraphicsExtractor g) {
        int step = zoom >= 6 ? 16 : 512;
        double x0 = Math.floor(bx(0) / step) * step, z0 = Math.floor(bz(0) / step) * step;
        int col = step == 16 ? 0x0CFFFFFF : 0x16FFFFFF;
        for (double x = x0; sx(x) < width; x += step) g.fill((int) sx(x), 0, (int) sx(x) + 1, height, col);
        for (double z = z0; sy(z) < height; z += step) g.fill(0, (int) sy(z), width, (int) sy(z) + 1, col);
        if (step == 16 && zoom >= 6) {
            double rx0 = Math.floor(bx(0) / 512) * 512, rz0 = Math.floor(bz(0) / 512) * 512;
            for (double x = rx0; sx(x) < width; x += 512) g.fill((int) sx(x), 0, (int) sx(x) + 1, height, 0x24FFFFFF);
            for (double z = rz0; sy(z) < height; z += 512) g.fill(0, (int) sy(z), width, (int) sy(z) + 1, 0x24FFFFFF);
        }
        // origin cross
        int ox = (int) sx(0), oz = (int) sy(0);
        g.fill(ox, 0, ox + 1, height, 0x306A6A6A);
        g.fill(0, oz, width, oz + 1, 0x306A6A6A);
    }

    private void line(GuiGraphicsExtractor g, double x1, double y1, double x2, double y2, int col) {
        double dx = x2 - x1, dy = y2 - y1;
        int steps = (int) Math.max(1, Math.min(400, Math.max(Math.abs(dx), Math.abs(dy))));
        if ((x1 < 0 && x2 < 0) || (y1 < 0 && y2 < 0) || (x1 > width && x2 > width) || (y1 > height && y2 > height)) return;
        for (int i = 0; i <= steps; i++) {
            int x = (int) (x1 + dx * i / steps), y = (int) (y1 + dy * i / steps);
            g.fill(x, y, x + 1, y + 1, col);
        }
    }

    private void drawPlayerArrow(GuiGraphicsExtractor g, double x, double y, float yaw) {
        double a = Math.toRadians(yaw);
        double fx = -Math.sin(a), fz = Math.cos(a);
        for (int i = 0; i < 7; i++) {
            double w = (7 - i) * 0.6;
            double cx = x + fx * (i - 3), cy = y + fz * (i - 3);
            int px = (int) Math.round(cx), py = (int) Math.round(cy);
            int r = (int) Math.round(w / 2);
            g.fill(px - r, py - r, px + r + 1, py + r + 1, 0xFFF4F4F5);
        }
        g.fill((int) x - 1, (int) y - 1, (int) x + 2, (int) y + 2, 0xFF09090B);
    }

    private static boolean near(int mx, int my, int x, int y, int r) { return Math.abs(mx - x) <= r && Math.abs(my - y) <= r; }

    private void drawHud(GuiGraphicsExtractor g, int mx, int my, int seen, int newC, int oldC, int act) {
        float a = Math.min(1f, (System.currentTimeMillis() - openedAt) / 250f);
        // title card
        int tw = 190, th = 58;
        Theme.rrect(g, 8, 8, 8 + tw, 8 + th, 6, Theme.alpha(0xE609090B, a));
        Theme.rborder(g, 8, 8, 8 + tw, 8 + th, 6, 0x26FFFFFF);
        g.text(font, "BASE MAP", 16, 14, 0xFFF4F4F5, false);
        g.text(font, Dims.name(minecraft.level) + " · " + FindStore.worldName(), 16 + font.width("BASE MAP  "), 14, 0xFF636368, false);
        double km2 = seen * 256.0 / 1_000_000.0;
        g.text(font, "§7Explored §f" + seen + " §7chunks §8(" + String.format("%.2f", km2) + " km²)", 16, 26, -1, false);
        g.text(font, "§fNew §f" + newC + "  §fOld §f" + oldC + "  §fActivity §f" + act, 16, 37, -1, false);
        g.text(font, "§7Finds §f" + FindStore.FINDS.size() + "  §7Zoom §f" + (zoom >= 1 ? String.format("%.0fx", zoom) : String.format("1/%.0f", 1 / zoom)), 16, 48, -1, false);

        // legend toggles (bottom left)
        String[] names = {"Explored", "New", "Old", "Old gen", "Activity", "Route", "Finds", "Waypoints", "Marks"};
        int[] cols = {0xFF9A9AA0, 0xFF5A5A5A, 0xFFC8C8C8, 0xFF969696, 0xFFFFFFFF, 0xFFF0F0F0, 0xFFE6E6E6, 0xFFF4F4F5, 0xFF55FF55};
        boolean[] on = {showSeen, showNew, showOld, showOldGen, showActivity, showPath, showFinds, showWaypoints, showMarks};
        int lx = 8, ly = height - 8 - names.length * 12 - 6;
        Theme.rrect(g, lx, ly, lx + 92, height - 8, 6, Theme.alpha(0xE609090B, a));
        Theme.rborder(g, lx, ly, lx + 92, height - 8, 6, 0x26FFFFFF);
        for (int i = 0; i < names.length; i++) {
            int y = ly + 4 + i * 12;
            Theme.rrect(g, lx + 6, y + 2, lx + 13, y + 9, 2, on[i] ? cols[i] : 0x30FFFFFF);
            g.text(font, names[i], lx + 18, y + 2, on[i] ? 0xFFF4F4F5 : 0xFF636368, false);
        }

        // export buttons (above the legend)
        String[] ex = {"Save PNG", "To Xaero"};
        for (int i = 0; i < 2; i++) {
            int bx1 = 8 + i * 47, by1 = ly - 18;
            boolean hov = mx >= bx1 && mx < bx1 + 45 && my >= by1 && my < by1 + 14;
            Theme.rrect(g, bx1, by1, bx1 + 45, by1 + 14, 4, Theme.alpha(hov ? 0xF0303034 : 0xE609090B, a));
            Theme.rborder(g, bx1, by1, bx1 + 45, by1 + 14, 4, 0x26FFFFFF);
            g.text(font, ex[i], bx1 + 23 - font.width(ex[i]) / 2, by1 + 3, 0xFFF4F4F5, false);
        }
        // marked bases button (above the export buttons)
        {
            int by1 = ly - 36;
            boolean hov = mx >= 8 && mx < 8 + 92 && my >= by1 && my < by1 + 14;
            Theme.rrect(g, 8, by1, 8 + 92, by1 + 14, 4, Theme.alpha(hov ? 0xF0303034 : 0xE609090B, a));
            Theme.rborder(g, 8, by1, 8 + 92, by1 + 14, 4, 0x26FFFFFF);
            String lab = "Marked bases §8(M)";
            g.text(font, lab, 8 + 46 - font.width(lab) / 2, by1 + 3, 0xFFF4F4F5, false);
        }

        // cursor coords + help (bottom right)
        String cur = (int) bx(mx) + ", " + (int) bz(my) + (follow ? "" : "  §8(F to follow)");
        String help = "Scroll zoom · drag pan · right click waypoint · middle click copy";
        int hw = Math.max(font.width(cur), font.width(help)) + 12;
        Theme.rrect(g, width - hw - 8, height - 34, width - 8, height - 8, 6, Theme.alpha(0xE609090B, a));
        g.text(font, cur, width - hw - 2, height - 29, 0xFFF4F4F5, false);
        g.text(font, help, width - hw - 2, height - 18, 0xFF636368, false);
    }

    private int panelX() { return width - 150; }

    private void drawHotspotPanel(GuiGraphicsExtractor g, int mx, int my) {
        int x = panelX(), y = 8, w = 142;
        boolean bh = mx >= x && mx < x + w && my >= y && my < y + 16;
        Theme.rrect(g, x, y, x + w, y + 16, 6, bh ? 0xF0F4F4F5 : 0xE609090B);
        Theme.rborder(g, x, y, x + w, y + 16, 6, 0x40FFFFFF);
        String label = hotspots.isEmpty() ? "Find hotspots" : "Hotspots · " + hotspots.size() + " (refresh)";
        g.text(font, label, x + (w - font.width(label)) / 2, y + 4, bh ? 0xFF09090B : 0xFFF4F4F5, false);
        if (hotspots.isEmpty()) return;
        int top = y + 20, rowH = 22, maxH = height - 50 - top;
        int h = Math.min(maxH, hotspots.size() * rowH + 4);
        Theme.rrect(g, x, top, x + w, top + h, 6, 0xE609090B);
        Theme.rborder(g, x, top, x + w, top + h, 6, 0x26FFFFFF);
        listScroll = Math.max(0, Math.min(listScroll, hotspots.size() * rowH + 4 - h));
        g.enableScissor(x, top + 2, x + w, top + h - 2);
        for (int i = 0; i < hotspots.size(); i++) {
            var s = hotspots.get(i);
            int ry = top + 2 + i * rowH - Math.round(listScroll);
            boolean hv = mx >= x && mx < x + w && my >= ry && my < ry + rowH && my >= top && my < top + h;
            if (hv) Theme.rrect(g, x + 2, ry, x + w - 2, ry + rowH - 1, 4, 0x18FFFFFF);
            g.text(font, "§f#" + (i + 1) + " §f" + s.kind(), x + 6, ry + 2, -1, false);
            g.text(font, "§7" + s.x() + ", " + s.z() + " §8" + s.chunks() + "ch " + Math.round(s.newRatio() * 100) + "%", x + 6, ry + 12, -1, false);
        }
        g.disableScissor();
    }

    /** Handles clicks on the hotspot button and list. Returns true if consumed. */
    private boolean clickHotspots(double mx, double my, int button) {
        int x = panelX(), w = 142;
        if (mx < x || mx >= x + w) return false;
        if (my >= 8 && my < 24) {
            int excl = 1000;
            hotspots = dev.basehunter.util.Hotspots.analyze(ChunkHistory.chunks(), excl);
            hotspotKey = ChunkHistory.currentKey();
            dev.basehunter.hud.Notifications.push("Base Map", hotspots.isEmpty() ? "No hotspots yet: explore more" : hotspots.size() + " hotspots found", dev.basehunter.hud.Notifications.Kind.INFO);
            return true;
        }
        if (hotspots.isEmpty()) return false;
        int top = 28, rowH = 22;
        int i = (int) ((my - top - 2 + listScroll) / rowH);
        if (my < top || i < 0 || i >= hotspots.size()) return false;
        var s = hotspots.get(i);
        if (button == 1) {
            String name = "Hotspot " + (i + 1);
            Waypoints.add(name, Dims.name(minecraft.level), s.x(), minecraft.player.getBlockY(), s.z());
            dev.basehunter.hud.Notifications.push("Base Map", "Waypoint " + name + " added", dev.basehunter.hud.Notifications.Kind.GOOD);
        } else {
            follow = false;
            camX = s.x();
            camZ = s.z();
            zoom = Math.max(zoom, 6);
        }
        return true;
    }

    private int legendIndex(double mx, double my) {
        int n = 9, lx = 8, ly = height - 8 - n * 12 - 6;
        if (mx < lx || mx > lx + 92 || my < ly + 4) return -1;
        int i = (int) ((my - ly - 4) / 12);
        return i >= 0 && i < n ? i : -1;
    }

    private void tooltip(GuiGraphicsExtractor g, String text, int mx, int my) {
        int w = font.width(text) + 10;
        int x = Math.min(mx + 10, width - w - 4), y = Math.max(4, my - 16);
        Theme.rrect(g, x, y, x + w, y + 13, 4, 0xF0101012);
        Theme.rborder(g, x, y, x + w, y + 13, 4, 0x40FFFFFF);
        g.text(font, text, x + 5, y + 3, 0xFFF4F4F5, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        if (clickHotspots(e.x(), e.y(), e.button())) return true;
        int ly0 = height - 8 - 9 * 12 - 6 - 18;
        if (e.button() == 0 && e.y() >= ly0 - 18 && e.y() < ly0 - 4 && e.x() >= 8 && e.x() < 8 + 92) {
            dev.basehunter.modules.misc.MenuSettings.click(1f);
            minecraft.gui.setScreen(new MarksScreen(this));
            return true;
        }
        if (e.button() == 0 && e.y() >= ly0 && e.y() < ly0 + 14 && e.x() >= 8 && e.x() < 8 + 92) {
            boolean png = e.x() < 8 + 47;
            dev.basehunter.modules.misc.MenuSettings.click(1f);
            try {
                if (png) {
                    java.nio.file.Path out = dev.basehunter.util.MapExport.png(4096);
                    dev.basehunter.hud.Notifications.push("Base Map", "Saved " + out.getFileName(), dev.basehunter.hud.Notifications.Kind.GOOD);
                    net.minecraft.util.Util.getPlatform().openPath(out.getParent());
                } else {
                    int n = dev.basehunter.util.MapExport.xaero();
                    dev.basehunter.hud.Notifications.push("Xaero", n + " finds added, rejoin to see them", dev.basehunter.hud.Notifications.Kind.GOOD);
                }
            } catch (Exception ex) {
                dev.basehunter.hud.Notifications.push("Export failed", String.valueOf(ex.getMessage()), dev.basehunter.hud.Notifications.Kind.BAD);
            }
            return true;
        }
        int li = legendIndex(e.x(), e.y());
        if (li >= 0 && e.button() == 0) {
            switch (li) {
                case 0 -> showSeen = !showSeen; case 1 -> showNew = !showNew; case 2 -> showOld = !showOld; case 3 -> showOldGen = !showOldGen;
                case 4 -> showActivity = !showActivity; case 5 -> showPath = !showPath; case 6 -> showFinds = !showFinds; case 7 -> showWaypoints = !showWaypoints; default -> showMarks = !showMarks;
            }
            return true;
        }
        int x = (int) bx(e.x()), z = (int) bz(e.y());
        if (e.button() == 1) {
            String dim = Dims.name(minecraft.level);
            int y = minecraft.player == null ? 64 : minecraft.player.getBlockY();
            String name = "Map " + (Waypoints.ALL.size() + 1);
            Waypoints.add(name, dim, x, y, z);
            dev.basehunter.hud.Notifications.push("Base Map", "Waypoint " + name + " at " + x + ", " + z, dev.basehunter.hud.Notifications.Kind.GOOD);
            return true;
        }
        if (e.button() == 2) {
            minecraft.keyboardHandler.setClipboard(x + " ~ " + z);
            dev.basehunter.hud.Notifications.push("Base Map", "Copied " + x + " ~ " + z, dev.basehunter.hud.Notifications.Kind.INFO);
            return true;
        }
        dragging = true;
        lastMx = e.x();
        lastMy = e.y();
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (dragging) {
            follow = false;
            camX -= (e.x() - lastMx) / zoom * 16;
            camZ -= (e.y() - lastMy) / zoom * 16;
            lastMx = e.x();
            lastMy = e.y();
            return true;
        }
        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) { dragging = false; return super.mouseReleased(e); }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (!hotspots.isEmpty() && mx >= panelX() && my >= 28) { listScroll -= (float) v * 22; return true; }
        double bxBefore = bx(mx), bzBefore = bz(my);
        zoom = Math.max(0.125, Math.min(32, zoom * (v > 0 ? 1.25 : 0.8)));
        if (!follow) {
            camX += bxBefore - bx(mx);
            camZ += bzBefore - bz(my);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == GLFW.GLFW_KEY_F || e.key() == GLFW.GLFW_KEY_SPACE) { follow = true; return true; }
        if (e.key() == GLFW.GLFW_KEY_M) { minecraft.gui.setScreen(new MarksScreen(this)); return true; }
        if (BaseMap.INSTANCE != null && e.key() == BaseMap.INSTANCE.openKey.get()) { onClose(); return true; }
        return super.keyPressed(e);
    }
}
