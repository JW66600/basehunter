package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;

public class NoWeather extends Module {
    public NoWeather() {
        super(Category.Render, "no-weather", "Hides rain, snow and thunderstorms (client-side).");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        mc.level.setRainLevel(0);
        mc.level.setThunderLevel(0);
    }
}
