package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

public class ESP extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgColors = settings.createGroup("Colors");

    private final Setting<Boolean> players = sgGeneral.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> hostiles = sgGeneral.add(new BoolSetting.Builder().name("hostiles").defaultValue(true).build());
    private final Setting<Boolean> passives = sgGeneral.add(new BoolSetting.Builder().name("passives").defaultValue(false).build());
    private final Setting<Boolean> items = sgGeneral.add(new BoolSetting.Builder().name("items").defaultValue(false).build());
    private final Setting<Boolean> others = sgGeneral.add(new BoolSetting.Builder().name("others").description("Item frames, armor stands, minecarts, boats...").defaultValue(false).build());
    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder().name("range").defaultValue(256).min(8).sliderMax(512).build());
    private final Setting<ShapeMode> shape = sgGeneral.add(new EnumSetting.Builder<ShapeMode>().name("shape-mode").defaultValue(ShapeMode.Lines).build());

    private final Setting<SettingColor> playerColor = sgColors.add(new ColorSetting.Builder().name("player").defaultValue(new SettingColor(255, 60, 60, 255)).build());
    private final Setting<SettingColor> friendColor = sgColors.add(new ColorSetting.Builder().name("friend").defaultValue(new SettingColor(60, 220, 255, 255)).build());
    private final Setting<SettingColor> hostileColor = sgColors.add(new ColorSetting.Builder().name("hostile").defaultValue(new SettingColor(255, 140, 0, 255)).build());
    private final Setting<SettingColor> passiveColor = sgColors.add(new ColorSetting.Builder().name("passive").defaultValue(new SettingColor(80, 255, 80, 255)).build());
    private final Setting<SettingColor> itemColor = sgColors.add(new ColorSetting.Builder().name("item").defaultValue(new SettingColor(255, 255, 120, 255)).build());
    private final Setting<SettingColor> otherColor = sgColors.add(new ColorSetting.Builder().name("other").defaultValue(new SettingColor(200, 200, 200, 255)).build());

    private int count;

    public ESP() {
        super(Category.Render, "esp", "Draws boxes around entities through walls.");
    }

    SettingColor colorFor(Entity e) {
        return switch (EntityFilter.kind(e)) {
            case PLAYER -> players.get() ? playerColor.get() : null;
            case FRIEND -> players.get() ? friendColor.get() : null;
            case HOSTILE -> hostiles.get() ? hostileColor.get() : null;
            case PASSIVE -> passives.get() ? passiveColor.get() : null;
            case ITEM -> items.get() ? itemColor.get() : null;
            case OTHER -> others.get() ? otherColor.get() : null;
        };
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;
        count = 0;
        double r2 = range.get() * (double) range.get();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (EntityFilter.isSelf(e) || e.distanceToSqr(mc.player) > r2) continue;
            SettingColor c = colorFor(e);
            if (c == null) continue;
            double dx = Mth.lerp(event.tickDelta, e.xOld, e.getX()) - e.getX();
            double dy = Mth.lerp(event.tickDelta, e.yOld, e.getY()) - e.getY();
            double dz = Mth.lerp(event.tickDelta, e.zOld, e.getZ()) - e.getZ();
            AABB box = e.getBoundingBox().move(dx, dy, dz);
            SettingColor side = c.copy();
            side.a = Math.max(0, c.a / 5);
            event.renderer.box(box, side, c, shape.get(), 0);
            count++;
        }
    }

    @Override
    public String getInfoString() { return String.valueOf(count); }
}
