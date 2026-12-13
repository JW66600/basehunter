package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

public class Jesus extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> lava = sgGeneral.add(new BoolSetting.Builder().name("lava").defaultValue(true).build());

    public Jesus() {
        super(Category.Movement, "jesus", "Float on top of water and lava. Sneak to sink.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (p.isShiftKeyDown()) return;
        if (p.isInWater() || (lava.get() && p.isInLava())) {
            var v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, Math.max(v.y, 0.11), v.z);
            p.fallDistance = 0;
        }
    }
}
