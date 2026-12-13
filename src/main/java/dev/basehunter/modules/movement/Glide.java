package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class Glide extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> fallSpeed = sgGeneral.add(new DoubleSetting.Builder().name("fall-speed").defaultValue(0.05).min(0).sliderMax(0.5).build());
    private final Setting<Boolean> sneakToFall = sgGeneral.add(new BoolSetting.Builder().name("sneak-to-drop").defaultValue(true).build());

    public Glide() {
        super(Category.Movement, "glide", "Fall slowly, no elytra needed.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (p.onGround() || p.isFallFlying() || p.isInWater() || (sneakToFall.get() && p.isShiftKeyDown())) return;
        var v = p.getDeltaMovement();
        if (v.y < -fallSpeed.get()) p.setDeltaMovement(v.x, -fallSpeed.get(), v.z);
        p.fallDistance = 0;
    }
}
