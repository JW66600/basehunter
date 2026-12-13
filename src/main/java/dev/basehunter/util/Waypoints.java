package dev.basehunter.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.basehunter.module.Config;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Simple waypoint list (per server), rendered by the Waypoints module. */
public final class Waypoints {
    public record Waypoint(String name, String server, String dimension, int x, int y, int z) {}

    public static final List<Waypoint> ALL = new CopyOnWriteArrayList<>();

    private Waypoints() {}

    public static void add(String name, String dimension, int x, int y, int z) {
        ALL.add(new Waypoint(name, FindStore.worldName(), dimension, x, y, z));
        Config.markDirty();
    }

    /** Moves/renames the waypoint at an old spot (if any), otherwise adds a new one. */
    public static void replace(String dimension, int oldX, int oldZ, String name, int x, int y, int z) {
        String server = FindStore.worldName();
        ALL.removeIf(w -> w.server().equals(server) && w.dimension().equals(dimension) && w.x() == oldX && w.z() == oldZ);
        add(name, dimension, x, y, z);
    }

    public static void remove(String dimension, int x, int z) {
        String server = FindStore.worldName();
        if (ALL.removeIf(w -> w.server().equals(server) && w.dimension().equals(dimension) && w.x() == x && w.z() == z)) Config.markDirty();
    }

    public static List<Waypoint> current(String dimension) {
        String server = FindStore.worldName();
        return ALL.stream().filter(w -> w.server().equals(server) && w.dimension().equals(dimension)).toList();
    }

    public static JsonElement toJson() {
        JsonArray a = new JsonArray();
        for (Waypoint w : ALL) {
            JsonObject o = new JsonObject();
            o.addProperty("name", w.name());
            o.addProperty("server", w.server());
            o.addProperty("dimension", w.dimension());
            o.addProperty("x", w.x());
            o.addProperty("y", w.y());
            o.addProperty("z", w.z());
            a.add(o);
        }
        return a;
    }

    public static void fromJson(JsonElement e) {
        ALL.clear();
        for (JsonElement x : e.getAsJsonArray()) {
            JsonObject o = x.getAsJsonObject();
            ALL.add(new Waypoint(o.get("name").getAsString(), o.get("server").getAsString(), o.get("dimension").getAsString(),
                o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt()));
        }
    }
}
