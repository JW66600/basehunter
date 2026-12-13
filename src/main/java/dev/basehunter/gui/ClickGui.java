package dev.basehunter.gui;

import dev.basehunter.BaseHunter;
import dev.basehunter.module.Category;
import dev.basehunter.module.Config;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import dev.basehunter.util.Keys;
import dev.basehunter.util.UpdateChecker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * One-window click GUI: category sidebar on the left, module cards in the middle, settings of the
 * selected module on the right. Left click a card: toggle (and select). Right click: select only.
 * Drag the top bar to move the window. Type anywhere to search.
 */
public class ClickGui extends Screen {
    private static final int TOP = 26, SIDE = 100, CARD = 26, SROW = 13, SLIDER_ROW = 17, PAD = 6;

    // persistent between openings
    private static Category selectedCat = Category.BaseHunting;
    private static Module selected;
    private static int winDX, winDY;
    private static final Set<Setting<?>> COLOR_OPEN = new HashSet<>();
    private static final Set<String> GROUP_FLIPPED = new HashSet<>();

    private final Map<Object, Float> anims = new HashMap<>();
    private long lastFrame, openedAt;
    private float listScroll, listScrollTarget, setScroll, setScrollTarget;

    private int wx, wy, ww, wh, listW, setX, setW;
    private boolean draggingWin;
    private int dragDx, dragDy;
    private Module binding;
    private Setting<?> sliding;
    private int slideX, slideW, slideChannel = -1;
    private String search = "";
    private String tooltip;

