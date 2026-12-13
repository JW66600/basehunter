package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

public class Tracers extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> players = sgGeneral.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> hostiles = sgGeneral.add(new BoolSetting.Builder().name("hostiles").defaultValue(false).build());
    private final Setting<Boolean> passives = sgGeneral.add(new BoolSetting.Builder().name("passives").defaultValue(false).build());
    private final Setting<Boolean> items = sgGeneral.add(new BoolSetting.Builder().name("items").defaultValue(false).build());
    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder().name("range").defaultValue(512).min(8).sliderMax(1024).build());
    private final Setting<Boolean> distanceColor = sgGeneral.add(new BoolSetting.Builder()
        .name("distance-colors").description("Red when close, green when far (players only).").defaultValue(true).build());
    private final Setting<SettingColor> playerColor = sgGeneral.add(new ColorSetting.Builder().name("player-color").defaultValue(new SettingColor(255, 60, 60, 255)).build());
    private final Setting<SettingColor> friendColor = sgGeneral.add(new ColorSetting.Builder().name("friend-color").defaultValue(new SettingColor(60, 220, 255, 255)).build());
    private final Setting<SettingColor> mobColor = sgGeneral.add(new ColorSetting.Builder().name("mob-color").defaultValue(new SettingColor(255, 140, 0, 200)).build());
    private final Setting<SettingColor> itemColor = sgGeneral.add(new ColorSetting.Builder().name("item-color").defaultValue(new SettingColor(255, 255, 120, 200)).build());

    public Tracers() {
        super(Category.Render, "tracers", "Draws lines to entities.");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || mc.player == null) return;
        double r2 = range.get() * (double) range.get();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            if (EntityFilter.isSelf(e) || e.distanceToSqr(mc.player) > r2) continue;
            SettingColor c = switch (EntityFilter.kind(e)) {
                case PLAYER -> players.get() ? (distanceColor.get() ? byDistance(Math.sqrt(e.distanceToSqr(mc.player))) : playerColor.get()) : null;
                case FRIEND -> players.get() ? friendColor.get() : null;
                case HOSTILE -> hostiles.get() ? mobColor.get() : null;
                case PASSIVE -> passives.get() ? mobColor.get() : null;
                case ITEM -> items.get() ? itemColor.get() : null;
                default -> null;
            };
            if (c == null) continue;
            double x = Mth.lerp(event.tickDelta, e.xOld, e.getX());
            double y = Mth.lerp(event.tickDelta, e.yOld, e.getY()) + e.getBbHeight() / 2;
            double z = Mth.lerp(event.tickDelta, e.zOld, e.getZ());
            event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, x, y, z, c);
        }
    }

    private static SettingColor byDistance(double d) {
        double t = Math.min(1, d / 64.0);
        return new SettingColor((int) (255 * (1 - t)), (int) (255 * t), 40, 255);
    }
}
