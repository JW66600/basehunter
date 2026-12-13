package dev.basehunter.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class BlockListSetting extends Setting<List<Block>> {
    private BlockListSetting(String n, String d, List<Block> def, Supplier<Boolean> v, Consumer<List<Block>> c) { super(n, d, def, v, c); }

    @Override protected List<Block> copy(List<Block> v) { return new ArrayList<>(v); }

    public static String id(Block b) { return BuiltInRegistries.BLOCK.getKey(b).getPath(); }

    public static Block byId(String s) {
        Identifier id = Identifier.tryParse(s.contains(":") ? s : "minecraft:" + s);
        if (id == null) return null;
        return BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
    }

    @Override
    public JsonElement toJson() {
        JsonArray a = new JsonArray();
        for (Block b : value) a.add(BuiltInRegistries.BLOCK.getKey(b).toString());
        return a;
    }

    @Override
    public void fromJson(JsonElement e) {
        value = new ArrayList<>();
        for (JsonElement x : e.getAsJsonArray()) {
            Block b = byId(x.getAsString());
            if (b != null) value.add(b);
        }
    }

    /** "+stone" adds, "-stone" removes, "a,b,c" replaces. */
    @Override
    public boolean parse(String t) {
        t = t.trim();
        if (t.startsWith("+") || t.startsWith("-")) {
            Block b = byId(t.substring(1));
            if (b == null) return false;
            if (t.startsWith("+")) { if (!value.contains(b)) value.add(b); } else value.remove(b);
            changed();
            return true;
        }
        List<Block> l = new ArrayList<>();
        for (String s : t.split(",")) {
            Block b = byId(s.trim());
            if (b != null) l.add(b);
        }
        set(l);
        return true;
    }

    @Override
    public String valueString() { return value.size() + " blocks"; }

    public static class Builder extends Setting.Builder<Builder, List<Block>, BlockListSetting> {
        public Builder() { defaultValue = new ArrayList<>(); }
        public Builder defaultValue(Block... v) { defaultValue = new ArrayList<>(Arrays.asList(v)); return this; }
        @Override public BlockListSetting build() { return new BlockListSetting(name, description, defaultValue, visible, onChanged); }
    }
}
