package dev.basehunter.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import dev.basehunter.util.Keys;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** A key or mouse button (Keys.MOUSE + button), -1 = none. Bound in the menu like module keybinds. */
public class KeybindSetting extends Setting<Integer> {
    private boolean wasDown;

    private KeybindSetting(String n, String d, Integer def, Supplier<Boolean> v, Consumer<Integer> c) { super(n, d, def, v, c); }

    @Override public JsonElement toJson() { return new JsonPrimitive(value); }
    @Override public void fromJson(JsonElement e) { value = e.getAsInt(); }
    @Override public boolean parse(String t) { set(Keys.parse(t)); return true; }
    @Override public String valueString() { return Keys.name(value); }

    public boolean isDown() { return value > 0 && Keys.isDown(value); }

    /** True once per press (call every tick while in game). */
    public boolean pressed() {
        boolean down = isDown();
        boolean p = down && !wasDown;
        wasDown = down;
        return p;
    }

    public static class Builder extends Setting.Builder<Builder, Integer, KeybindSetting> {
        public Builder() { defaultValue = -1; }
        @Override public KeybindSetting build() { return new KeybindSetting(name, description, defaultValue, visible, onChanged); }
    }
}
