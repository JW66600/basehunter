package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

/**
 * Master switch and shared style for the HUD. The pieces themselves live in the HUD category; open the HUD
 * editor (button in the menu, or .hud) to move and resize them.
 */
public class HudModule extends Module {
    private final SettingGroup sgStyle = settings.getDefaultGroup();
    public final Setting<SettingColor> accent = sgStyle.add(new ColorSetting.Builder().name("accent").description("Highlight colour used by every HUD element.").defaultValue(new SettingColor(240, 240, 240, 255)).build());
    public final Setting<Boolean> background = sgStyle.add(new BoolSetting.Builder().name("background").description("Dark rounded cards behind elements.").defaultValue(true).build());
    public final Setting<Integer> bgOpacity = sgStyle.add(new IntSetting.Builder().name("background-opacity").defaultValue(150).range(0, 255).visible(background::get).build());
    public final Setting<Integer> corner = sgStyle.add(new IntSetting.Builder().name("corner-radius").defaultValue(4).range(0, 8).visible(background::get).build());
    public final Setting<Boolean> outline = sgStyle.add(new BoolSetting.Builder().name("outline").description("Faint border around cards.").defaultValue(true).visible(background::get).build());
    public final Setting<Boolean> accentBar = sgStyle.add(new BoolSetting.Builder().name("accent-line").description("Thin accent line along the top of each card.").defaultValue(false).visible(background::get).build());
    public final Setting<Boolean> shadow = sgStyle.add(new BoolSetting.Builder().name("text-shadow").defaultValue(true).build());
    public final Setting<Boolean> hideInDebug = sgStyle.add(new BoolSetting.Builder().name("hide-with-f3").description("Hide the HUD while the F3 screen is open.").defaultValue(true).build());

    public HudModule() {
        super(Category.Hud, "hud", "Master switch and style for the HUD. Use Edit HUD to drag and resize elements.");
        showInArrayList = false;
    }
}
