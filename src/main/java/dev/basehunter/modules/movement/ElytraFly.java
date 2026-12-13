package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Control-mode elytra flight: hold direction, no gravity, WASD/space/shift steering. */
public class ElytraFly extends Module {
    public enum Mode { Control, Boost }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>().name("mode")
        .description("Control: hover and fly where you look. Boost: adds speed in your look direction.").defaultValue(Mode.Control).build());
    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder().name("speed").defaultValue(1.8).min(0.1).sliderMax(5).build());
    private final Setting<Double> verticalSpeed = sgGeneral.add(new DoubleSetting.Builder().name("vertical-speed").defaultValue(1).min(0).sliderMax(5).visible(() -> mode.get() == Mode.Control).build());
    private final Setting<Double> boost = sgGeneral.add(new DoubleSetting.Builder().name("boost-amount").defaultValue(0.05).min(0).sliderMax(0.3).visible(() -> mode.get() == Mode.Boost).build());
    private final Setting<Boolean> autoTakeoff = sgGeneral.add(new BoolSetting.Builder().name("auto-takeoff").description("Opens the elytra when you jump off something.").defaultValue(true).build());
    private final Setting<Boolean> stopInWater = sgGeneral.add(new BoolSetting.Builder().name("stop-in-water").defaultValue(true).build());

    public ElytraFly() {
        super(Category.Movement, "elytra-fly", "Better elytra flight for covering ground fast while hunting.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (!p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return;

        if (!p.isFallFlying()) {
            if (autoTakeoff.get() && !p.onGround() && p.getDeltaMovement().y < -0.1 && mc.options.keyJump.isDown() && !p.isInWater()) {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(p, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            }
            return;
        }
        if (stopInWater.get() && p.isInWater()) return;

        if (mode.get() == Mode.Boost) {
            Vec3 look = p.getLookAngle();
            if (mc.options.keyUp.isDown()) p.setDeltaMovement(p.getDeltaMovement().add(look.scale(boost.get())));
            if (p.getDeltaMovement().length() > speed.get() * 1.5) p.setDeltaMovement(p.getDeltaMovement().normalize().scale(speed.get() * 1.5));
            return;
        }

        double yaw = Math.toRadians(p.getYRot());
        double fwd = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
        double strafe = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
        double vx = 0, vz = 0;
        if (fwd != 0 || strafe != 0) {
            double len = Math.sqrt(fwd * fwd + strafe * strafe);
            fwd /= len;
            strafe /= len;
            vx = (-Math.sin(yaw) * fwd + Math.cos(yaw) * strafe) * speed.get();
            vz = (Math.cos(yaw) * fwd + Math.sin(yaw) * strafe) * speed.get();
        }
        double vy = 0;
        if (mc.options.keyJump.isDown()) vy = verticalSpeed.get();
        else if (mc.options.keyShift.isDown()) vy = -verticalSpeed.get();
        p.setDeltaMovement(vx, vy, vz);
    }
}
