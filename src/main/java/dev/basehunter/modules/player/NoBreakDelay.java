package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.mixin.MultiPlayerGameModeAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;

public class NoBreakDelay extends Module {
    public NoBreakDelay() {
        super(Category.Player, "no-break-delay", "Removes the short pause between breaking blocks.");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.gameMode != null) ((MultiPlayerGameModeAccessor) mc.gameMode).basehunter$setDestroyDelay(0);
    }
}
