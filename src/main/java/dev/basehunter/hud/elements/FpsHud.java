package dev.basehunter.hud.elements;

public class FpsHud extends TextElement {
    public FpsHud() { super("fps", "Frames per second.", 0, 0.92, false); }
    @Override protected String label() { return "FPS"; }
    @Override protected String value() { return String.valueOf(mc.getFps()); }
    @Override protected int valueColor() { int f = mc.getFps(); return f >= 60 ? 0xFFF4F4F5 : f >= 30 ? 0xFFFFD166 : 0xFFFF6B6B; }
}
