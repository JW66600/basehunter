package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;

public class AutoMine extends Module {
    public AutoMine() {
        super(Category.Player, "auto-mine", "Holds left click for you (tunnelling, AFK mining).");
    }

    @Override
    public void onDeactivate() { mc.options.keyAttack.setDown(false); }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        mc.options.keyAttack.setDown(mc.gui.screen() == null);
    }
}
