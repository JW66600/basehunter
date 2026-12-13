package dev.basehunter.modules.movement;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;

/** Full speed while eating, drinking, blocking or drawing a bow, and through cobwebs / berry bushes / powder snow. */
public class NoSlow extends Module {
    public static NoSlow INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> items = sg.add(new BoolSetting.Builder().name("using-items").description("Eating, drinking, shields, bows.").defaultValue(true).build());
    private final Setting<Boolean> webs = sg.add(new BoolSetting.Builder().name("cobwebs").description("Also cobwebs, berry bushes and powder snow.").defaultValue(true).build());

    public NoSlow() {
        super(Category.Movement, "no-slow", "No slowdown from using items or walking through cobwebs.");
        INSTANCE = this;
    }

    public static boolean items() { return INSTANCE != null && INSTANCE.isActive() && INSTANCE.items.get(); }
    public static boolean webs() { return INSTANCE != null && INSTANCE.isActive() && INSTANCE.webs.get(); }
}
