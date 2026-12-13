package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class Spider extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder().name("climb-speed").defaultValue(0.2).min(0.05).sliderMax(1).build());

    public Spider() {
        super(Category.Movement, "spider", "Climb walls like a spider.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!mc.player.horizontalCollision) return;
        var v = mc.player.getDeltaMovement();
        if (v.y < speed.get()) mc.player.setDeltaMovement(v.x, speed.get(), v.z);
    }
}
