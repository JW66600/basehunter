package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.DoubleSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;

/** Third person camera goes through walls instead of zooming in, and its distance can be changed. */
public class CameraClip extends Module {
    public static CameraClip INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Double> distance = sg.add(new DoubleSetting.Builder().name("distance")
        .description("Third person camera distance (vanilla is 4).").defaultValue(4).range(1, 30).sliderRange(1, 15).build());

    public CameraClip() {
        super(Category.Render, "camera-clip", "Third person camera clips through blocks; change its distance.");
        INSTANCE = this;
    }

    /** NaN when off. */
    public static float distance() {
        return INSTANCE != null && INSTANCE.isActive() ? INSTANCE.distance.get().floatValue() : Float.NaN;
    }
}
