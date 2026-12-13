package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.world.entity.ai.attributes.Attributes;

public class Step extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> height = sgGeneral.add(new DoubleSetting.Builder().name("height").defaultValue(1).min(0.6).sliderMax(3).build());

    public Step() {
        super(Category.Movement, "step", "Walk up full blocks without jumping.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var a = mc.player.getAttribute(Attributes.STEP_HEIGHT);
        if (a != null) a.setBaseValue(mc.player.isShiftKeyDown() ? 0.6 : height.get());
    }

    @Override
    public void onDeactivate() {
        if (mc.player == null) return;
        var a = mc.player.getAttribute(Attributes.STEP_HEIGHT);
        if (a != null) a.setBaseValue(0.6);
    }
}
