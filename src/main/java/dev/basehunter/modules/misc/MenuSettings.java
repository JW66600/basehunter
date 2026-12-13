package dev.basehunter.modules.misc;

import dev.basehunter.BaseHunter;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Look and feel of the menu. Turn it off to go back to the default style. */
public class MenuSettings extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    public final KeybindSetting openKey = sg.add(new KeybindSetting.Builder().name("open-key").description("Key that opens this menu.")
        .defaultValue(org.lwjgl.glfw.GLFW.GLFW_KEY_X).onChanged(v -> { if (v != null && v > 0) BaseHunter.guiKey = v; }).build());
    public final Setting<SettingColor> accent = sg.add(new ColorSetting.Builder().name("accent").description("Colour of selections, switches and sliders.").defaultValue(new SettingColor(244, 244, 245, 255)).build());
    public final Setting<Integer> opacity = sg.add(new IntSetting.Builder().name("window-opacity").defaultValue(230).range(120, 255).build());
    public final Setting<Boolean> blur = sg.add(new BoolSetting.Builder().name("blur").description("Blur the game behind the menu.").defaultValue(true).build());
    public final Setting<Boolean> sounds = sg.add(new BoolSetting.Builder().name("click-sounds").defaultValue(true).build());
    public final Setting<Double> animSpeed = sg.add(new DoubleSetting.Builder().name("animation-speed").description("1 = normal, higher is snappier.").defaultValue(1).range(0.3, 4).build());
    public final Setting<Boolean> descriptions = sg.add(new BoolSetting.Builder().name("card-descriptions").description("Show the short description under each module name.").defaultValue(true).build());

    public MenuSettings() {
        super(Category.Misc, "menu", "Menu style: accent colour, blur, opacity, animations, click sounds and the open key.");
        showInArrayList = false;
        enabledByDefault = true;
    }

    private static MenuSettings get() {
        MenuSettings m = Modules.get().get(MenuSettings.class);
        return m != null && m.isActive() ? m : null;
    }

    public static int accentColor() { MenuSettings m = get(); return m == null ? 0xFFF4F4F5 : m.accent.get().getPacked() | 0xFF000000; }

    /** Black or white, whichever reads better on the accent. */
    public static int onAccent() {
        int c = accentColor();
        double lum = (0.299 * (c >> 16 & 255) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255)) / 255;
        return lum > 0.55 ? 0xFF09090B : 0xFFF4F4F5;
    }

    public static int windowAlpha() { MenuSettings m = get(); return m == null ? 0xE6 : m.opacity.get(); }
    public static boolean blurOn() { MenuSettings m = get(); return m == null || m.blur.get(); }
    public static float speed() { MenuSettings m = get(); return m == null ? 1f : m.animSpeed.get().floatValue(); }
    public static boolean showDescriptions() { MenuSettings m = get(); return m == null || m.descriptions.get(); }

    public static void click(float pitch) {
        MenuSettings m = get();
        if (m == null || !m.sounds.get()) return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.25f));
    }

    /** Keeps the open-key setting and the saved gui key in step after the config loads. */
    public static void syncKey() {
        MenuSettings m = Modules.get().get(MenuSettings.class);
        if (m == null) return;
        int def = org.lwjgl.glfw.GLFW.GLFW_KEY_X;
        // An older config may have a custom key saved with .guikey: keep it.
        if (m.openKey.get() == def && BaseHunter.guiKey != def && BaseHunter.guiKey > 0) m.openKey.set(BaseHunter.guiKey);
        else if (m.openKey.get() > 0) BaseHunter.guiKey = m.openKey.get();
    }
}
