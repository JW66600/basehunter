package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Detaches the camera from your body. Your player stays put (movement input is blocked by KeyboardInputMixin). */
public class Freecam extends Module {
    public static Freecam INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder().name("speed").description("Blocks per tick. Hold sprint for 3x.").defaultValue(1).min(0.1).sliderMax(5).build());
    private final SettingGroup sgMark = settings.createGroup("Base Marking");
    private final Setting<Boolean> markBases = sgMark.add(new BoolSetting.Builder().name("mark-bases")
        .description("Look at a find: left click = good base, middle click = destroyed, right click = not a base.").defaultValue(true).build());
    private final Setting<Integer> markRange = sgMark.add(new IntSetting.Builder().name("mark-range").description("Blocks.")
        .defaultValue(1500).range(32, 5000).visible(markBases::get).build());
    private final Setting<Boolean> toggleOnDamage = sgGeneral.add(new BoolSetting.Builder().name("disable-on-damage").description("Snaps back when you get hurt.").defaultValue(true).build());

    public Vec3 pos = Vec3.ZERO, prevPos = Vec3.ZERO;
    public float yaw, pitch;

    public Freecam() {
        super(Category.Render, "freecam", "Fly the camera around freely while your player stays still.");
        INSTANCE = this;
    }

    public boolean markBases() { return markBases.get(); }
    public int markRange() { return markRange.get(); }

    @EventHandler
    private void onRender(dev.basehunter.event.Render3DEvent event) {
        dev.basehunter.modules.base.BaseMarking.render(event);
    }

    public static boolean on() { return INSTANCE != null && INSTANCE.isActive(); }

    @Override
    public void onActivate() {
        if (mc.player == null) { toggle(); return; }
        pos = prevPos = mc.player.getEyePosition();
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        dev.basehunter.modules.base.BaseMarking.sessionStart();
    }

    @Override
    public void onDeactivate() {
        dev.basehunter.modules.base.BaseMarking.sessionEnd();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) { if (isActive()) toggle(); }

    public void turn(double dx, double dy) {
        yaw += (float) dx * 0.15f;
        pitch = Mth.clamp(pitch + (float) dy * 0.15f, -90f, 90f);
    }

    public Vec3 lerpPos(float delta) {
        return prevPos.lerp(pos, delta);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        prevPos = pos;
        if (toggleOnDamage.get() && mc.player.hurtTime > 0) { toggle(); return; }
        if (mc.gui.screen() != null) return;
        double fwd = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
        double strafe = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
        double up = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
        double s = speed.get() * (mc.options.keySprint.isDown() ? 3 : 1);
        double r = Math.toRadians(yaw);
        double vx = -Math.sin(r) * fwd + Math.cos(r) * strafe;
        double vz = Math.cos(r) * fwd + Math.sin(r) * strafe;
        double len = Math.sqrt(vx * vx + vz * vz);
        if (len > 1) { vx /= len; vz /= len; }
        pos = pos.add(vx * s, up * s, vz * s);
    }
}
