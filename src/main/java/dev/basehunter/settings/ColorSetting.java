package dev.basehunter.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.basehunter.util.Color;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class ColorSetting extends Setting<SettingColor> {
    private ColorSetting(String n, String d, SettingColor def, Supplier<Boolean> v, Consumer<SettingColor> c) { super(n, d, def, v, c); }

    @Override protected SettingColor copy(SettingColor v) { return v.copy(); }

    @Override public JsonElement toJson() { return new JsonPrimitive(value.getPacked()); }

    @Override
    public void fromJson(JsonElement e) {
        Color c = new Color(e.getAsInt());
        value = new SettingColor(c.r, c.g, c.b, c.a);
    }

    @Override
    public boolean parse(String t) {
        String[] p = t.trim().split("[ ,]+");
        try {
            if (p.length < 3) return false;
            int a = p.length > 3 ? Integer.parseInt(p[3]) : 255;
            set(new SettingColor(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), a));
            return true;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    @Override
    public String valueString() { return value.r + " " + value.g + " " + value.b + " " + value.a; }

    public static class Builder extends Setting.Builder<Builder, SettingColor, ColorSetting> {
        public Builder() { defaultValue = new SettingColor(255, 255, 255, 255); }
        public Builder defaultValue(Color c) { defaultValue = new SettingColor(c); return this; }
        @Override public ColorSetting build() { return new ColorSetting(name, description, defaultValue, visible, onChanged); }
    }
}
