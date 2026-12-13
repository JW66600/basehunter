package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.MoveUtils;

public class SafeWalk extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> lookAhead = sgGeneral.add(new DoubleSetting.Builder().name("edge-distance").description("How close to the edge before crouching.").defaultValue(0.35).min(0.05).sliderMax(1).build());

    private boolean sneaking;

    public SafeWalk() {
        super(Category.Movement, "safe-walk", "Crouches at block edges so you never walk off.");
    }

    @Override
    public void onDeactivate() { release(); }

    private void release() {
        if (sneaking) mc.options.keyShift.setDown(false);
        sneaking = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (MoveUtils.nearEdge(lookAhead.get())) {
            mc.options.keyShift.setDown(true);
            sneaking = true;
        } else release();
    }
}
