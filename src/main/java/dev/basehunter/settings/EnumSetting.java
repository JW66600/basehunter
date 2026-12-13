package dev.basehunter.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class EnumSetting<E extends Enum<E>> extends Setting<E> {
    private final E[] values;

    private EnumSetting(String n, String d, E def, Supplier<Boolean> v, Consumer<E> c) {
        super(n, d, def, v, c);
        values = def.getDeclaringClass().getEnumConstants();
    }

    public void cycle(int dir) {
        int i = (value.ordinal() + dir + values.length) % values.length;
        set(values[i]);
    }

    @Override public JsonElement toJson() { return new JsonPrimitive(value.name()); }

    @Override
    public void fromJson(JsonElement e) {
        for (E v : values) if (v.name().equals(e.getAsString())) value = v;
    }

    @Override
    public boolean parse(String t) {
        for (E v : values) if (v.name().equalsIgnoreCase(t.trim())) { set(v); return true; }
        return false;
    }

    public static class Builder<E extends Enum<E>> extends Setting.Builder<Builder<E>, E, EnumSetting<E>> {
        @Override public EnumSetting<E> build() { return new EnumSetting<>(name, description, defaultValue, visible, onChanged); }
    }
}
