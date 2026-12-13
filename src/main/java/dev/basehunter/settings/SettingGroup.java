package dev.basehunter.settings;

import java.util.ArrayList;
import java.util.List;

public class SettingGroup {
    public final String name;
    public final List<Setting<?>> settings = new ArrayList<>();

    public SettingGroup(String name) { this.name = name; }

    public <T, S extends Setting<T>> S add(S setting) {
        settings.add(setting);
        return setting;
    }
}
