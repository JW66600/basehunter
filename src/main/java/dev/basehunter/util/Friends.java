package dev.basehunter.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import dev.basehunter.module.Config;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public final class Friends {
    public static final Set<String> NAMES = new TreeSet<>();

    private Friends() {}

    public static boolean isFriend(Player p) { return NAMES.contains(p.getName().getString().toLowerCase(Locale.ROOT)); }
    public static boolean add(String n) { boolean r = NAMES.add(n.toLowerCase(Locale.ROOT)); Config.markDirty(); return r; }
    public static boolean remove(String n) { boolean r = NAMES.remove(n.toLowerCase(Locale.ROOT)); Config.markDirty(); return r; }

    public static JsonElement toJson() {
        JsonArray a = new JsonArray();
        NAMES.forEach(a::add);
        return a;
    }

    public static void fromJson(JsonElement e) {
        NAMES.clear();
        e.getAsJsonArray().forEach(x -> NAMES.add(x.getAsString()));
    }
}
