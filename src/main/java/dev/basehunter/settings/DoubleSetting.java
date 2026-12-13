package dev.basehunter.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class DoubleSetting extends Setting<Double> {
    public final double min, max, sliderMin, sliderMax;

    private DoubleSetting(String n, String d, Double def, Supplier<Boolean> v, Consumer<Double> c, double min, double max, double smin, double smax) {
        super(n, d, def, v, c);
        this.min = min; this.max = max; this.sliderMin = smin; this.sliderMax = smax;
    }

    @Override
    public void set(Double v) { super.set(Math.max(min, Math.min(max, v))); }

    @Override public JsonElement toJson() { return new JsonPrimitive(value); }
    @Override public void fromJson(JsonElement e) { value = Math.max(min, Math.min(max, e.getAsDouble())); }

    @Override
    public boolean parse(String t) {
        try { set(Double.parseDouble(t.trim())); return true; } catch (NumberFormatException e) { return false; }
    }

    @Override
    public String valueString() { return String.format("%.2f", value); }

    public static class Builder extends Setting.Builder<Builder, Double, DoubleSetting> {
        private double min = -Double.MAX_VALUE, max = Double.MAX_VALUE;
        private Double sliderMin, sliderMax;

        public Builder() { defaultValue = 0d; }
        public Builder defaultValue(double v) { defaultValue = v; return this; }
        public Builder min(double m) { min = m; return this; }
        public Builder max(double m) { max = m; return this; }
        public Builder range(double a, double b) { min = a; max = b; return this; }
        public Builder sliderMin(double m) { sliderMin = m; return this; }
        public Builder sliderMax(double m) { sliderMax = m; return this; }
        public Builder sliderRange(double a, double b) { sliderMin = a; sliderMax = b; return this; }
        public Builder decimalPlaces(int ignored) { return this; }

        @Override
        public DoubleSetting build() {
            double smin = sliderMin != null ? sliderMin : (min == -Double.MAX_VALUE ? 0 : min);
            double smax = sliderMax != null ? sliderMax : (max == Double.MAX_VALUE ? Math.max(10, defaultValue * 2) : max);
            return new DoubleSetting(name, description, defaultValue, visible, onChanged, min, max, smin, smax);
        }
    }
}
