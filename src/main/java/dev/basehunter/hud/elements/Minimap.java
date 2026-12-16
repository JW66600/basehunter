package dev.basehunter.hud.elements;

import dev.basehunter.gui.Theme;
import dev.basehunter.hud.HudElement;
import dev.basehunter.module.Modules;
import dev.basehunter.modules.base.BaseFinder;
import dev.basehunter.modules.base.ChunkTracker;
import dev.basehunter.settings.*;
import dev.basehunter.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;

/**
 * Base hunting radar: chunks around you coloured by Chunk Tracker / your search history (red new, green old,
 * orange old gen, purple activity), base finds, waypoints and players. North up, or rotating with you.
 */
public class Minimap extends HudElement {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> sizeSetting = sg.add(new IntSetting.Builder().name("size").defaultValue(90).range(50, 200).build());
    private final Setting<Integer> range = sg.add(new IntSetting.Builder().name("chunk-range").description("Chunks from you to the edge.").defaultValue(12).range(4, 48).build());
    private final Setting<Boolean> rotate = sg.add(new BoolSetting.Builder().name("rotate").description("Turn with you instead of north-up.").defaultValue(false).build());
    private final Setting<Boolean> explored = sg.add(new BoolSetting.Builder().name("explored-chunks").defaultValue(true).build());
    private final Setting<Boolean> players = sg.add(new BoolSetting.Builder().name("players").defaultValue(true).build());
    private final Setting<Boolean> finds = sg.add(new BoolSetting.Builder().name("finds").defaultValue(true).build());
    private final Setting<Boolean> coords = sg.add(new BoolSetting.Builder().name("coords-below").defaultValue(true).build());

    public Minimap() { super("minimap", "Radar of chunks (new/old/activity), base finds, waypoints and players around you.", 0, 0.5, false); }

