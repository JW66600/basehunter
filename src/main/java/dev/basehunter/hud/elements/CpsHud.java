package dev.basehunter.hud.elements;

import dev.basehunter.settings.*;
import dev.basehunter.util.InputStats;

public class CpsHud extends TextElement {
    private final Setting<Boolean> rightClicks = settings.getDefaultGroup().add(new BoolSetting.Builder().name("right-clicks").defaultValue(true).build());
    public CpsHud() { super("cps", "Clicks per second.", 0, 0.68, false); }
    @Override protected String label() { return "CPS"; }
    @Override protected String value() { return rightClicks.get() ? InputStats.cps(0) + " §8| §f" + InputStats.cps(1) : String.valueOf(InputStats.cps(0)); }
}
