package dev.basehunter.settings;

import dev.basehunter.util.Color;

public class SettingColor extends Color {
    public SettingColor(int r, int g, int b) { super(r, g, b); }
    public SettingColor(int r, int g, int b, int a) { super(r, g, b, a); }
    public SettingColor(Color c) { super(c); }

    @Override
    public SettingColor copy() { return new SettingColor(r, g, b, a); }
}
