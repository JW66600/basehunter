package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.MoveUtils;
import net.minecraft.world.phys.Vec3;

public class Speed extends Module {
    public enum Mode { Strafe, Bhop, OnGround }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>().name("mode").description("Strafe: full control in air. Bhop: auto-jumps. OnGround: faster walking only.").defaultValue(Mode.Strafe).build());
    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder().name("speed").description("Blocks per tick (sprinting is about 0.28).").defaultValue(0.34).min(0.1).sliderMax(1.5).build());
    private final Setting<Boolean> pauseSneak = sgGeneral.add(new BoolSetting.Builder().name("pause-while-sneaking").defaultValue(true).build());
    private final Setting<Boolean> pauseLiquid = sgGeneral.add(new BoolSetting.Builder().name("pause-in-liquid").defaultValue(true).build());

    public Speed() {
        super(Category.Movement, "speed", "Move faster on the ground and in the air.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if ((pauseSneak.get() && p.isShiftKeyDown()) || (pauseLiquid.get() && (p.isInWater() || p.isInLava())) || p.isFallFlying()) return;
        Vec3 dir = MoveUtils.inputDir();
        if (dir == Vec3.ZERO) return;
        if (mode.get() == Mode.OnGround && !p.onGround()) return;
        if (mode.get() == Mode.Bhop && p.onGround()) p.jumpFromGround();
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(dir.x * speed.get(), v.y, dir.z * speed.get());
    }

    @Override
    public String getInfoString() { return mode.get().name(); }
}
