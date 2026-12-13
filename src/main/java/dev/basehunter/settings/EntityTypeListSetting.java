package dev.basehunter.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class EntityTypeListSetting extends Setting<Set<EntityType<?>>> {
    private EntityTypeListSetting(String n, String d, Set<EntityType<?>> def, Supplier<Boolean> v, Consumer<Set<EntityType<?>>> c) { super(n, d, def, v, c); }

    @Override protected Set<EntityType<?>> copy(Set<EntityType<?>> v) { return new LinkedHashSet<>(v); }

    public static EntityType<?> byId(String s) {
        Identifier id = Identifier.tryParse(s.contains(":") ? s : "minecraft:" + s);
        if (id == null) return null;
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
    }

    @Override
    public JsonElement toJson() {
        JsonArray a = new JsonArray();
        for (EntityType<?> t : value) a.add(BuiltInRegistries.ENTITY_TYPE.getKey(t).toString());
        return a;
    }

    @Override
    public void fromJson(JsonElement e) {
        value = new LinkedHashSet<>();
        for (JsonElement x : e.getAsJsonArray()) {
            EntityType<?> t = byId(x.getAsString());
            if (t != null) value.add(t);
        }
    }

    @Override
    public boolean parse(String t) {
        t = t.trim();
        if (t.startsWith("+") || t.startsWith("-")) {
            EntityType<?> e = byId(t.substring(1));
            if (e == null) return false;
            if (t.startsWith("+")) value.add(e); else value.remove(e);
            changed();
            return true;
        }
        Set<EntityType<?>> l = new LinkedHashSet<>();
        for (String s : t.split(",")) {
            EntityType<?> e = byId(s.trim());
            if (e != null) l.add(e);
        }
        set(l);
        return true;
    }

    @Override
    public String valueString() { return value.size() + " entities"; }

    public static class Builder extends Setting.Builder<Builder, Set<EntityType<?>>, EntityTypeListSetting> {
        public Builder() { defaultValue = new LinkedHashSet<>(); }
        public Builder defaultValue(EntityType<?>... v) { defaultValue = new LinkedHashSet<>(Arrays.asList(v)); return this; }
        @Override public EntityTypeListSetting build() { return new EntityTypeListSetting(name, description, defaultValue, visible, onChanged); }
    }
}
