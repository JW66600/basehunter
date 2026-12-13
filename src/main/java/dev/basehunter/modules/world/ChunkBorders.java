package dev.basehunter.modules.world;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

/** Chunk boundaries: corner pillars of nearby chunks and a grid on the walls of the chunk you're in. */
public class ChunkBorders extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> radius = sg.add(new IntSetting.Builder().name("chunk-radius").defaultValue(1).range(0, 4).build());
    private final Setting<Boolean> grid = sg.add(new BoolSetting.Builder().name("wall-grid").description("Grid lines every 2 blocks on the current chunk's walls.").defaultValue(true).build());
    private final Setting<Boolean> regions = sg.add(new BoolSetting.Builder().name("region-borders").description("Highlight region file (32x32 chunk) borders in red.").defaultValue(false).build());
    private final Setting<SettingColor> current = sg.add(new ColorSetting.Builder().name("current-color").defaultValue(new SettingColor(255, 255, 255, 180)).build());
    private final Setting<SettingColor> neighbour = sg.add(new ColorSetting.Builder().name("neighbour-color").defaultValue(new SettingColor(255, 210, 60, 120)).build());

    public ChunkBorders() { super(Category.World, "chunk-borders", "Shows chunk and region borders around you."); }

    @EventHandler
    private void onRender(Render3DEvent e) {
        int cx = mc.player.blockPosition().getX() >> 4, cz = mc.player.blockPosition().getZ() >> 4;
        double py = mc.player.getY();
        double y1 = Math.max(mc.level.getMinY(), py - 32), y2 = Math.min(mc.level.getMaxY(), py + 32);
        int r = radius.get();
        for (int x = cx - r; x <= cx + r + 1; x++) for (int z = cz - r; z <= cz + r + 1; z++) {
            boolean corner = (x == cx || x == cx + 1) && (z == cz || z == cz + 1);
            boolean region = regions.get() && (x % 32 == 0 || z % 32 == 0);
            var col = region ? new SettingColor(255, 60, 60, 200) : corner ? current.get() : neighbour.get();
            e.renderer.line(x * 16, y1, z * 16, x * 16, y2, z * 16, col);
        }
        if (grid.get()) {
            double bx = cx * 16, bz = cz * 16;
            var col = current.get();
            var faint = new SettingColor(col.r, col.g, col.b, Math.max(20, col.a / 3));
            for (int y = (int) Math.ceil(y1 / 2) * 2; y <= y2; y += 2) {
                var c = y % 16 == 0 ? col : faint;
                e.renderer.line(bx, y, bz, bx + 16, y, bz, c);
                e.renderer.line(bx, y, bz + 16, bx + 16, y, bz + 16, c);
                e.renderer.line(bx, y, bz, bx, y, bz + 16, c);
                e.renderer.line(bx + 16, y, bz, bx + 16, y, bz + 16, c);
            }
            for (int i = 2; i < 16; i += 2) {
                e.renderer.line(bx + i, y1, bz, bx + i, y2, bz, faint);
                e.renderer.line(bx + i, y1, bz + 16, bx + i, y2, bz + 16, faint);
                e.renderer.line(bx, y1, bz + i, bx, y2, bz + i, faint);
                e.renderer.line(bx + 16, y1, bz + i, bx + 16, y2, bz + i, faint);
            }
        }
    }
}
