package dev.basehunter.hud.elements;

import dev.basehunter.hud.HudElement;
import dev.basehunter.settings.*;
import dev.basehunter.util.UpdateChecker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class Watermark extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<String> titleText = sg.add(new StringSetting.Builder().name("text").defaultValue("BASE HUNTER").build());
    private final Setting<Boolean> version = sg.add(new BoolSetting.Builder().name("version").defaultValue(true).build());
    private final Setting<Boolean> fps = sg.add(new BoolSetting.Builder().name("fps").defaultValue(true).build());
    private final Setting<Boolean> server = sg.add(new BoolSetting.Builder().name("server").defaultValue(false).build());
    private final Setting<Boolean> time = sg.add(new BoolSetting.Builder().name("time").defaultValue(false).build());

    public Watermark() { super("watermark", "Client logo with optional version, FPS, server and time.", 0, 0, true); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        StringBuilder extra = new StringBuilder();
        if (version.get()) extra.append(" v").append(UpdateChecker.currentVersion());
        if (fps.get()) extra.append("  ").append(mc.getFps()).append(" fps");
        if (server.get()) extra.append("  ").append(mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "singleplayer");
        if (time.get()) extra.append("  ").append(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
        String t = titleText.get();
        int logo = 12;
        size(logo + 6 + tw(t) + tw(extra.toString()) + 8, lh() + 7);
        panel(g, 0, 0, w, h);
        dev.basehunter.gui.Theme.rrect(g, 3, 3, 3 + logo - 1, h - 3, 3, accent());
        g.text(font(), "B", 3 + (logo - 1 - tw("B")) / 2 + 1, 4 + 0, 0xFF09090B, false);
        text(g, t, logo + 6, 4, 0xFFF4F4F5);
        text(g, extra.toString(), logo + 6 + tw(t), 4, 0xFF8A8A90);
        return true;
    }
}