    @Override
    public boolean draw(GuiGraphicsExtractor g, float pt) {
        int S = sizeSetting.get();
        int extra = coords.get() ? 11 : 0;
        size(S, S + extra);
        Theme.rrect(g, 0, 0, S, S, 6, 0xD009090B);
        Theme.rborder(g, 0, 0, S, S, 6, 0x30FFFFFF);
        double px = Mth.lerp(pt, mc.player.xOld, mc.player.getX()), pz = Mth.lerp(pt, mc.player.zOld, mc.player.getZ());
        float yaw = mc.player.getYRot();
        int r = range.get();
        double scale = (S / 2.0 - 3) / (r * 16.0); // pixels per block
        double rot = rotate.get() ? Math.toRadians(-yaw + 180) : 0;
        double cos = Math.cos(rot), sin = Math.sin(rot);
        g.enableScissor(2, 2, S - 2, S - 2);
        ChunkTracker ct = Modules.get().get(ChunkTracker.class);
        int pcx = Mth.floor(px) >> 4, pcz = Mth.floor(pz) >> 4;
        double cell = 16 * scale;
        int cs = Math.max(1, (int) Math.ceil(cell));
        for (int cx = pcx - r - 1; cx <= pcx + r + 1; cx++) for (int cz = pcz - r - 1; cz <= pcz + r + 1; cz++) {
            long k = ChunkPos.pack(cx, cz);
            int col = 0;
            if (ct != null && ct.isActive()) {
                if (ct.hasActivity(cx, cz)) col = 0xB0FFFFFF;
                else if (ct.isOldGen(cx, cz)) col = 0x90969696;
                else {
                    var st = ct.getState(cx, cz);
                    if (st == ChunkTracker.State.NEW) col = 0x805A5A5A;
                    else if (st == ChunkTracker.State.OLD) col = 0x80C8C8C8;
                }
            }
            if (col == 0) {
                Byte f = ChunkHistory.chunks().get(k);
                if (f != null) {
                    if ((f & ChunkHistory.ACTIVITY) != 0) col = 0x90FFFFFF;
                    else if ((f & ChunkHistory.NEW) != 0) col = 0x605A5A5A;
                    else if ((f & ChunkHistory.OLD) != 0) col = 0x60C8C8C8;
                    else if (explored.get()) col = 0x20FFFFFF;
                }
            }
            if (col == 0) continue;
            int[] p = map(cx * 16 + 8, cz * 16 + 8, px, pz, scale, cos, sin, S);
            g.fill(p[0] - cs / 2, p[1] - cs / 2, p[0] - cs / 2 + cs, p[1] - cs / 2 + cs, col);
        }
        String dim = Dims.name(mc.level);
        for (Waypoints.Waypoint w : Waypoints.current(dim)) {
            int[] p = clampEdge(map(w.x(), w.z(), px, pz, scale, cos, sin, S), S);
            g.fill(p[0] - 2, p[1] - 2, p[0] + 2, p[1] + 2, 0xFFF4F4F5);
        }
        if (finds.get()) for (FindStore.Find f : FindStore.FINDS) {
            if (!f.dimension().equals(dim)) continue;
            int[] p = clampEdge(map(f.x(), f.z(), px, pz, scale, cos, sin, S), S);
            dev.basehunter.util.BaseMarks.Status st = dev.basehunter.util.BaseMarks.statusOf(f);
            int col = st != null ? st.argb : f.score() >= 400 ? 0xFF6A6A6A : f.score() >= 150 ? 0xFFE6E6E6 : 0xFFD8D8D8;
            for (int i = 0; i <= 2; i++) g.fill(p[0] - i, p[1] - 2 + i, p[0] + i + 1, p[1] - 1 + i, col);
            for (int i = 0; i < 2; i++) g.fill(p[0] - 1 + i, p[1] + 1 + i, p[0] + 2 - i, p[1] + 2 + i, col);
        }
        if (players.get()) for (Player o : mc.level.players()) {
            if (o == mc.player || FakeEntities.is(o)) continue;
            int[] p = map(o.getX(), o.getZ(), px, pz, scale, cos, sin, S);
            g.fill(p[0] - 1, p[1] - 1, p[0] + 2, p[1] + 2, Friends.isFriend(o) ? 0xFFD8D8D8 : 0xFF6A6A6A);
        }
        g.disableScissor();
        // you
        double a = rotate.get() ? Math.PI : Math.toRadians(yaw);
        int c = S / 2;
        for (int i = -3; i <= 3; i++) {
            double t = i / 3.0;
            int x = (int) Math.round(c - Math.sin(a) * t * 3), y = (int) Math.round(c + Math.cos(a) * t * 3);
            int w2 = (int) Math.round((1 - (t + 1) / 2) * 2);
            g.fill(x - w2, y - w2, x + w2 + 1, y + w2 + 1, 0xFFF4F4F5);
        }
        // north marker
        int[] n = clampEdge(new int[]{(int) (c + (-sin) * S), (int) (c - cos * S)}, S);
        g.text(font(), "N", n[0] - 2, n[1] - 4, 0xFFFFFFFF, true);
        if (coords.get()) {
            String s = Mth.floor(px) + ", " + Mth.floor(pz);
            text(g, s, (S - tw(s)) / 2, S + 2, 0xFFA1A1A6);
        }
        return true;
    }

    private static int[] map(double bx, double bz, double px, double pz, double scale, double cos, double sin, int S) {
        double dx = (bx - px) * scale, dz = (bz - pz) * scale;
        double rx = dx * cos - dz * sin, rz = dx * sin + dz * cos;
        return new int[]{(int) Math.round(S / 2.0 + rx), (int) Math.round(S / 2.0 + rz)};
    }

    private static int[] clampEdge(int[] p, int S) {
        return new int[]{Math.max(5, Math.min(S - 5, p[0])), Math.max(5, Math.min(S - 5, p[1]))};
    }
}
