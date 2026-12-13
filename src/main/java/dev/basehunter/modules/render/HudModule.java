package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

/** Settings for the on-screen HUD (drawn by HudRenderer). */
public class HudModule extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    public final Setting<Boolean> watermark = sgGeneral.add(new BoolSetting.Builder().name("watermark").defaultValue(true).build());
    public final Setting<Boolean> arrayList = sgGeneral.add(new BoolSetting.Builder().name("module-list").description("Active modules, top right.").defaultValue(true).build());
    public final Setting<Boolean> coords = sgGeneral.add(new BoolSetting.Builder().name("coords").description("Coords with nether/overworld conversion, bottom left.").defaultValue(true).build());
    public final Setting<Boolean> stats = sgGeneral.add(new BoolSetting.Builder().name("base-hunter-stats").description("Finds, nearest base, chunk counts, autopilot.").defaultValue(true).build());
    public final Setting<Boolean> fps = sgGeneral.add(new BoolSetting.Builder().name("fps-and-speed").defaultValue(true).build());
    public final Setting<SettingColor> accent = sgGeneral.add(new ColorSetting.Builder().name("accent").defaultValue(new SettingColor(240, 240, 240, 255)).build());

    public HudModule() {
        super(Category.Render, "hud", "On-screen info: module list, coords, base hunter stats.");
        showInArrayList = false;
    }
}
