package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;

/** Hides screen clutter: hurt shake, fire, totem pop animation, pumpkin / vignette overlays, boss bars, scoreboard. */
public class NoRender extends Module {
    public static NoRender INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();

    public final Setting<Boolean> hurtCam = sg.add(new BoolSetting.Builder().name("hurt-cam").description("No screen shake when you take damage.").defaultValue(true).build());
    public final Setting<Boolean> fire = sg.add(new BoolSetting.Builder().name("fire-overlay").description("No fire on your screen while burning.").defaultValue(true).build());
    public final Setting<Boolean> totem = sg.add(new BoolSetting.Builder().name("totem-animation").description("No big totem in your face when one pops.").defaultValue(true).build());
    public final Setting<Boolean> overlays = sg.add(new BoolSetting.Builder().name("screen-overlays").description("Pumpkin, vignette, portal swirl, powder snow, spyglass.").defaultValue(true).build());
    public final Setting<Boolean> bossBar = sg.add(new BoolSetting.Builder().name("boss-bar").defaultValue(false).build());
    public final Setting<Boolean> scoreboard = sg.add(new BoolSetting.Builder().name("scoreboard").defaultValue(false).build());
    public final Setting<Boolean> effects = sg.add(new BoolSetting.Builder().name("potion-icons").description("Effect icons in the top right.").defaultValue(false).build());

    public NoRender() {
        super(Category.Render, "no-render", "Hides hurt shake, fire, totem animation, overlays and other screen clutter.");
        INSTANCE = this;
    }

    public static boolean hide(Setting<Boolean> s) {
        return INSTANCE != null && INSTANCE.isActive() && s.get();
    }
}
