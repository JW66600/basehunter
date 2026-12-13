package dev.basehunter.hud.elements;

import dev.basehunter.settings.*;
import dev.basehunter.util.InputStats;

public class ReachHud extends TextElement {
    private final Setting<Integer> keep = settings.getDefaultGroup().add(new IntSetting.Builder().name("keep-seconds").defaultValue(3).range(1, 20).build());
    public ReachHud() { super("reach-display", "Distance of your last hit.", 0, 0.62, false); }
    @Override protected String label() { return "Reach"; }
    @Override protected String value() {
        if (InputStats.lastHitDistance < 0 || System.currentTimeMillis() - InputStats.lastHitTime > keep.get() * 1000L) return editing() ? "2.84 m" : "-";
        return String.format("%.2f m", InputStats.lastHitDistance);
    }
}
