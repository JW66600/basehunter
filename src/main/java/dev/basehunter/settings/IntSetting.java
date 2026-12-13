package dev.basehunter.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class IntSetting extends Setting<Integer> {
    public final int min, max, sliderMin, sliderMax;

    private IntSetting(String n, String d, Integer def, Supplier<Boolean> v, Consumer<Integer> c, int min, int max, int smin, int smax) {
        super(n, d, def, v, c);
        this.min = min; this.max = max; this.sliderMin = smin; this.sliderMax = smax;
    }

    @Override
    public void set(Integer v) { super.set(Math.max(min, Math.min(max, v))); }

    @Override public JsonElement toJson() { return new JsonPrimitive(value); }
    @Override public void fromJson(JsonElement e) { value = Math.max(min, Math.min(max, e.getAsInt())); }

    @Override
    public boolean parse(String t) {
        try { set(Integer.parseInt(t.trim())); return true; } catch (NumberFormatException e) { return false; }
    }

    public static class Builder extends Setting.Builder<Builder, Integer, IntSetting> {
        private int min = Integer.MIN_VALUE, max = Integer.MAX_VALUE;
        private Integer sliderMin, sliderMax;

        public Builder() { defaultValue = 0; }
        public Builder min(int m) { min = m; return this; }
        public Builder max(int m) { max = m; return this; }
        public Builder range(int a, int b) { min = a; max = b; return this; }
        public Builder sliderMin(int m) { sliderMin = m; return this; }
        public Builder sliderMax(int m) { sliderMax = m; return this; }
        public Builder sliderRange(int a, int b) { sliderMin = a; sliderMax = b; return this; }

        @Override
        public IntSetting build() {
            int smin = sliderMin != null ? sliderMin : (min == Integer.MIN_VALUE ? 0 : min);
            int smax = sliderMax != null ? sliderMax : (max == Integer.MAX_VALUE ? Math.max(10, defaultValue * 2) : max);
            return new IntSetting(name, description, defaultValue, visible, onChanged, min, max, smin, smax);
        }
    }
}
