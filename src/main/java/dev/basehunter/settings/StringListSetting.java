package dev.basehunter.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class StringListSetting extends Setting<List<String>> {
    private StringListSetting(String n, String d, List<String> def, Supplier<Boolean> v, Consumer<List<String>> c) { super(n, d, def, v, c); }

    @Override protected List<String> copy(List<String> v) { return new ArrayList<>(v); }

    @Override
    public JsonElement toJson() {
        JsonArray a = new JsonArray();
        value.forEach(a::add);
        return a;
    }

    @Override
    public void fromJson(JsonElement e) {
        value = new ArrayList<>();
        e.getAsJsonArray().forEach(x -> value.add(x.getAsString()));
    }

    @Override
    public boolean parse(String t) {
        List<String> l = new ArrayList<>();
        for (String s : t.split(",")) if (!s.isBlank()) l.add(s.trim());
        set(l);
        return true;
    }

    @Override
    public String valueString() { return String.join(", ", value); }

    public static class Builder extends Setting.Builder<Builder, List<String>, StringListSetting> {
        public Builder() { defaultValue = new ArrayList<>(); }
        public Builder defaultValue(String... v) { defaultValue = new ArrayList<>(Arrays.asList(v)); return this; }
        @Override public StringListSetting build() { return new StringListSetting(name, description, defaultValue, visible, onChanged); }
    }
}
