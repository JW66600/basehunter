package dev.basehunter.module;

import com.google.gson.*;
import dev.basehunter.BaseHunter;
import dev.basehunter.settings.Setting;
import dev.basehunter.util.Friends;
import dev.basehunter.util.Waypoints;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Saves modules, binds, settings, friends and waypoints to config/basehunter.json. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static boolean dirty, loading;

    private Config() {}

    public static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("basehunter.json"); }

    public static void markDirty() { if (!loading) dirty = true; }

    public static void saveIfDirty() { if (dirty) save(); }

    public static void save() {
        dirty = false;
        try {
            JsonObject root = new JsonObject();
            JsonObject mods = new JsonObject();
            for (Module m : Modules.get().getAll()) {
                JsonObject o = new JsonObject();
                o.addProperty("active", m.isActive());
                o.addProperty("key", m.keybind);
                o.addProperty("hold", m.holdMode);
                o.addProperty("arraylist", m.showInArrayList);
                JsonObject s = new JsonObject();
                for (Setting<?> st : m.settings.all()) s.add(st.name, st.toJson());
                o.add("settings", s);
                mods.add(m.name, o);
            }
            root.add("modules", mods);
            root.add("friends", Friends.toJson());
            root.add("waypoints", Waypoints.toJson());
            root.addProperty("guiKey", BaseHunter.guiKey);
            root.addProperty("prefix", BaseHunter.prefix);
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            BaseHunter.LOG.error("Failed to save config", e);
        }
    }

    public static void load() {
        if (!Files.exists(file())) {
            // First run: sensible defaults on.
            for (String n : new String[]{"hud", "waypoints", "auto-sprint"}) {
                Module m = Modules.get().get(n);
                if (m != null && !m.isActive()) m.toggle();
            }
            return;
        }
        loading = true;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("guiKey")) BaseHunter.guiKey = root.get("guiKey").getAsInt();
            if (root.has("prefix")) BaseHunter.prefix = root.get("prefix").getAsString();
            if (root.has("friends")) Friends.fromJson(root.get("friends"));
            if (root.has("waypoints")) Waypoints.fromJson(root.get("waypoints"));
            JsonObject mods = root.getAsJsonObject("modules");
            if (mods != null) for (Module m : Modules.get().getAll()) {
                JsonObject o = mods.getAsJsonObject(m.name);
                if (o == null) continue;
                if (o.has("key")) m.keybind = o.get("key").getAsInt();
                if (o.has("hold")) m.holdMode = o.get("hold").getAsBoolean();
                if (o.has("arraylist")) m.showInArrayList = o.get("arraylist").getAsBoolean();
                JsonObject s = o.getAsJsonObject("settings");
                if (s != null) for (Setting<?> st : m.settings.all()) {
                    if (!s.has(st.name)) continue;
                    try { st.fromJson(s.get(st.name)); } catch (Exception ex) { BaseHunter.LOG.warn("Bad value for {}.{}", m.name, st.name); }
                }
                if (o.has("active") && o.get("active").getAsBoolean() && !m.isActive()) m.toggle();
            }
        } catch (Exception e) {
            BaseHunter.LOG.error("Failed to load config", e);
        } finally {
            loading = false;
        }
    }
}
