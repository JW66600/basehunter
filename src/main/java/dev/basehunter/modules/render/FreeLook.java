package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;
import net.minecraft.client.CameraType;
import net.minecraft.util.Mth;

/** Look around in third person while you keep walking (and flying) the way you were facing. Best on hold mode. */
public class FreeLook extends Module {
    public static FreeLook INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> thirdPerson = sg.add(new BoolSetting.Builder().name("third-person")
        .description("Switch to third person while it's on.").defaultValue(true).build());

    public float yaw, pitch;
    private CameraType before;

    public FreeLook() {
        super(Category.Render, "free-look", "Turn the camera without turning your player. Bind it and set key mode to Hold.");
        INSTANCE = this;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isActive() && INSTANCE.mc.player != null;
    }

    @Override
    public void onActivate() {
        if (mc.player == null) return;
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        before = mc.options.getCameraType();
        if (thirdPerson.get() && before == CameraType.FIRST_PERSON) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    @Override
    public void onDeactivate() {
        if (before != null && thirdPerson.get()) mc.options.setCameraType(before);
        before = null;
    }

    public void turn(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Mth.clamp(pitch + (float) dy * 0.15f, -90f, 90f);
    }
}
