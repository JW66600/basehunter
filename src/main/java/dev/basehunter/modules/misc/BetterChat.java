package dev.basehunter.modules.misc;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.IntSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;

/** Timestamps on chat messages and a spam filter that hides repeated messages. */
public class BetterChat extends Module {
    public static BetterChat INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> timestamps = sg.add(new BoolSetting.Builder().name("timestamps").defaultValue(true).build());
    private final Setting<Boolean> twelveHour = sg.add(new BoolSetting.Builder().name("12-hour").defaultValue(false).visible(timestamps::get).build());
    private final Setting<Boolean> antiSpam = sg.add(new BoolSetting.Builder().name("anti-spam").description("Hide a message if the same one was shown recently.").defaultValue(true).build());
    private final Setting<Integer> spamSeconds = sg.add(new IntSetting.Builder().name("spam-window-seconds").defaultValue(15).range(1, 120).visible(antiSpam::get).build());

    private record Seen(String text, long at) {}
    private final ArrayDeque<Seen> recent = new ArrayDeque<>();

    public BetterChat() {
        super(Category.Misc, "better-chat", "Chat timestamps and a spam filter.");
        INSTANCE = this;
    }

    public static boolean on() { return INSTANCE != null && INSTANCE.isActive(); }

    /** True if this message should be dropped. */
    public boolean spam(Component msg) {
        if (!antiSpam.get()) return false;
        String text = msg.getString();
        long now = System.currentTimeMillis(), window = spamSeconds.get() * 1000L;
        recent.removeIf(s -> now - s.at() > window);
        for (Seen s : recent) if (s.text().equals(text)) return true;
        recent.addLast(new Seen(text, now));
        while (recent.size() > 50) recent.removeFirst();
        return false;
    }

    public Component decorate(Component msg) {
        if (!timestamps.get()) return msg;
        String t = LocalTime.now().format(DateTimeFormatter.ofPattern(twelveHour.get() ? "h:mm a" : "HH:mm"));
        return Component.literal("[" + t + "] ").withStyle(ChatFormatting.DARK_GRAY).append(msg);
    }
}
