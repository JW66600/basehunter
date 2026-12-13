package dev.basehunter.settings;

import java.util.ArrayList;
import java.util.List;

public class Settings {
    public final List<SettingGroup> groups = new ArrayList<>();

    public SettingGroup getDefaultGroup() { return createGroup("General"); }

    public SettingGroup createGroup(String name) {
        for (SettingGroup g : groups) if (g.name.equals(name)) return g;
        SettingGroup g = new SettingGroup(name);
        groups.add(g);
        return g;
    }

    public Setting<?> get(String name) {
        for (SettingGroup g : groups) for (Setting<?> s : g.settings) if (s.name.equalsIgnoreCase(name)) return s;
        return null;
    }

    public List<Setting<?>> all() {
        List<Setting<?>> l = new ArrayList<>();
        for (SettingGroup g : groups) l.addAll(g.settings);
        return l;
    }
}
