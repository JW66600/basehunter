package dev.basehunter.gui;

import dev.basehunter.module.Config;
import dev.basehunter.settings.BlockListSetting;
import dev.basehunter.settings.EntityTypeListSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.StringListSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Edits block / entity / string list settings. Type to search or to write a new entry. */
public class ListEditScreen extends Screen {
    private final Screen parent;
    private final Setting<?> setting;
    private String input = "";
    private int scroll;

    private record Entry(String label, Object value, boolean selected) {}

    public ListEditScreen(Screen parent, Setting<?> setting) {
        super(Component.literal(setting.title));
        this.parent = parent;
        this.setting = setting;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        Config.markDirty();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        if (minecraft.level == null) { super.extractBackground(g, mx, my, delta); return; }
        g.blurBeforeThisStratum();
        g.fillGradient(0, 0, width, height, 0x40000000, 0x80000000);
    }

    private List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        String q = input.toLowerCase();
        switch (setting) {
            case BlockListSetting bl -> {
                for (Block b : bl.get()) out.add(new Entry(BlockListSetting.id(b), b, true));
                for (Block b : BuiltInRegistries.BLOCK) {
                    String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
                    if (bl.get().contains(b) || (!q.isEmpty() && !id.contains(q))) continue;
                    out.add(new Entry(id, b, false));
                }
            }
            case EntityTypeListSetting el -> {
                for (EntityType<?> t : el.get()) out.add(new Entry(BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath(), t, true));
                for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                    String id = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
                    if (el.get().contains(t) || (!q.isEmpty() && !id.contains(q))) continue;
                    out.add(new Entry(id, t, false));
                }
            }
            case StringListSetting sl -> {
                for (String s : sl.get()) out.add(new Entry(s, s, true));
            }
            default -> {}
        }
        return out;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        int x = width / 2 - 120, w = 240;
        List<Entry> list = entries();
        int top = 44, rowH = 12;
        int maxRows = (height - top - 10) / rowH;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - maxRows)));
        int shown = Math.min(maxRows, Math.max(0, list.size() - scroll));
        Theme.glass(g, x - 6, 4, x + w + 6, top + shown * rowH + 6);
        g.text(font, setting.title.toUpperCase() + "\u00a78  \u2502  \u00a77click to add / remove, Esc to go back", x, 10, Theme.TEXT, true);
        String prompt = setting instanceof StringListSetting ? "New entry (Enter to add)  " : "Search  ";
        Theme.round(g, x, 24, x + w, 38, 0x50000000);
        Theme.border(g, x, 24, x + w, 38, 0x30FFFFFF);
        g.text(font, "\u00a77" + prompt + "\u00a7f" + input + "_", x + 5, 27, Theme.TEXT, false);
        for (int i = 0; i < shown; i++) {
            Entry e = list.get(i + scroll);
            int y = top + i * rowH;
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + rowH;
            if (e.selected()) {
                g.fillGradient(x, y, x + w, y + rowH - 1, Theme.ROW_ON_TOP, Theme.ROW_ON_BOTTOM);
                g.fill(x, y + 2, x + 1, y + rowH - 3, Theme.ACCENT);
            }
            if (hover) g.fill(x, y, x + w, y + rowH - 1, Theme.ROW_HOVER);
            g.text(font, (e.selected() ? "\u2714 " : "   ") + e.label(), x + 5, y + 2, e.selected() ? Theme.TEXT : Theme.TEXT_DIM, false);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean mouseClicked(MouseButtonEvent ev, boolean dbl) {
        int x = width / 2 - 120, w = 240, top = 44, rowH = 12;
        if (ev.x() < x || ev.x() >= x + w || ev.y() < top) return super.mouseClicked(ev, dbl);
        int idx = (int) ((ev.y() - top) / rowH) + scroll;
        List<Entry> list = entries();
        if (idx < 0 || idx >= list.size()) return true;
        Entry e = list.get(idx);
        switch (setting) {
            case BlockListSetting bl -> { if (e.selected()) bl.get().remove((Block) e.value()); else bl.get().add((Block) e.value()); bl.changed(); }
            case EntityTypeListSetting el -> { if (e.selected()) el.get().remove((EntityType<?>) e.value()); else el.get().add((EntityType<?>) e.value()); el.changed(); }
            case StringListSetting sl -> { sl.get().remove((String) e.value()); sl.changed(); }
            default -> {}
        }
        Config.markDirty();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= (int) (v * 3);
        if (scroll < 0) scroll = 0;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == GLFW.GLFW_KEY_BACKSPACE && !input.isEmpty()) {
            input = input.substring(0, input.length() - 1);
            return true;
        }
        if ((e.key() == GLFW.GLFW_KEY_ENTER || e.key() == GLFW.GLFW_KEY_KP_ENTER) && setting instanceof StringListSetting sl && !input.isBlank()) {
            sl.get().add(input.trim());
            sl.changed();
            input = "";
            Config.markDirty();
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        input += e.codepointAsString();
        scroll = 0;
        return true;
    }
}
