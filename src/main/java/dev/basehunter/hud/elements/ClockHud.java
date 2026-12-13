package dev.basehunter.hud.elements;

import dev.basehunter.settings.*;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class ClockHud extends TextElement {
    private final Setting<Boolean> twelve = settings.getDefaultGroup().add(new BoolSetting.Builder().name("12-hour").defaultValue(false).build());
    private final Setting<Boolean> gameTime = settings.getDefaultGroup().add(new BoolSetting.Builder().name("game-time").description("Also show the in-game day and time.").defaultValue(true).build());
    public ClockHud() { super("clock", "Real time and in-game time.", 1, 0.92, false); }
    @Override protected String label() { return "Time"; }
    @Override protected String value() {
        String real = LocalTime.now().format(DateTimeFormatter.ofPattern(twelve.get() ? "h:mm a" : "HH:mm"));
        if (!gameTime.get()) return real;
        long t = mc.level.getOverworldClockTime();
        long day = t / 24000, tod = (t + 6000) % 24000;
        int hh = (int) (tod / 1000), mm = (int) (tod % 1000 * 60 / 1000);
        return real + " §8| §7Day " + day + " §f" + String.format("%02d:%02d", hh, mm);
    }
}
