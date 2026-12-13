package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class HighJump extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> multiplier = sgGeneral.add(new DoubleSetting.Builder().name("multiplier").description("Jump velocity multiplier (2 = about 4 blocks).").defaultValue(1.6).min(1).sliderMax(4).build());

    private boolean wasOnGround;

    public HighJump() {
        super(Category.Movement, "high-jump", "Jump higher.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        var p = mc.player;
        var v = p.getDeltaMovement();
        if (wasOnGround && !p.onGround() && v.y > 0.3 && mc.options.keyJump.isDown()) p.setDeltaMovement(v.x, v.y * multiplier.get(), v.z);
        wasOnGround = p.onGround();
    }
}
