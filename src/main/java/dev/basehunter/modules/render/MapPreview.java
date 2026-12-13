package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.IntSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;
import dev.basehunter.util.maps.MapCache;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.List;

/** Shows the picture of a filled map when you hover over it in any inventory, chest or shop menu. */
public class MapPreview extends Module {
    public static MapPreview INSTANCE;

    private final SettingGroup sg = settings.getDefaultGroup();

    public final Setting<Integer> size = sg.add(new IntSetting.Builder().name("size")
        .description("Preview size in pixels.").defaultValue(128).range(32, 512).sliderRange(32, 256).build());
    public final Setting<Boolean> shiftEnlarge = sg.add(new BoolSetting.Builder().name("shift-to-enlarge")
        .description("Hold Shift while hovering to show a bigger preview.").defaultValue(true).build());
    public final Setting<Integer> enlargedSize = sg.add(new IntSetting.Builder().name("enlarged-size")
        .description("Size while holding Shift. Shrinks to fit the screen.").defaultValue(256).range(32, 512).sliderRange(64, 512).visible(shiftEnlarge::get).build());
    public final Setting<Integer> opacity = sg.add(new IntSetting.Builder().name("opacity")
        .description("Percent.").defaultValue(100).range(10, 100).build());
    public final Setting<Boolean> frame = sg.add(new BoolSetting.Builder().name("frame").defaultValue(true).build());
    public final Setting<Boolean> infoLines = sg.add(new BoolSetting.Builder().name("info-lines")
        .description("Map ID, zoom and whether it's locked (unlocked map art can still change after you buy it).").defaultValue(true).build());
    public final Setting<Boolean> cache = sg.add(new BoolSetting.Builder().name("remember-maps")
        .description("Saves every map picture the server sends, so previews still work when it stops sending them (auction house, far away item frames).").defaultValue(true).build());

    public MapPreview() {
        super(Category.Render, "map-preview", "Hover over a map in any inventory to see its picture. Hold Shift to enlarge.");
        INSTANCE = this;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isActive();
    }

    public int previewSize() {
        int s = shiftEnlarge.get() && mc.hasShiftDown() ? enlargedSize.get() : size.get();
        int max = mc.getWindow().getGuiScaledHeight() - 60;
        return Math.max(32, Math.min(s, Math.max(32, max)));
    }

    /** Called from the item tooltip callback. */
    public static void addInfo(ItemStack stack, List<Component> lines) {
        if (!on() || !INSTANCE.infoLines.get() || !(stack.getItem() instanceof MapItem)) return;
        MapId id = stack.get(DataComponents.MAP_ID);
        if (id == null) return;
        var mc = INSTANCE.mc;
        lines.add(Component.literal("Map #" + id.id()).withStyle(ChatFormatting.GRAY));
        MapItemSavedData live = mc.level == null ? null : MapItem.getSavedData(id, mc.level);
        MapCache.Entry cached = live == null ? MapCache.get(id) : null;
        if (live != null || cached != null) {
            byte scale = live != null ? live.scale : cached.scale();
            boolean locked = live != null ? live.locked : cached.locked();
            lines.add(Component.literal("Zoom: 1:" + (1 << scale)).withStyle(ChatFormatting.GRAY));
            lines.add(locked
                ? Component.literal("Locked ✔ (can't change)").withStyle(ChatFormatting.GREEN)
                : Component.literal("Not locked ⚠ (picture can still change)").withStyle(ChatFormatting.YELLOW));
            if (cached != null) lines.add(Component.literal("Remembered picture, may be outdated").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (INSTANCE.shiftEnlarge.get() && !mc.hasShiftDown())
            lines.add(Component.literal("Hold Shift to enlarge").withStyle(ChatFormatting.DARK_GRAY));
    }
}
