package dev.basehunter.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class BoolSetting extends Setting<Boolean> {
    private BoolSetting(String n, String d, Boolean def, Supplier<Boolean> v, Consumer<Boolean> c) { super(n, d, def, v, c); }

    @Override public JsonElement toJson() { return new JsonPrimitive(value); }
    @Override public void fromJson(JsonElement e) { value = e.getAsBoolean(); }

    @Override
    public boolean parse(String t) {
        t = t.toLowerCase();
        if (t.equals("toggle")) { set(!value); return true; }
        if (t.equals("true") || t.equals("on") || t.equals("1") || t.equals("yes")) { set(true); return true; }
        if (t.equals("false") || t.equals("off") || t.equals("0") || t.equals("no")) { set(false); return true; }
        return false;
    }

    public static class Builder extends Setting.Builder<Builder, Boolean, BoolSetting> {
        public Builder() { defaultValue = false; }
        @Override public BoolSetting build() { return new BoolSetting(name, description, defaultValue, visible, onChanged); }
    }
}