    private interface Row {
        int height();
        void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my);
        void click(int x, int y, int mx, int my, int button);
        default String tip() { return null; }
    }

    public static void expandForPreview(Module m) { selected = m; selectedCat = m.category; }

    public ClickGui() { super(Component.literal("Base Hunter")); }

    @Override
    protected void init() {
        super.init();
        openedAt = lastFrame = System.currentTimeMillis();
        if (selected == null) {
            List<Module> l = Modules.get().getGroup(selectedCat);
            if (!l.isEmpty()) selected = l.get(0);
        }
        UpdateChecker.checkAsync();
    }

    private void layout() {
        ww = Math.min(width - 16, Math.max(360, Math.min(560, width - 60)));
        wh = Math.min(height - 16, Math.max(210, Math.min(320, height - 50)));
        wx = Math.max(4, Math.min(width - ww - 4, (width - ww) / 2 + winDX));
        wy = Math.max(4, Math.min(height - wh - 4, (height - wh) / 2 + winDY));
        listW = Math.max(120, (ww - SIDE) * 44 / 100);
        setX = wx + SIDE + listW;
        setW = ww - SIDE - listW;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        Config.save();
        super.onClose();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        if (minecraft.level == null) { super.extractBackground(g, mx, my, delta); return; }
        g.blurBeforeThisStratum();
        g.fillGradient(0, 0, width, height, 0x38000000, 0x80000000);
    }

    // ---------- animation helpers ----------

    private float dt;

    private float anim(Object key, boolean on, float speed) {
        float v = anims.getOrDefault(key, on ? 1f : 0f);
        float target = on ? 1f : 0f;
        v += (target - v) * Math.min(1f, dt * speed);
        if (Math.abs(target - v) < 0.002f) v = target;
        anims.put(key, v);
        return v;
    }

    private static int lerpColor(int a, int b, float t) {
        int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return (int) (aa + (ba - aa) * t) << 24 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    private static int alpha(int color, float a) {
        return ((int) ((color >>> 24) * Math.max(0, Math.min(1, a))) << 24) | (color & 0xFFFFFF);
    }

    // ---------- module list ----------

    private List<Module> listed() {
        List<Module> out = new ArrayList<>();
        if (!search.isEmpty()) {
            for (Module m : Modules.get().getAll())
                if (m.title.toLowerCase().contains(search) || m.name.contains(search) || (m.description != null && m.description.toLowerCase().contains(search))) out.add(m);
            out.sort(Comparator.comparing(m -> !m.title.toLowerCase().startsWith(search)));
        } else out.addAll(Modules.get().getGroup(selectedCat));
        return out;
    }

    private static List<Category> shown() {
        List<Category> l = new ArrayList<>();
        for (Category c : Category.values()) if (!Modules.get().getGroup(c).isEmpty()) l.add(c);
        return l;
    }

    private static String icon(Category c) {
        return switch (c) {
            case BaseHunting -> "⌂";
            case Render -> "◉";
            case Movement -> "➤";
            case Combat -> "⚔";
            case Player -> "☺";
            case Misc -> "✦";
        };
    }

    // ---------- rendering ----------

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        long now = System.currentTimeMillis();
        dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        layout();
        tooltip = null;

        float open = Math.min(1f, (now - openedAt) / 220f);
        float ease = 1 - (1 - open) * (1 - open) * (1 - open);
        int oy = (int) ((1 - ease) * 14);
        wy += oy;

        listScroll += (listScrollTarget - listScroll) * Math.min(1f, dt * 16);
        setScroll += (setScrollTarget - setScroll) * Math.min(1f, dt * 16);

        // window
        Theme.shadow(g, wx, wy, wx + ww, wy + wh);
        Theme.round(g, wx, wy, wx + ww, wy + wh, 0xC80A0A0C);
        Theme.border(g, wx, wy, wx + ww, wy + wh, 0x30FFFFFF);
        // sidebar + top bar tint
        g.fill(wx + 1, wy + TOP, wx + SIDE, wy + wh - 1, 0x40000000);
        g.fill(wx + SIDE, wy + TOP, wx + SIDE + 1, wy + wh - 1, 0x1EFFFFFF);
        g.fill(setX, wy + TOP, setX + 1, wy + wh - 1, 0x1EFFFFFF);
        g.fillGradient(wx + 1, wy + 1, wx + ww - 1, wy + TOP, 0x30FFFFFF, 0x08FFFFFF);
        g.fill(wx + 1, wy + TOP, wx + ww - 1, wy + TOP + 1, 0x26FFFFFF);
        g.fill(wx + 3, wy + 1, wx + ww - 3, wy + 2, 0x40FFFFFF);

        drawTopBar(g, mx, my);
        drawSidebar(g, mx, my);
        drawList(g, mx, my);
        drawSettings(g, mx, my);

        if (tooltip != null && !tooltip.isEmpty()) drawTooltip(g, tooltip, mx, my);
    }

    private void drawTopBar(GuiGraphicsExtractor g, int mx, int my) {
        // logo
        int lx = wx + 9, ly = wy + 9;
        Theme.round(g, lx, ly - 3, lx + 14, ly + 11, 0xFFF2F2F2);
        g.text(font, "B", lx + 4, ly, 0xFF0A0A0C, false);
        g.text(font, "BASE HUNTER", lx + 20, ly, Theme.TEXT, true);
        String ver = "v" + UpdateChecker.currentVersion();
        g.text(font, ver, lx + 22 + font.width("BASE HUNTER"), ly, Theme.TEXT_FAINT, false);

        // search box
        int sw = Math.min(150, ww / 3), sx = wx + ww - sw - 8, sy = wy + 6;
        boolean active = !search.isEmpty();
        float a = anim("search", active || hover(mx, my, sx, sy, sw, 14), 12);
        Theme.round(g, sx, sy, sx + sw, sy + 14, lerpColor(0x50000000, 0x70000000, a));
        Theme.border(g, sx, sy, sx + sw, sy + 14, lerpColor(0x22FFFFFF, 0x66FFFFFF, a));
        String q = active ? search + ((System.currentTimeMillis() / 500 % 2 == 0) ? "_" : "") : "Type to search...";
        g.text(font, "⌕", sx + 4, sy + 3, Theme.TEXT_FAINT, false);
        g.text(font, trim(q, sw - 18), sx + 14, sy + 3, active ? Theme.TEXT : Theme.TEXT_FAINT, false);

        // update pill
        String upd = UpdateChecker.statusShort();
        if (upd != null) {
            int uw = font.width(upd) + 10, ux = sx - uw - 6;
            boolean h = hover(mx, my, ux, sy, uw, 14);
            boolean avail = UpdateChecker.updateAvailable();
            Theme.round(g, ux, sy, ux + uw, sy + 14, avail ? (h ? 0xFFFFFFFF : 0xE6F2F2F2) : 0x30FFFFFF);
            g.text(font, upd, ux + 5, sy + 3, avail ? 0xFF0A0A0C : Theme.TEXT_DIM, false);
            if (h) tooltip = avail ? "Click to open the download page" : "Base Hunter checks GitHub for new versions when you open this menu";
        }
    }

    private void drawSidebar(GuiGraphicsExtractor g, int mx, int my) {
        int y = wy + TOP + 8;
        g.text(font, "CATEGORIES", wx + 10, y, Theme.TEXT_FAINT, false);
        y += 13;
        for (Category c : shown()) {
            boolean sel = search.isEmpty() && c == selectedCat;
            boolean h = hover(mx, my, wx + 4, y, SIDE - 8, 18);
            float s = anim("cat" + c, sel, 14), hv = anim("cath" + c, h, 18);
            if (s > 0.01f) Theme.round(g, wx + 4, y, wx + SIDE - 4, y + 18, alpha(0xFFF2F2F2, s * 0.95f));
            if (hv > 0.01f && !sel) Theme.round(g, wx + 4, y, wx + SIDE - 4, y + 18, alpha(0x1CFFFFFF, hv));
            int col = lerpColor(h ? Theme.TEXT : Theme.TEXT_DIM, 0xFF0A0A0C, s);
            g.text(font, icon(c), wx + 10, y + 5, col, false);
            int on = 0;
            for (Module m : Modules.get().getGroup(c)) if (m.isActive()) on++;
            g.text(font, trim(c.title, SIDE - 28 - (on > 0 ? font.width(String.valueOf(on)) + 4 : 0)), wx + 22, y + 5, col, false);
            if (on > 0) {
                String n = String.valueOf(on);
                int nx = wx + SIDE - 10 - font.width(n);
                g.text(font, n, nx, y + 5, lerpColor(Theme.TEXT_FAINT, 0xFF555555, s), false);
            }
            y += 20;
        }
        // footer
        int active = 0, total = 0;
        for (Module m : Modules.get().getAll()) { total++; if (m.isActive()) active++; }
        String f = active + " / " + total + " on";
        g.text(font, f, wx + 10, wy + wh - 14, Theme.TEXT_FAINT, false);
    }

    private int listTop() { return wy + TOP + 4; }
    private int listBottom() { return wy + wh - 4; }

    private void drawList(GuiGraphicsExtractor g, int mx, int my) {
        int x = wx + SIDE + 1, top = listTop(), bottom = listBottom();
        List<Module> mods = listed();
        int header = 16;
        String title = search.isEmpty() ? selectedCat.title.toUpperCase() : "SEARCH · " + mods.size() + " RESULT" + (mods.size() == 1 ? "" : "S");
        g.text(font, title, x + PAD + 2, top + 4, Theme.TEXT_FAINT, false);
        int contentH = mods.size() * (CARD + 3);
        int viewH = bottom - top - header;
        listScrollTarget = Math.max(0, Math.min(listScrollTarget, Math.max(0, contentH - viewH)));
        g.enableScissor(x, top + header, x + listW - 1, bottom);
        int y = top + header - Math.round(listScroll);
        for (Module m : mods) {
            if (y + CARD > top + header && y < bottom) drawCard(g, m, x + PAD, y, listW - PAD * 2 - 1, mx, my, my >= top + header && my < bottom);
            y += CARD + 3;
        }
        g.disableScissor();
        if (mods.isEmpty()) g.text(font, "Nothing found", x + PAD + 2, top + header + 6, Theme.TEXT_FAINT, false);
        drawScrollbar(g, x + listW - 4, top + header, viewH, contentH, listScroll);
    }

    private void drawCard(GuiGraphicsExtractor g, Module m, int x, int y, int w, int mx, int my, boolean inView) {
        boolean h = inView && hover(mx, my, x, y, w, CARD);
        boolean sel = m == selected;
        float on = anim(m, m.isActive(), 14), hv = anim("h" + m.name, h, 18), sv = anim("s" + m.name, sel, 14);
        int bg = lerpColor(0x1AFFFFFF, 0x2EFFFFFF, Math.max(hv * 0.7f, sv));
        Theme.round(g, x, y, x + w, y + CARD, bg);
        if (sv > 0.01f) Theme.border(g, x, y, x + w, y + CARD, alpha(0x70FFFFFF, sv));
        // active accent
        if (on > 0.01f) g.fill(x + 1, y + 4, x + 3, y + CARD - 4, alpha(0xFFFFFFFF, on));

        int textX = x + 8;
        int switchX = x + w - 24;
        String key = m.keybind > 0 ? shortKey(m.keybind) : null;
        int keyW = key != null ? font.width(key) + 6 : 0;
        g.text(font, trim(m.title, switchX - textX - keyW - 6), textX, y + 4, lerpColor(Theme.TEXT_DIM, Theme.TEXT, Math.max(on, hv)), on > 0.5f);
        if (m.description != null) g.text(font, trim(m.description, switchX - textX - 4), textX, y + 15, Theme.TEXT_FAINT, false);
        if (key != null) {
            int kx = switchX - keyW - 4;
            Theme.round(g, kx, y + 3, kx + keyW, y + 13, 0x24FFFFFF);
            g.text(font, key, kx + 3, y + 4, Theme.TEXT_FAINT, false);
        }
        drawSwitch(g, switchX, y + 9, on);
        if (h) tooltip = null;
    }

    private void drawSwitch(GuiGraphicsExtractor g, int x, int y, float on) {
        Theme.round(g, x, y, x + 18, y + 9, lerpColor(0x30FFFFFF, 0xF0F2F2F2, on));
        int kx = x + 1 + Math.round(on * 9);
        Theme.round(g, kx, y + 1, kx + 7, y + 8, lerpColor(0xFFBDBDBD, 0xFF0A0A0C, on));
    }

    private void drawScrollbar(GuiGraphicsExtractor g, int x, int y, int viewH, int contentH, float scroll) {
        if (contentH <= viewH) return;
        int barH = Math.max(14, viewH * viewH / contentH);
        int by = y + (int) ((viewH - barH) * (scroll / (contentH - viewH)));
        g.fill(x, by, x + 2, by + barH, 0x50FFFFFF);
    }

    // ---------- settings pane ----------

    private int setHeaderH() { return 38; }

    private void drawSettings(GuiGraphicsExtractor g, int mx, int my) {
        int x = setX + 1, top = wy + TOP + 1, bottom = wy + wh - 4;
        if (selected == null) {
            g.text(font, "Select a module", x + 10, top + 12, Theme.TEXT_FAINT, false);
            return;
        }
        Module m = selected;
        // header
        g.fillGradient(x, top, wx + ww - 1, top + setHeaderH(), 0x14FFFFFF, 0x00FFFFFF);
        g.text(font, trim(m.title, setW - 44), x + 10, top + 8, Theme.TEXT, true);
        g.text(font, m.category.title, x + 10, top + 20, Theme.TEXT_FAINT, false);
        int swx = wx + ww - 30;
        drawSwitch(g, swx, top + 9, anim(m, m.isActive(), 14));
        if (hover(mx, my, swx, top + 7, 20, 13)) tooltip = m.isActive() ? "Turn off" : "Turn on";
        g.fill(x + 6, top + setHeaderH() - 1, wx + ww - 7, top + setHeaderH(), 0x1EFFFFFF);

        int rTop = top + setHeaderH() + 2;
        List<Row> rows = rows(m);
        int contentH = 0;
        for (Row r : rows) contentH += r.height();
        int viewH = bottom - rTop;
        setScrollTarget = Math.max(0, Math.min(setScrollTarget, Math.max(0, contentH - viewH)));
        g.enableScissor(x, rTop, wx + ww - 1, bottom);
        int y = rTop - Math.round(setScroll);
        for (Row r : rows) {
            if (y + r.height() > rTop && y < bottom) {
                r.draw(g, x, y, mx, my);
                if (hover(mx, my, x, y, setW, r.height()) && my >= rTop && my < bottom) tooltip = r.tip();
            }
            y += r.height();
        }
        g.disableScissor();
        drawScrollbar(g, wx + ww - 5, rTop, viewH, contentH, setScroll);
    }

    /** Usable row width inside the settings pane. */
    private int rw() { return setW - 6; }

    private List<Row> rows(Module m) {
        List<Row> rows = new ArrayList<>();
        if (m.description != null) rows.addAll(descriptionRows(m.description));
        rows.add(bindRow(m));
        rows.add(bindModeRow(m));
        boolean first = true;
        for (SettingGroup sg : m.settings.groups) {
            int visible = 0;
            for (Setting<?> s : sg.settings) if (s.isVisible()) visible++;
            if (visible == 0) continue;
            String key = m.name + "/" + sg.name;
            boolean open = first != GROUP_FLIPPED.contains(key);
            if (m.settings.groups.size() > 1) rows.add(groupRow(sg.name, key, open, visible));
            else open = true;
            first = false;
            if (open) for (Setting<?> s : sg.settings) if (s.isVisible()) addSettingRows(rows, s);
        }
        rows.add(actionsRow(m));
        return rows;
    }

    private List<Row> descriptionRows(String text) {
        List<Row> out = new ArrayList<>();
        int max = rw() - 16;
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String test = line.isEmpty() ? word : line + " " + word;
            if (font.width(test) > max && !line.isEmpty()) { lines.add(line.toString()); line = new StringBuilder(word); }
            else line = new StringBuilder(test);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        if (lines.size() > 3) { lines = new ArrayList<>(lines.subList(0, 3)); lines.set(2, trim(lines.get(2) + "...", max)); }
        for (int i = 0; i < lines.size(); i++) {
            final String l = lines.get(i);
            final boolean last = i == lines.size() - 1;
            out.add(new Row() {
                public int height() { return last ? 14 : 10; }
                public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) { g.text(font, l, x + 10, y + 1, Theme.TEXT_DIM, false); }
                public void click(int x, int y, int mx, int my, int b) {}
            });
        }
        return out;
    }

    private void rowBg(GuiGraphicsExtractor g, int x, int y, int h, int mx, int my, Object key) {
        boolean hv = hover(mx, my, x + 4, y, rw() - 4, h);
        float a = anim("bg" + System.identityHashCode(key), hv, 20);
        if (a > 0.01f) Theme.round(g, x + 4, y, x + rw(), y + h, alpha(0x14FFFFFF, a));
    }

    private Row bindRow(Module m) {
        return new Row() {
            public int height() { return SROW; }
            public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
                rowBg(g, x, y, SROW, mx, my, "bind");
                g.text(font, "Keybind", x + 10, y + 3, Theme.TEXT_DIM, false);
                String v = binding == m ? "press a key..." : Keys.name(m.keybind);
                int vw = font.width(v) + 8, vx = x + rw() - vw - 4;
                Theme.round(g, vx, y + 1, vx + vw, y + SROW - 1, binding == m ? 0xE6F2F2F2 : 0x24FFFFFF);
                g.text(font, v, vx + 4, y + 3, binding == m ? 0xFF0A0A0C : Theme.TEXT, false);
            }
            public void click(int x, int y, int mx, int my, int b) {
                if (b == 0) binding = m;
                else if (b == 1) unbind(m);
            }
            public String tip() { return "Click, then press a key or mouse button (Esc cancels). Right click or Backspace unbinds."; }
        };
    }

    private Row bindModeRow(Module m) {
        return new Row() {
            public int height() { return SROW; }
            public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
                rowBg(g, x, y, SROW, mx, my, "bindmode");
                g.text(font, "Key mode", x + 10, y + 3, Theme.TEXT_DIM, false);
                segmented(g, x + rw() - 4, y + 1, new String[]{"Toggle", "Hold"}, m.holdMode ? 1 : 0);
            }
            public void click(int x, int y, int mx, int my, int b) { m.holdMode = !m.holdMode; Config.markDirty(); }
            public String tip() { return "Toggle: press to turn on/off. Hold: only on while the key is held."; }
        };
    }

    /** Right-aligned segmented control ending at xr. */
    private void segmented(GuiGraphicsExtractor g, int xr, int y, String[] opts, int sel) {
        int total = 0;
        for (String o : opts) total += font.width(o) + 8;
        int x = xr - total;
        Theme.round(g, x, y, xr, y + SROW - 2, 0x24FFFFFF);
        for (int i = 0; i < opts.length; i++) {
            int w = font.width(opts[i]) + 8;
            if (i == sel) Theme.round(g, x, y, x + w, y + SROW - 2, 0xE6F2F2F2);
            g.text(font, opts[i], x + 4, y + 2, i == sel ? 0xFF0A0A0C : Theme.TEXT_DIM, false);
            x += w;
        }
    }

    private Row actionsRow(Module m) {
        return new Row() {
            public int height() { return SROW + 10; }
            public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
                int half = (rw() - 14) / 2;
                button(g, x + 6, y + 5, half, "Reset settings", hover(mx, my, x + 6, y + 5, half, SROW));
                button(g, x + 10 + half, y + 5, half, "Reset all", hover(mx, my, x + 10 + half, y + 5, half, SROW));
            }
            public void click(int x, int y, int mx, int my, int b) {
                int half = (rw() - 14) / 2;
                if (my < y + 5 || my > y + 5 + SROW) return;
                m.settings.all().forEach(Setting::reset);
                if (mx >= x + 10 + half) {
                    m.keybind = -1;
                    m.holdMode = false;
                    m.info("Settings and keybind reset.");
                } else m.info("Settings reset to default.");
                Config.markDirty();
            }
            public String tip() { return "Reset settings: defaults for this module. Reset all: also clears its keybind."; }
        };
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean hovered) {
        Theme.round(g, x, y, x + w, y + SROW, hovered ? 0x40FFFFFF : 0x1EFFFFFF);
        Theme.border(g, x, y, x + w, y + SROW, 0x2AFFFFFF);
        String l = trim(label, w - 6);
        g.text(font, l, x + (w - font.width(l)) / 2, y + 3, hovered ? Theme.TEXT : Theme.TEXT_DIM, false);
    }

    private static String shortKey(int key) {
        String n = Keys.name(key);
        return switch (n) {
            case "Right Mouse" -> "RMB"; case "Middle Mouse" -> "MMB"; case "Mouse 4" -> "M4"; case "Mouse 5" -> "M5";
            default -> n.length() > 5 ? n.substring(0, 5) : n;
        };
    }

    private void unbind(Module m) {
        m.keybind = -1;
        Config.markDirty();
        m.info("Unbound.");
    }

    private Row groupRow(String name, String key, boolean open, int count) {
        return new Row() {
            public int height() { return SROW + 5; }
            public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
                boolean h = hover(mx, my, x + 4, y + 3, rw() - 4, SROW);
                float a = anim("grp" + key, h, 20);
                g.fill(x + 6, y + 2, x + rw(), y + 3, 0x14FFFFFF);
                g.text(font, (open ? "▾ " : "▸ ") + name.toUpperCase(), x + 8, y + 6, lerpColor(open ? Theme.TEXT : Theme.TEXT_DIM, 0xFFFFFFFF, a), false);
                String c = String.valueOf(count);
                g.text(font, c, x + rw() - 4 - font.width(c), y + 6, Theme.TEXT_FAINT, false);
            }
            public void click(int x, int y, int mx, int my, int b) { if (!GROUP_FLIPPED.remove(key)) GROUP_FLIPPED.add(key); }
            public String tip() { return open ? "Click to collapse" : "Click to expand"; }
        };
    }

    private void addSettingRows(List<Row> rows, Setting<?> s) {
        final int h = (s instanceof IntSetting || s instanceof DoubleSetting) ? SLIDER_ROW : SROW;
        rows.add(new Row() {
            public int height() { return h; }
            public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
                rowBg(g, x, y, h, mx, my, s);
                drawSetting(g, s, x, y);
            }
            public void click(int x, int y, int mx, int my, int b) { clickSetting(s, x, y, mx, b); }
            public String tip() { return s.description; }
        });
        if (s instanceof ColorSetting cs && COLOR_OPEN.contains(s)) {
            String[] ch = {"R", "G", "B", "A"};
            for (int i = 0; i < 4; i++) {
                final int channel = i;
                rows.add(new Row() {
                    public int height() { return SROW; }
                    public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
                        int v = channelValue(cs.get(), channel);
                        int bx = x + 24, bw = rw() - 32;
                        Theme.round(g, bx, y + 5, bx + bw, y + 8, Theme.TRACK);
                        Theme.round(g, bx, y + 5, bx + Math.max(3, (int) (bw * v / 255.0)), y + 8, channelColor(channel));
                        g.text(font, ch[channel], x + 14, y + 3, Theme.TEXT_DIM, false);
                    }
                    public void click(int x, int y, int mx, int my, int b) {
                        sliding = cs; slideChannel = channel; slideX = x + 24; slideW = rw() - 32;
                        applySlide(mx);
                    }
                });
            }
        }
    }

    private static int channelValue(SettingColor c, int ch) { return switch (ch) { case 0 -> c.r; case 1 -> c.g; case 2 -> c.b; default -> c.a; }; }
    private static int channelColor(int ch) { return switch (ch) { case 0 -> 0xE0E09A9A; case 1 -> 0xE09AE09A; case 2 -> 0xE09AA8E0; default -> 0xE0D0D0D0; }; }

    private void drawSetting(GuiGraphicsExtractor g, Setting<?> s, int x, int y) {
        int tx = x + 10, ty = y + 3, r = x + rw() - 4;
        switch (s) {
            case BoolSetting b -> {
                g.text(font, trim(s.title, rw() - 40), tx, ty, b.get() ? Theme.TEXT : Theme.TEXT_DIM, false);
                drawSwitch(g, r - 18, y + 2, anim(s, b.get(), 16));
            }
            case IntSetting is -> slider(g, s, s.title, String.valueOf(is.get()), x, y, (is.get() - is.sliderMin) / (double) Math.max(1, is.sliderMax - is.sliderMin));
            case DoubleSetting ds -> slider(g, s, s.title, ds.valueString(), x, y, (ds.get() - ds.sliderMin) / Math.max(1e-9, ds.sliderMax - ds.sliderMin));
            case EnumSetting<?> es -> {
                String v = es.get().name();
                int vw = font.width(v) + 18, vx = r - vw;
                g.text(font, trim(s.title, vx - tx - 4), tx, ty, Theme.TEXT_DIM, false);
                Theme.round(g, vx, y + 1, r, y + SROW - 1, 0x24FFFFFF);
                g.text(font, "‹", vx + 3, ty, Theme.TEXT_FAINT, false);
                g.text(font, v, vx + 9, ty, Theme.TEXT, false);
                g.text(font, "›", r - 7, ty, Theme.TEXT_FAINT, false);
            }
            case ColorSetting cs -> {
                g.text(font, s.title, tx, ty, Theme.TEXT_DIM, false);
                Theme.round(g, r - 16, y + 2, r, y + SROW - 2, 0x60FFFFFF);
                g.fill(r - 15, y + 3, r - 1, y + SROW - 3, cs.get().getPacked());
            }
            default -> {
                g.text(font, trim(s.title, rw() / 2), tx, ty, Theme.TEXT_DIM, false);
                String v = trim(s.valueString(), rw() / 2 - 20);
                g.text(font, v + " ›", r - font.width(v + " ›"), ty, Theme.TEXT, false);
            }
        }
    }

    private void slider(GuiGraphicsExtractor g, Setting<?> s, String label, String value, int x, int y, double frac) {
        frac = Math.max(0, Math.min(1, frac));
        float shown = anims.getOrDefault("sl" + System.identityHashCode(s), (float) frac);
        shown += ((float) frac - shown) * Math.min(1f, dt * 20);
        anims.put("sl" + System.identityHashCode(s), shown);
        int sx = x + 10, sw = rw() - 14, fx = sx + (int) (sw * shown);
        int ty = y + SLIDER_ROW - 5;
        Theme.round(g, sx, ty, sx + sw, ty + 3, Theme.TRACK);
        if (fx - sx >= 3) Theme.round(g, sx, ty, fx, ty + 3, 0xE6F2F2F2);
        Theme.round(g, Math.max(sx, fx - 3), ty - 2, Math.max(sx, fx - 3) + 6, ty + 5, 0xFFFFFFFF);
        int vw = font.width(value);
        g.text(font, trim(label, rw() - 24 - vw), x + 10, y + 2, Theme.TEXT_DIM, false);
        g.text(font, value, x + rw() - 4 - vw, y + 2, Theme.TEXT, false);
    }

    private void drawTooltip(GuiGraphicsExtractor g, String text, int mx, int my) {
        int max = 200;
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String test = line.isEmpty() ? word : line + " " + word;
            if (font.width(test) > max && !line.isEmpty()) { lines.add(line.toString()); line = new StringBuilder(word); }
            else line = new StringBuilder(test);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        int w = 0;
        for (String l : lines) w = Math.max(w, font.width(l));
        int h = lines.size() * 10 + 6;
        int x = Math.min(mx + 10, width - w - 12), y = Math.max(4, my - h - 4);
        Theme.round(g, x, y, x + w + 10, y + h, 0xF0101012);
        Theme.border(g, x, y, x + w + 10, y + h, 0x40FFFFFF);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x + 5, y + 4 + i * 10, Theme.TEXT, false);
    }

    private String trim(String s, int w) {
        if (w <= 6) return "";
        if (font.width(s) <= w) return s;
        while (s.length() > 1 && font.width(s + "..") > w) s = s.substring(0, s.length() - 1);
        return s + "..";
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void clickSetting(Setting<?> s, int x, int y, int mx, int b) {
        switch (s) {
            case BoolSetting bs -> bs.set(!bs.get());
            case IntSetting is -> {
                if (b == 1) { is.reset(); break; }
                sliding = is; slideX = x + 10; slideW = rw() - 14; applySlide(mx);
            }
            case DoubleSetting ds -> {
                if (b == 1) { ds.reset(); break; }
                sliding = ds; slideX = x + 10; slideW = rw() - 14; applySlide(mx);
            }
            case EnumSetting es -> es.cycle(b == 1 ? -1 : 1);
            case ColorSetting cs -> { if (!COLOR_OPEN.remove(cs)) COLOR_OPEN.add(cs); }
            case StringListSetting sl -> minecraft.gui.setScreen(new ListEditScreen(this, sl));
            case BlockListSetting bl -> minecraft.gui.setScreen(new ListEditScreen(this, bl));
            case EntityTypeListSetting el -> minecraft.gui.setScreen(new ListEditScreen(this, el));
            default -> {}
        }
        Config.markDirty();
    }

    private void applySlide(double mx) {
        double frac = Math.max(0, Math.min(1, (mx - slideX) / slideW));
        switch (sliding) {
            case IntSetting is -> is.set((int) Math.round(is.sliderMin + frac * (is.sliderMax - is.sliderMin)));
            case DoubleSetting ds -> {
                double v = ds.sliderMin + frac * (ds.sliderMax - ds.sliderMin);
                ds.set(Math.round(v * 100) / 100.0);
            }
            case ColorSetting cs -> {
                SettingColor c = cs.get().copy();
                int v = (int) Math.round(frac * 255);
                switch (slideChannel) { case 0 -> c.r = v; case 1 -> c.g = v; case 2 -> c.b = v; default -> c.a = v; }
                cs.set(c);
            }
            default -> {}
        }
        Config.markDirty();
    }

    private static boolean hover(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---------- input ----------

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        layout();
        int mx = (int) e.x(), my = (int) e.y();
        int b = e.button();
        if (binding != null && b >= 1) {
            binding.keybind = Keys.MOUSE + b;
            binding.info("Bound to (highlight)%s", Keys.name(binding.keybind));
            binding = null;
            Config.markDirty();
            return true;
        }
        if (!hover(mx, my, wx, wy, ww, wh)) return super.mouseClicked(e, doubleClick);

        // top bar: update pill, search, drag
        if (my < wy + TOP) {
            int sw = Math.min(150, ww / 3), sx = wx + ww - sw - 8;
            String upd = UpdateChecker.statusShort();
            if (upd != null && UpdateChecker.updateAvailable()) {
                int uw = font.width(upd) + 10, ux = sx - uw - 6;
                if (hover(mx, my, ux, wy + 6, uw, 14)) { UpdateChecker.openDownloadPage(); return true; }
            }
            if (hover(mx, my, sx, wy + 6, sw, 14)) { if (b == 1) search = ""; return true; }
            if (b == 0) { draggingWin = true; dragDx = mx - winDX; dragDy = my - winDY; }
            return true;
        }

        // sidebar
        if (mx < wx + SIDE) {
            int y = wy + TOP + 21;
            for (Category c : shown()) {
                if (hover(mx, my, wx + 4, y, SIDE - 8, 18)) {
                    selectedCat = c;
                    search = "";
                    listScrollTarget = listScroll = 0;
                    return true;
                }
                y += 20;
            }
            return true;
        }

        // module list
        if (mx < setX) {
            int top = listTop() + 16;
            if (my < top || my >= listBottom()) return true;
            int y = top - Math.round(listScroll);
            int x = wx + SIDE + 1 + PAD, w = listW - PAD * 2 - 1;
            for (Module m : listed()) {
                if (hover(mx, my, x, y, w, CARD)) {
                    if (selected != m) { selected = m; setScrollTarget = setScroll = 0; }
                    if (b == 0) m.toggle();
                    return true;
                }
                y += CARD + 3;
            }
            return true;
        }

        // settings pane
        if (selected != null) {
            int top = wy + TOP + 1;
            if (my < top + setHeaderH()) {
                if (hover(mx, my, wx + ww - 32, top + 5, 24, 15) && b == 0) selected.toggle();
                return true;
            }
            int rTop = top + setHeaderH() + 2;
            if (my >= wy + wh - 4) return true;
            int y = rTop - Math.round(setScroll);
            for (Row r : rows(selected)) {
                if (hover(mx, my, setX + 1, y, setW, r.height())) {
                    r.click(setX + 1, y, mx, my, b);
                    return true;
                }
                y += r.height();
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (draggingWin) {
            winDX = (int) e.x() - dragDx;
            winDY = (int) e.y() - dragDy;
            return true;
        }
        if (sliding != null) { applySlide(e.x()); return true; }
        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        draggingWin = false;
        sliding = null;
        slideChannel = -1;
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        layout();
        if (mx >= wx + SIDE && mx < setX) { listScrollTarget = Math.max(0, listScrollTarget - (float) v * 28); return true; }
        if (mx >= setX && mx < wx + ww) { setScrollTarget = Math.max(0, setScrollTarget - (float) v * 28); return true; }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        int key = e.key();
        if (binding != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { binding = null; return true; }
            binding.keybind = (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) ? -1 : key;
            binding.info(binding.keybind > 0 ? "Bound to (highlight)%s" : "Unbound.", Keys.name(binding.keybind));
            binding = null;
            Config.markDirty();
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE && !search.isEmpty()) {
            search = search.substring(0, search.length() - 1);
            listScrollTarget = 0;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && !search.isEmpty()) { search = ""; return true; }
        if (key == BaseHunter.guiKey && search.isEmpty()) { onClose(); return true; }
        return super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        if (binding != null) return true;
        String s = e.codepointAsString().toLowerCase();
        if (search.isEmpty() && e.codepoint() == GLFW.GLFW_KEY_X + 32 && BaseHunter.guiKey == GLFW.GLFW_KEY_X) return true;
        if (s.matches("[a-z0-9 -]")) {
            search += s;
            listScrollTarget = 0;
            return true;
        }
        return super.charTyped(e);
    }
}
