package dev.basehunter.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Free text, edited inline in the menu. */
public class StringSetting extends Setting<String> {
    public final int maxLength;

    private StringSetting(String n, String d, String def, Supplier<Boolean> v, Consumer<String> c, int maxLength) {
        super(n, d, def, v, c);
        this.maxLength = maxLength;
    }

    @Override public void set(String v) { super.set(v == null ? "" : v.length() > maxLength ? v.substring(0, maxLength) : v); }
    @Override public JsonElement toJson() { return new JsonPrimitive(value); }
    @Override public void fromJson(JsonElement e) { value = e.getAsString(); }
    @Override public boolean parse(String t) { set(t); return true; }

    public static class Builder extends Setting.Builder<Builder, String, StringSetting> {
        private int maxLength = 64;
        public Builder() { defaultValue = ""; }
        public Builder maxLength(int m) { maxLength = m; return this; }
        @Override public StringSetting build() { return new StringSetting(name, description, defaultValue, visible, onChanged, maxLength); }
    }
}
