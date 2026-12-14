package dev.basehunter.gui;

import dev.basehunter.util.UpdateChecker;
import dev.basehunter.util.Updater;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** One-click update popup: shows what's new, downloads it, and tells you to restart. */
public class UpdateScreen extends Screen {
    private final Screen parent;
    private final long opened = System.currentTimeMillis();
    private final List<int[]> buttons = new ArrayList<>(); // x, y, w, h, id

    public UpdateScreen(Screen parent) { super(Component.literal("Update Base Hunter")); this.parent = parent; }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float d) {
        float a = Math.min(1, (System.currentTimeMillis() - opened) / 180f);
        g.fill(0, 0, width, height, (int) (0xB0 * a) << 24);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        buttons.clear();
        float a = Math.min(1, (System.currentTimeMillis() - opened) / 180f);
        float ease = 1 - (1 - a) * (1 - a) * (1 - a);
        int w = Math.min(300, width - 40), h = 150;
        int x = (width - w) / 2, y = (height - h) / 2 + Math.round((1 - ease) * 14);
        Theme.shadow(g, x, y, x + w, y + h);
        Theme.rrect(g, x, y, x + w, y + h, 10, 0xF2060607);
        Theme.rborder(g, x, y, x + w, y + h, 10, 0x30FFFFFF);

        Updater.Stage st = Updater.stage();
        String cur = UpdateChecker.currentVersion(), next = UpdateChecker.latest();
        int ty = y + 14;
        String title = switch (st) {
            case Downloading -> "Downloading...";
            case Ready -> "Update ready";
            case Failed -> "Update didn't work";
            default -> UpdateChecker.updateAvailable() ? "Update available" : "You're up to date";
        };
        g.text(font, title, x + 16, ty, Theme.TEXT, false);
        String ver = next == null ? "v" + cur : "v" + cur + "  →  v" + next;
        g.text(font, ver, x + w - 16 - font.width(ver), ty, Theme.TEXT_DIM, false);
        ty += 18;
        g.fill(x + 16, ty - 5, x + w - 16, ty - 4, 0x20FFFFFF);

        List<String> lines = new ArrayList<>();
        switch (st) {
            case Downloading -> lines.add("Getting Base Hunter v" + next + " from GitHub.");
            case Ready -> {
                lines.add("Done! Now just restart Minecraft:");
                lines.add("1. Close the game (button below).");
                lines.add("2. Open it again from your launcher.");
                lines.add("Your settings, HUD and waypoints are kept.");
            }
            case Failed -> { lines.addAll(wrap(Updater.error(), w - 32)); lines.add("You can still get it from the download page."); }
            default -> {
                if (UpdateChecker.updateAvailable()) {
                    lines.add("Press Update and Base Hunter installs itself.");
                    lines.add("Then restart Minecraft. That's it.");
                    String notes = firstNotes();
                    if (!notes.isEmpty()) { lines.add(""); lines.addAll(wrap("What's new: " + notes, w - 32)); }
                } else lines.add("Nothing to update. You have the newest version.");
            }
        }
        for (int i = 0; i < Math.min(lines.size(), 6); i++) g.text(font, lines.get(i), x + 16, ty + i * 11, i == 0 ? Theme.TEXT : Theme.TEXT_DIM, false);

        if (st == Updater.Stage.Downloading) {
            int by = y + h - 46, bw = w - 32;
            Theme.pill(g, x + 16, by, x + 16 + bw, by + 6, 0x30FFFFFF);
            int fw = Math.max(6, Math.round(bw * Updater.progress()));
            Theme.pill(g, x + 16, by, x + 16 + fw, by + 6, 0xFFF4F4F5);
            String pct = Math.round(Updater.progress() * 100) + "%";
            g.text(font, pct, x + w - 16 - font.width(pct), by + 10, Theme.TEXT_DIM, false);
        }

        // buttons, right to left
        int by = y + h - 28, bx = x + w - 16;
        switch (st) {
            case Downloading -> {}
            case Ready -> { bx = button(g, mx, my, bx, by, "Close Minecraft", 1, true); button(g, mx, my, bx, by, "Later", 0, false); }
            case Failed -> { bx = button(g, mx, my, bx, by, "Download page", 3, true); bx = button(g, mx, my, bx, by, "Try again", 2, false); button(g, mx, my, bx, by, "Close", 0, false); }
            default -> {
                if (UpdateChecker.updateAvailable()) {
                    bx = button(g, mx, my, bx, by, Updater.canInstall() ? "Update" : "Download page", Updater.canInstall() ? 2 : 3, true);
                    button(g, mx, my, bx, by, "Later", 0, false);
                } else button(g, mx, my, bx, by, "Close", 0, true);
            }
        }
    }

    /** Draws a button ending at right edge bx; returns the next right edge. */
    private int button(GuiGraphicsExtractor g, int mx, int my, int bx, int by, String label, int id, boolean primary) {
        int bw = font.width(label) + 22, x1 = bx - bw;
        boolean h = mx >= x1 && mx < bx && my >= by && my < by + 18;
        if (primary && h) Theme.glow(g, x1, by, bx, by + 18, 1f);
        Theme.pill(g, x1, by, bx, by + 18, primary ? (h ? 0xFFFFFFFF : 0xF0F4F4F5) : (h ? 0x40FFFFFF : 0x24FFFFFF));
        g.text(font, label, x1 + 11, by + 5, primary ? Theme.ON_FOCUS : Theme.TEXT, false);
        buttons.add(new int[]{x1, by, bw, 18, id});
        return x1 - 6;
    }

    private String firstNotes() {
        for (String l : UpdateChecker.notes().split("\\R")) {
            String t = l.replaceAll("^[#*\\-\\s]+", "").trim();
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    private List<String> wrap(String s, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            if (line.length() > 0 && font.width(line + " " + word) > max) { out.add(line.toString()); line.setLength(0); }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean dbl) {
        for (int[] b : buttons) {
            if (e.x() < b[0] || e.x() >= b[0] + b[2] || e.y() < b[1] || e.y() >= b[1] + b[3]) continue;
            dev.basehunter.modules.misc.MenuSettings.click(1f);
            switch (b[4]) {
                case 0 -> onClose();
                case 1 -> minecraft.stop();
                case 2 -> Updater.start();
                case 3 -> UpdateChecker.openDownloadPage();
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (e.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        return super.keyPressed(e);
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }
}
