package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class FastLadder extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder().name("climb-speed").defaultValue(0.3).min(0.12).sliderMax(1).build());

    public FastLadder() {
        super(Category.Movement, "fast-ladder", "Climb ladders and vines faster.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (!p.onClimbable() || !(p.horizontalCollision || mc.options.keyJump.isDown())) return;
        var v = p.getDeltaMovement();
        p.setDeltaMovement(v.x, speed.get(), v.z);
    }
}
