package dev.basehunter.settings;

import com.google.gson.JsonElement;

import java.util.function.Consumer;
import java.util.function.Supplier;

public abstract class Setting<T> implements Supplier<T> {
    public final String name, title, description;
    protected final T defaultValue;
    protected T value;
    private final Supplier<Boolean> visible;
    private final Consumer<T> onChanged;

    protected Setting(String name, String description, T defaultValue, Supplier<Boolean> visible, Consumer<T> onChanged) {
        this.name = name;
        this.title = titleOf(name);
        this.description = description == null ? "" : description;
        this.defaultValue = defaultValue;
        this.visible = visible;
        this.onChanged = onChanged;
        this.value = copy(defaultValue);
    }

    public static String titleOf(String name) {
        StringBuilder sb = new StringBuilder();
        boolean up = true;
        for (char c : name.toCharArray()) {
            if (c == '-' || c == '_') { sb.append(' '); up = true; continue; }
            sb.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return sb.toString();
    }

    @Override
    public T get() { return value; }

    public T getDefaultValue() { return defaultValue; }

    public void set(T v) {
        value = v;
        changed();
    }

    public void changed() {
        if (onChanged != null) onChanged.accept(value);
    }

    public void reset() { set(copy(defaultValue)); }

    public boolean isVisible() { return visible == null || visible.get(); }

    protected T copy(T v) { return v; }

    public abstract JsonElement toJson();

    public abstract void fromJson(JsonElement e);

    /** Parses a value typed in chat. */
    public abstract boolean parse(String text);

    public String valueString() { return String.valueOf(value); }

    @SuppressWarnings("unchecked")
    public abstract static class Builder<B extends Builder<B, V, S>, V, S extends Setting<V>> {
        protected String name = "unnamed", description = "";
        protected V defaultValue;
        protected Supplier<Boolean> visible;
        protected Consumer<V> onChanged;

        public B name(String name) { this.name = name; return (B) this; }
        public B description(String d) { this.description = d; return (B) this; }
        public B defaultValue(V v) { this.defaultValue = v; return (B) this; }
        public B visible(Supplier<Boolean> v) { this.visible = v; return (B) this; }
        public B onChanged(Consumer<V> c) { this.onChanged = c; return (B) this; }

        public abstract S build();
    }
}
