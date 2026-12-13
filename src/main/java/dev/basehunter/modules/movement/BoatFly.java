package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.world.entity.Entity;

public class BoatFly extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder().name("speed").defaultValue(1.5).min(0.1).sliderMax(5).build());
    private final Setting<Double> vertical = sgGeneral.add(new DoubleSetting.Builder().name("vertical-speed").defaultValue(0.5).min(0).sliderMax(3).build());
    private final Setting<Double> fall = sgGeneral.add(new DoubleSetting.Builder().name("fall-speed").description("Slow drop so the server's fly check sees you falling.").defaultValue(0.03).min(0).sliderMax(0.5).build());

    public BoatFly() {
        super(Category.Movement, "boat-fly", "Fly any boat or rideable mob you control. Jump = up, sprint key = down.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Entity v = mc.player.getVehicle();
        if (v == null || v.getControllingPassenger() != mc.player) return;
        v.setYRot(mc.player.getYRot());
        double fwd = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
        double strafe = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
        double r = Math.toRadians(mc.player.getYRot());
        double vx = (-Math.sin(r) * fwd + Math.cos(r) * strafe) * speed.get();
        double vz = (Math.cos(r) * fwd + Math.sin(r) * strafe) * speed.get();
        double vy = -fall.get();
        if (mc.options.keyJump.isDown()) vy = vertical.get();
        else if (mc.options.keySprint.isDown()) vy = -vertical.get();
        v.setDeltaMovement(vx, vy, vz);
    }
}
