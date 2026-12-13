package dev.basehunter.hud.elements;

import dev.basehunter.hud.ServerStats;
import dev.basehunter.settings.*;

public class TpsHud extends TextElement {
    private final Setting<Boolean> lag = settings.getDefaultGroup().add(new BoolSetting.Builder().name("lag-warning").description("Show how long the server has been silent when it stops responding.").defaultValue(true).build());
    public TpsHud() { super("tps", "Server ticks per second, plus a lag warning.", 0, 0.80, false); }
    @Override protected String label() { return "TPS"; }
    @Override protected String value() {
        String v = String.format("%.1f", ServerStats.tps());
        float silent = ServerStats.sinceLastPacket();
        if (lag.get() && silent > 1.5f && !mc.isLocalServer()) v += " §c(lag " + String.format("%.1f", silent) + "s)";
        return v;
    }
    @Override protected int valueColor() { float t = ServerStats.tps(); return t > 18 ? 0xFFF4F4F5 : t > 14 ? 0xFFFFD166 : 0xFFFF6B6B; }
}
