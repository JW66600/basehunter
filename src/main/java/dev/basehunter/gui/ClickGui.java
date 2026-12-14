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
    /** 0 = a category, 1 = favourites, 2 = everything that's on. */
    private static int view;
    private static Module selected;
    private static int winDX, winDY, customW, customH;
    private static final Set<String> FAVORITES = new LinkedHashSet<>();
    private static final Set<Setting<?>> COLOR_OPEN = new HashSet<>();
    private static final Set<String> GROUP_FLIPPED = new HashSet<>();

    private final Map<Object, Float> anims = new HashMap<>();
    private long lastFrame, openedAt;
    private float listScroll, listScrollTarget, setScroll, setScrollTarget;

    private int wx, wy, ww, wh, listW, setX, setW;
    private boolean draggingWin, resizingWin;
    private int resizeStartW, resizeStartH, resizeMx, resizeMy;
    private StringSetting editing;
    private KeybindSetting bindingSetting;
    private int hudBtnX = -1, hudBtnW, logoEnd;
    private String lastViewKey = "";
    private long viewChangedAt;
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

    public static void expandForPreview(Module m) { selected = m; selectedCat = m.category; view = 0; }
    public static void showView(int v) { view = v; }

    public static com.google.gson.JsonObject saveState() {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("x", winDX);
        o.addProperty("y", winDY);
        o.addProperty("w", customW);
        o.addProperty("h", customH);
        o.addProperty("category", selectedCat.name());
        o.addProperty("view", view);
        com.google.gson.JsonArray fav = new com.google.gson.JsonArray();
        for (String f : FAVORITES) fav.add(f);
        o.add("favorites", fav);
        return o;
    }

    public static void loadState(com.google.gson.JsonObject o) {
        try {
            if (o.has("x")) winDX = o.get("x").getAsInt();
            if (o.has("y")) winDY = o.get("y").getAsInt();
            if (o.has("w")) customW = o.get("w").getAsInt();
            if (o.has("h")) customH = o.get("h").getAsInt();
            if (o.has("category")) selectedCat = Category.valueOf(o.get("category").getAsString());
            if (o.has("view")) view = o.get("view").getAsInt();
            if (o.has("favorites")) for (var e : o.getAsJsonArray("favorites")) FAVORITES.add(e.getAsString());
        } catch (Exception ignored) {}
    }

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

    private static boolean updatePopupShown;

    @Override
    public void tick() {
        super.tick();
        // Show the update popup by itself once per session, the first time the menu is open with an update out.
        if (!updatePopupShown && UpdateChecker.updateAvailable() && dev.basehunter.util.Updater.stage() == dev.basehunter.util.Updater.Stage.Idle) {
            updatePopupShown = true;
            minecraft.gui.setScreen(new UpdateScreen(this));
        }
    }

    private void layout() {
        ww = customW > 0 ? customW : Math.max(360, Math.min(600, width - 60));
        wh = customH > 0 ? customH : Math.max(210, Math.min(330, height - 50));
        ww = Math.max(320, Math.min(width - 8, ww));
        wh = Math.max(180, Math.min(height - 8, wh));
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
        if (dev.basehunter.modules.misc.MenuSettings.blurOn()) g.blurBeforeThisStratum();
        g.fillGradient(0, 0, width, height, 0x38000000, 0x80000000);
    }

    // ---------- animation helpers ----------

    private float dt;

    private float anim(Object key, boolean on, float speed) {
        float v = anims.getOrDefault(key, on ? 1f : 0f);
        float target = on ? 1f : 0f;
        v += (target - v) * Math.min(1f, dt * speed * dev.basehunter.modules.misc.MenuSettings.speed());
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
            // Then modules with a matching setting, e.g. "range" or "color".
            for (Module m : Modules.get().getAll()) {
                if (out.contains(m)) continue;
                for (Setting<?> s : m.settings.all()) if (s.title.toLowerCase().contains(search) || s.name.contains(search)) { out.add(m); break; }
            }
            out.sort(Comparator.comparingInt((Module m) -> m.title.toLowerCase().startsWith(search) ? 0 : m.title.toLowerCase().contains(search) ? 1 : 2));
        } else if (view == 1) {
            for (Module m : Modules.get().getAll()) if (FAVORITES.contains(m.name)) out.add(m);
        } else if (view == 2) {
            out.addAll(Modules.get().getActive());
        } else if (view == 3) {
            for (Module m : Modules.get().getAll()) if (m.keybind > 0) out.add(m);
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
            case World -> "▦";
            case Hud -> "▣";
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
        int alphaIn = (int) (ease * 255);
        Theme.shadow(g, wx, wy, wx + ww, wy + wh);
        Theme.rrect(g, wx, wy, wx + ww, wy + wh, 8, Theme.alpha((dev.basehunter.modules.misc.MenuSettings.windowAlpha() << 24) | (Theme.WINDOW & 0xFFFFFF), ease));
        Theme.rborder(g, wx, wy, wx + ww, wy + wh, 8, 0x26FFFFFF);
        // sidebar + top bar tint
        Theme.rrect(g, wx + 4, wy + TOP + 2, wx + SIDE - 2, wy + wh - 4, 6, 0x0CFFFFFF);
        g.fill(setX, wy + TOP + 6, setX + 1, wy + wh - 6, 0x14FFFFFF);
        g.fillGradient(wx + 8, wy + 1, wx + ww - 8, wy + TOP, 0x18FFFFFF, 0x00FFFFFF);
        g.fill(wx + 8, wy + TOP, wx + ww - 8, wy + TOP + 1, 0x1AFFFFFF);
        g.fill(wx + 8, wy + 1, wx + ww - 8, wy + 2, 0x30FFFFFF);
        // resize grip
        boolean gh = hover(mx, my, wx + ww - 10, wy + wh - 10, 10, 10) || resizingWin;
        for (int i = 0; i < 3; i++) g.fill(wx + ww - 5 - i * 3, wy + wh - 5, wx + ww - 4 - i * 3, wy + wh - 4, gh ? 0xCCFFFFFF : 0x40FFFFFF);
        for (int i = 1; i < 3; i++) g.fill(wx + ww - 5, wy + wh - 5 - i * 3, wx + ww - 4, wy + wh - 4 - i * 3, gh ? 0xCCFFFFFF : 0x40FFFFFF);
        if (alphaIn < 0) return;

        drawTopBar(g, mx, my);
        drawSidebar(g, mx, my);
        drawList(g, mx, my);
        drawSettings(g, mx, my);

        if (tooltip != null && !tooltip.isEmpty()) drawTooltip(g, tooltip, mx, my);
    }

    private void drawTopBar(GuiGraphicsExtractor g, int mx, int my) {
        // logo
        int lx = wx + 9, ly = wy + 9;
        Theme.rrect(g, lx, ly - 3, lx + 14, ly + 11, 4, acc());
        g.text(font, "B", lx + 4, ly, onAcc(), false);
        g.text(font, "BASE HUNTER", lx + 20, ly, Theme.TEXT, true);
        String ver = "v" + UpdateChecker.currentVersion();
        logoEnd = lx + 22 + font.width("BASE HUNTER");
        int sw0 = Math.min(150, ww / 3), sx0 = wx + ww - sw0 - 8, hb0 = sx0 - (font.width("Edit HUD") + 14) - 6;
        if (logoEnd + font.width(ver) + 6 < hb0) { g.text(font, ver, logoEnd, ly, Theme.TEXT_FAINT, false); logoEnd += font.width(ver) + 2; }

        // search box
        int sw = Math.min(150, ww / 3), sx = wx + ww - sw - 8, sy = wy + 6;
        boolean active = !search.isEmpty();
        float a = anim("search", active || hover(mx, my, sx, sy, sw, 14), 12);
        Theme.pill(g, sx, sy, sx + sw, sy + 14, lerpColor(0x14FFFFFF, 0x24FFFFFF, a));
        Theme.rborder(g, sx, sy, sx + sw, sy + 14, 7, lerpColor(0x1AFFFFFF, 0x80FFFFFF, a));
        String q = active ? search + ((System.currentTimeMillis() / 500 % 2 == 0) ? "_" : "") : "Type to search...";
        g.text(font, "⌕", sx + 4, sy + 3, Theme.TEXT_FAINT, false);
        g.text(font, trim(q, sw - 18), sx + 14, sy + 3, active ? Theme.TEXT : Theme.TEXT_FAINT, false);

        // Edit HUD button
        String hl = "Edit HUD";
        hudBtnW = font.width(hl) + 14;
        hudBtnX = sx - hudBtnW - 6;
        boolean hh = hover(mx, my, hudBtnX, sy, hudBtnW, 14);
        float ha = anim("hudbtn", hh, 16);
        Theme.pill(g, hudBtnX, sy, hudBtnX + hudBtnW, sy + 14, lerpColor(0x24FFFFFF, acc(), ha));
        g.text(font, hl, hudBtnX + 7, sy + 3, lerpColor(Theme.TEXT, onAcc(), ha), false);
        if (hh) tooltip = "Drag, resize and turn on HUD elements";

        // update pill
        String upd = UpdateChecker.statusShort();
        if (upd != null && hudBtnX - font.width(upd) - 16 > logoEnd + 4) {
            int uw = font.width(upd) + 10, ux = hudBtnX - uw - 6;
            boolean h = hover(mx, my, ux, sy, uw, 14);
            boolean avail = UpdateChecker.updateAvailable() || dev.basehunter.util.Updater.stage() == dev.basehunter.util.Updater.Stage.Ready;
            Theme.round(g, ux, sy, ux + uw, sy + 14, avail ? (h ? 0xFFFFFFFF : 0xE6F2F2F2) : 0x30FFFFFF);
            g.text(font, upd, ux + 5, sy + 3, avail ? 0xFF0A0A0C : Theme.TEXT_DIM, false);
            if (h) tooltip = avail ? "Click to update" : "Base Hunter checks GitHub for new versions when you open this menu";
        }
    }

    private int sideEntry(GuiGraphicsExtractor g, int mx, int my, int y, String key, String icon, String label, boolean sel, int count) {
        int eh = Math.min(16, sideStep - 1), ty = y + (eh - 8) / 2;
        boolean h = hover(mx, my, wx + 7, y, SIDE - 12, eh);
        float s = anim("side" + key, sel, 14), hv = anim("sideh" + key, h, 18);
        if (s > 0.01f) { Theme.glow(g, wx + 7, y, wx + SIDE - 5, y + eh, s); Theme.rrect(g, wx + 7, y, wx + SIDE - 5, y + eh, 5, alpha(acc(), s)); }
        if (hv > 0.01f && !sel) Theme.rrect(g, wx + 7, y, wx + SIDE - 5, y + eh, 5, alpha(0x18FFFFFF, hv));
        int col = lerpColor(h ? Theme.TEXT : Theme.TEXT_DIM, onAcc(), s);
        g.text(font, icon, wx + 12, ty, col, false);
        String n = count > 0 ? String.valueOf(count) : "";
        g.text(font, trim(label, SIDE - 34 - font.width(n)), wx + 23, ty, col, false);
        if (count > 0) g.text(font, n, wx + SIDE - 10 - font.width(n), ty, lerpColor(Theme.TEXT_FAINT, 0xFF555555, s), false);
        return y + sideStep;
    }

    /** Sidebar rows: {kind (0 header, 1 favourites, 2 enabled, 3 category), y, category ordinal}. Shrinks to fit small windows. */
    private List<int[]> sideLayout() {
        List<Category> cats = shown();
        int entries = cats.size() + 2 + (FAVORITES.isEmpty() ? 0 : 1);
        int avail = wh - TOP - 10;
        boolean headers = avail >= entries * 18 + 30 + 14;
        boolean footer = avail >= entries * 18 + (headers ? 30 : 0) + 14;
        int step = Math.max(12, Math.min(18, (avail - (headers ? 30 : 0) - (footer ? 14 : 0)) / entries));
        sideStep = step;
        sideFooter = footer;
        List<int[]> out = new ArrayList<>();
        int y = wy + TOP + 8;
        if (headers) { out.add(new int[]{0, y, 0}); y += 12; }
        if (!FAVORITES.isEmpty()) { out.add(new int[]{1, y, 0}); y += step; }
        out.add(new int[]{2, y, 0}); y += step;
        out.add(new int[]{4, y, 0}); y += step;
        if (headers) { y += 3; out.add(new int[]{0, y, 1}); y += 12; }
        for (Category c : cats) { out.add(new int[]{3, y, c.ordinal()}); y += step; }
        return out;
    }

    private int sideStep = 18;
    private boolean sideFooter = true;

    private void drawSidebar(GuiGraphicsExtractor g, int mx, int my) {
        for (int[] e : sideLayout()) {
            int y = e[1];
            switch (e[0]) {
                case 0 -> g.text(font, e[2] == 0 ? "LIBRARY" : "CATEGORIES", wx + 12, y, Theme.TEXT_FAINT, false);
                case 1 -> sideEntry(g, mx, my, y, "fav", "★", "Favorites", search.isEmpty() && view == 1, FAVORITES.size());
                case 2 -> sideEntry(g, mx, my, y, "on", "●", "Enabled", search.isEmpty() && view == 2, Modules.get().getActive().size());
                case 4 -> {
                    int bound = 0;
                    for (Module m : Modules.get().getAll()) if (m.keybind > 0) bound++;
                    sideEntry(g, mx, my, y, "keys", "⌨", "Keybinds", search.isEmpty() && view == 3, bound);
                }
                default -> {
                    Category c = Category.values()[e[2]];
                    int on = 0;
                    for (Module m : Modules.get().getGroup(c)) if (m.isActive()) on++;
                    sideEntry(g, mx, my, y, c.name(), icon(c), c.title, search.isEmpty() && view == 0 && c == selectedCat, on);
                }
            }
        }
        if (sideFooter) {
            int active = 0, total = 0;
            for (Module m : Modules.get().getAll()) { total++; if (m.isActive()) active++; }
            g.text(font, active + " / " + total + " on", wx + 12, wy + wh - 16, Theme.TEXT_FAINT, false);
        }
    }

    private int listTop() { return wy + TOP + 4; }
    private int listBottom() { return wy + wh - 4; }

    private void drawList(GuiGraphicsExtractor g, int mx, int my) {
        int x = wx + SIDE + 1, top = listTop(), bottom = listBottom();
        List<Module> mods = listed();
        int header = 16;
        String title = !search.isEmpty() ? "SEARCH · " + mods.size() + " RESULT" + (mods.size() == 1 ? "" : "S")
            : view == 1 ? "FAVORITES" : view == 2 ? "ENABLED · " + mods.size() : view == 3 ? "KEYBINDS · " + mods.size() : selectedCat.title.toUpperCase();
        g.text(font, title, x + PAD + 2, top + 4, Theme.TEXT_FAINT, false);
        int contentH = mods.size() * (CARD + 3);
        int viewH = bottom - top - header;
        listScrollTarget = Math.max(0, Math.min(listScrollTarget, Math.max(0, contentH - viewH)));
        g.enableScissor(x, top + header, x + listW - 1, bottom);
        String viewKey = search + "|" + view + "|" + selectedCat;
        if (!viewKey.equals(lastViewKey)) { lastViewKey = viewKey; viewChangedAt = System.currentTimeMillis(); }
        float va = Math.min(1f, (System.currentTimeMillis() - viewChangedAt) / 180f);
        va = 1 - (1 - va) * (1 - va);
        int y = top + header - Math.round(listScroll) + Math.round((1 - va) * 8);
        int i = 0;
        for (Module m : mods) {
            float stagger = Math.max(0, Math.min(1, va * 1.6f - i * 0.06f));
            if (y + CARD > top + header && y < bottom) {
                g.pose().pushMatrix();
                g.pose().translate((1 - stagger) * 10, 0);
                drawCard(g, m, x + PAD, y, listW - PAD * 2 - 1, mx, my, my >= top + header && my < bottom);
                g.pose().popMatrix();
            }
            y += CARD + 3;
            i++;
        }
        g.disableScissor();
        if (mods.isEmpty()) g.text(font, !search.isEmpty() ? "Nothing found" : view == 2 ? "Nothing is on" : view == 3 ? "No keybinds yet" : "Nothing here", x + PAD + 2, top + header + 6, Theme.TEXT_FAINT, false);
        drawScrollbar(g, x + listW - 4, top + header, viewH, contentH, listScroll);
    }

    private void drawCard(GuiGraphicsExtractor g, Module m, int x, int y, int w, int mx, int my, boolean inView) {
        boolean h = inView && hover(mx, my, x, y, w, CARD);
        boolean sel = m == selected;
        float on = anim(m, m.isActive(), 14), hv = anim("h" + m.name, h, 18), sv = anim("s" + m.name, sel, 14);
        int bg = lerpColor(0x10FFFFFF, 0x24FFFFFF, Math.max(hv * 0.7f, sv));
        if (sv > 0.01f) Theme.glow(g, x, y, x + w, y + CARD, sv);
        Theme.rrect(g, x, y, x + w, y + CARD, 6, bg);
        if (sv > 0.01f) Theme.rborder(g, x, y, x + w, y + CARD, 6, alpha(0x90FFFFFF, sv));
        // active accent
        if (on > 0.01f) Theme.pill(g, x + 2, y + 6, x + 4, y + CARD - 6, alpha(0xFFFFFFFF, on));
        if (FAVORITES.contains(m.name)) g.text(font, "★", x + w - 34 - (m.keybind > 0 ? font.width(shortKey(m.keybind)) + 10 : 0), y + 4, 0xFFD8D8D8, false);

        int textX = x + 8;
        int switchX = x + w - 24;
        String key = m.keybind > 0 ? shortKey(m.keybind) : null;
        int keyW = key != null ? font.width(key) + 6 : 0;
        g.text(font, trim(m.title, switchX - textX - keyW - 6), textX, y + 4, lerpColor(Theme.TEXT_DIM, Theme.TEXT, Math.max(on, hv)), on > 0.5f);
        if (m.description != null && dev.basehunter.modules.misc.MenuSettings.showDescriptions()) g.text(font, trim(m.description, switchX - textX - 4), textX, y + 15, Theme.TEXT_FAINT, false);
        if (key != null) {
            int kx = switchX - keyW - 4;
            Theme.rrect(g, kx, y + 3, kx + keyW, y + 13, 3, 0x24FFFFFF);
            g.text(font, key, kx + 3, y + 4, Theme.TEXT_FAINT, false);
        }
        drawSwitch(g, switchX, y + 9, on);
        if (h) tooltip = null;
    }

    private void drawSwitch(GuiGraphicsExtractor g, int x, int y, float on) {
        Theme.pill(g, x, y, x + 18, y + 10, lerpColor(0x30FFFFFF, acc(), on));
        int kx = x + 1 + Math.round(on * 8);
        Theme.pill(g, kx, y + 1, kx + 8, y + 9, lerpColor(0xFFBDBDBD, onAcc(), on));
    }

    private void drawScrollbar(GuiGraphicsExtractor g, int x, int y, int viewH, int contentH, float scroll) {
        if (contentH <= viewH) return;
        int barH = Math.max(14, viewH * viewH / contentH);
        int by = y + (int) ((viewH - barH) * (scroll / (contentH - viewH)));
        Theme.pill(g, x, by, x + 2, by + barH, 0x50FFFFFF);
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
        if (!(m instanceof dev.basehunter.hud.HudElement)) rows.add(listRow(m));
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
                Theme.round(g, vx, y + 1, vx + vw, y + SROW - 1, binding == m ? acc() : 0x24FFFFFF);
                g.text(font, v, vx + 4, y + 3, binding == m ? onAcc() : Theme.TEXT, false);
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

    private Row listRow(Module m) {
        return new Row() {
            public int height() { return SROW; }
            public void draw(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
                rowBg(g, x, y, SROW, mx, my, "listrow");
                g.text(font, "Show in module list", x + 10, y + 3, Theme.TEXT_DIM, false);
                drawSwitch(g, x + rw() - 22, y + 1, anim("lst" + m.name, m.showInArrayList, 16));
            }
            public void click(int x, int y, int mx, int my, int b) { m.showInArrayList = !m.showInArrayList; Config.markDirty(); }
            public String tip() { return "Whether this module appears in the HUD's module list while it's on."; }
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
            if (i == sel) Theme.round(g, x, y, x + w, y + SROW - 2, acc());
            g.text(font, opts[i], x + 4, y + 2, i == sel ? onAcc() : Theme.TEXT_DIM, false);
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

    private static int acc() { return dev.basehunter.modules.misc.MenuSettings.accentColor(); }
    private static int onAcc() { return dev.basehunter.modules.misc.MenuSettings.onAccent(); }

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
            public String tip() {
                if (s instanceof StringSetting) return (s.description.isEmpty() ? "" : s.description + " ") + "Click to type, Enter to finish, right click resets.";
                if (s instanceof KeybindSetting) return (s.description.isEmpty() ? "" : s.description + " ") + "Click then press a key. Right click clears.";
                return s.description;
            }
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
    private static int channelColor(int ch) { return switch (ch) { case 0 -> 0xE0E0E0E0; case 1 -> 0xE0B0B0B0; case 2 -> 0xE0808080; default -> 0xE0D0D0D0; }; }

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
            case StringSetting ss -> {
                boolean ed = editing == ss;
                String v = ed ? ss.get() + ((System.currentTimeMillis() / 500 % 2 == 0) ? "_" : "") : ss.get();
                int bw = Math.min(rw() / 2, Math.max(40, font.width(v) + 10)), bx = r - bw;
                g.text(font, trim(s.title, bx - tx - 4), tx, ty, Theme.TEXT_DIM, false);
                Theme.rrect(g, bx, y + 1, r, y + SROW - 1, 3, ed ? 0x40FFFFFF : 0x20FFFFFF);
                if (ed) Theme.rborder(g, bx, y + 1, r, y + SROW - 1, 3, 0x90FFFFFF);
                g.text(font, trim(v, bw - 6), bx + 4, ty, Theme.TEXT, false);
            }
            case KeybindSetting ks -> {
                boolean b = bindingSetting == ks;
                String v = b ? "press a key..." : Keys.name(ks.get());
                int vw = font.width(v) + 8, vx = r - vw;
                g.text(font, trim(s.title, vx - tx - 4), tx, ty, Theme.TEXT_DIM, false);
                Theme.rrect(g, vx, y + 1, r, y + SROW - 1, 3, b ? acc() : 0x24FFFFFF);
                g.text(font, v, vx + 4, ty, b ? onAcc() : Theme.TEXT, false);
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
        if (fx - sx >= 3) Theme.round(g, sx, ty, fx, ty + 3, acc());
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
            case StringSetting ss -> { if (b == 1) ss.reset(); else editing = editing == ss ? null : ss; }
            case KeybindSetting ks -> { if (b == 1) ks.set(-1); else bindingSetting = ks; }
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
        if (bindingSetting != null && b >= 1) {
            bindingSetting.set(Keys.MOUSE + b);
            bindingSetting = null;
            Config.markDirty();
            return true;
        }
        if (editing != null) editing = null;
        if (binding != null && b >= 1) {
            binding.keybind = Keys.MOUSE + b;
            binding.info("Bound to (highlight)%s", Keys.name(binding.keybind));
            binding = null;
            Config.markDirty();
            return true;
        }
        if (!hover(mx, my, wx, wy, ww, wh)) return super.mouseClicked(e, doubleClick);
        if (b == 0 && hover(mx, my, wx + ww - 10, wy + wh - 10, 10, 10)) {
            resizingWin = true;
            resizeStartW = ww; resizeStartH = wh; resizeMx = mx; resizeMy = my;
            return true;
        }

        // top bar: update pill, search, drag
        if (my < wy + TOP) {
            int sw = Math.min(150, ww / 3), sx = wx + ww - sw - 8;
            if (hudBtnX >= 0 && hover(mx, my, hudBtnX, wy + 6, hudBtnW, 14)) {
                Config.save();
                minecraft.gui.setScreen(new dev.basehunter.hud.HudEditorScreen(this));
                return true;
            }
            String upd = UpdateChecker.statusShort();
            if (upd != null && (UpdateChecker.updateAvailable() || dev.basehunter.util.Updater.stage() == dev.basehunter.util.Updater.Stage.Ready)) {
                int uw = font.width(upd) + 10, ux = hudBtnX - uw - 6;
                if (hover(mx, my, ux, wy + 6, uw, 14)) { minecraft.gui.setScreen(new UpdateScreen(this)); return true; }
            }
            if (hover(mx, my, sx, wy + 6, sw, 14)) { if (b == 1) search = ""; return true; }
            if (b == 0) { draggingWin = true; dragDx = mx - winDX; dragDy = my - winDY; }
            return true;
        }

        // sidebar
        if (mx < wx + SIDE) {
            for (int[] en : sideLayout()) {
                if (en[0] == 0 || !hover(mx, my, wx + 7, en[1], SIDE - 12, Math.min(16, sideStep - 1))) continue;
                view = en[0] == 1 ? 1 : en[0] == 2 ? 2 : en[0] == 4 ? 3 : 0;
                if (en[0] == 3) selectedCat = Category.values()[en[2]];
                dev.basehunter.modules.misc.MenuSettings.click(1.0f);
                search = "";
                listScrollTarget = listScroll = 0;
                return true;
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
                    if (b == 2) {
                        if (!FAVORITES.remove(m.name)) FAVORITES.add(m.name);
                        if (FAVORITES.isEmpty() && view == 1) view = 0;
                        Config.markDirty();
                        return true;
                    }
                    if (selected != m) { selected = m; setScrollTarget = setScroll = 0; }
                    if (b == 0) { m.toggle(); dev.basehunter.modules.misc.MenuSettings.click(m.isActive() ? 1.2f : 0.9f); }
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
        if (resizingWin) {
            customW = Math.max(320, resizeStartW + (int) e.x() - resizeMx);
            customH = Math.max(180, resizeStartH + (int) e.y() - resizeMy);
            Config.markDirty();
            return true;
        }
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
        resizingWin = false;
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
        if (bindingSetting != null) {
            bindingSetting.set(key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE ? -1 : key);
            bindingSetting = null;
            Config.markDirty();
            return true;
        }
        if (editing != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { editing = null; Config.markDirty(); return true; }
            if (key == GLFW.GLFW_KEY_BACKSPACE) { String v = editing.get(); if (!v.isEmpty()) editing.set(v.substring(0, v.length() - 1)); return true; }
            return true;
        }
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
        if (binding != null || bindingSetting != null) return true;
        if (editing != null) { editing.set(editing.get() + e.codepointAsString()); Config.markDirty(); return true; }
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
