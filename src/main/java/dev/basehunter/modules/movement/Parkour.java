package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.MoveUtils;

public class Parkour extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> lookAhead = sgGeneral.add(new DoubleSetting.Builder().name("edge-distance").defaultValue(0.05).min(0.01).sliderMax(0.5).build());

    public Parkour() {
        super(Category.Movement, "parkour", "Jumps automatically at the very edge of blocks.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!mc.player.isShiftKeyDown() && MoveUtils.moving() && MoveUtils.nearEdge(lookAhead.get())) mc.player.jumpFromGround();
    }
}
