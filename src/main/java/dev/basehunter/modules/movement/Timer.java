package dev.basehunter.modules.movement;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.DoubleSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;

/** Speeds up (or slows down) the whole game on your side: movement, mining, eating. */
public class Timer extends Module {
    public static Timer INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Double> speed = sg.add(new DoubleSetting.Builder().name("speed")
        .description("1 = normal. Above about 1.1 most anticheats notice.").defaultValue(1.5).range(0.1, 10).sliderRange(0.1, 5).build());

    public Timer() {
        super(Category.Movement, "timer", "Changes how fast your game ticks.");
        INSTANCE = this;
    }

    public static float factor() {
        return INSTANCE != null && INSTANCE.isActive() ? INSTANCE.speed.get().floatValue() : 1f;
    }
}
