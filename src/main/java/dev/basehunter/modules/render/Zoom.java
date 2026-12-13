package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class Zoom extends Module {
    public static Zoom INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    public final Setting<Double> factor = sgGeneral.add(new DoubleSetting.Builder().name("zoom").description("How many times closer.").defaultValue(4).min(1.5).sliderMax(15).build());
    public final Setting<Boolean> smoothCamera = sgGeneral.add(new BoolSetting.Builder().name("cinematic-camera").description("Smooth mouse while zoomed.").defaultValue(true).build());

    private boolean prevSmooth;

    public Zoom() {
        super(Category.Render, "zoom", "Zooms in like a spyglass. Bind it to a key.");
        INSTANCE = this;
    }

    public static float apply(float fov) {
        return INSTANCE != null && INSTANCE.isActive() ? (float) (fov / INSTANCE.factor.get()) : fov;
    }

    @Override
    public void onActivate() {
        prevSmooth = mc.options.smoothCamera;
        if (smoothCamera.get()) mc.options.smoothCamera = true;
    }

    @Override
    public void onDeactivate() { mc.options.smoothCamera = prevSmooth; }
}
