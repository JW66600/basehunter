package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;

public class Sneak extends Module {
    public Sneak() {
        super(Category.Movement, "sneak", "Always sneak (hides your nametag through walls from other players).");
    }

    @Override
    public void onDeactivate() { mc.options.keyShift.setDown(false); }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.gui.screen() == null) mc.options.keyShift.setDown(true);
    }
}
