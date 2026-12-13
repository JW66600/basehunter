package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class Flight extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder().name("speed").defaultValue(0.1).min(0.01).sliderMax(1).build());
    private final Setting<Boolean> antiKick = sgGeneral.add(new BoolSetting.Builder().name("anti-kick").description("Drops slightly every second so the server's fly check doesn't kick you.").defaultValue(true).build());

    private int timer;

    public Flight() {
        super(Category.Movement, "flight", "Creative-style flying. Most anticheats catch this.");
    }

    @Override
    public void onDeactivate() {
        if (mc.player == null) return;
        var a = mc.player.getAbilities();
        a.flying = mc.player.isCreative() || mc.player.isSpectator();
        a.mayfly = a.flying;
        a.setFlyingSpeed(0.05f);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var a = mc.player.getAbilities();
        a.mayfly = true;
        a.flying = true;
        a.setFlyingSpeed(speed.get().floatValue());
        if (antiKick.get() && ++timer >= 40) {
            timer = 0;
            var v = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(v.x, -0.04, v.z);
        }
    }
}
