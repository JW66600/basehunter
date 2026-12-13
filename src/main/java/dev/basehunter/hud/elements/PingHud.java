package dev.basehunter.hud.elements;

public class PingHud extends TextElement {
    public PingHud() { super("ping", "Your latency to the server.", 0, 0.86, false); }
    @Override protected String label() { return "Ping"; }
    private int ping() {
        if (mc.getConnection() == null) return -1;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }
    @Override protected String value() { int p = ping(); return p < 0 ? "-" : p + " ms"; }
    @Override protected int valueColor() { int p = ping(); return p < 80 ? 0xFFF4F4F5 : p < 180 ? 0xFFFFD166 : 0xFFFF6B6B; }
}
