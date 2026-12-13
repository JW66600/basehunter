package dev.basehunter.util;

import net.minecraft.world.level.ChunkPos;

import java.util.*;

/**
 * Looks through your search history for places worth a closer look:
 * islands of old (already visited) chunks surrounded by new ones, long thin old-chunk trails, and
 * clusters of chunks where blocks were recently removed. The more new terrain around an old patch,
 * the less likely it's just a well-travelled area and the more likely someone lived there.
 */
public final class Hotspots {
    public record Spot(int x, int z, int chunks, double newRatio, int activity, String kind, double score) {}

    private Hotspots() {}

    public static List<Spot> analyze(Map<Long, Byte> map, int spawnExclusion) {
        Set<Long> visited = new HashSet<>();
        List<Spot> out = new ArrayList<>();
        int[][] n4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (var e : map.entrySet()) {
            long start = e.getKey();
            byte f = e.getValue();
            boolean old = (f & ChunkHistory.OLD) != 0 && (f & ChunkHistory.NEW) == 0;
            boolean act = (f & ChunkHistory.ACTIVITY) != 0;
            if ((!old && !act) || visited.contains(start)) continue;
            // flood fill old / activity chunks
            Deque<Long> q = new ArrayDeque<>();
            List<Long> comp = new ArrayList<>();
            q.add(start);
            visited.add(start);
            while (!q.isEmpty() && comp.size() < 2000) {
                long k = q.poll();
                comp.add(k);
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                for (int[] d : n4) {
                    long nk = ChunkPos.pack(cx + d[0], cz + d[1]);
                    if (visited.contains(nk)) continue;
                    Byte nf = map.get(nk);
                    if (nf == null) continue;
                    boolean nOld = (nf & ChunkHistory.OLD) != 0 && (nf & ChunkHistory.NEW) == 0;
                    if (nOld || (nf & ChunkHistory.ACTIVITY) != 0) { visited.add(nk); q.add(nk); }
                }
            }
            if (comp.size() > 600) continue; // a huge old region is spawn or a highway, not a base
            int border = 0, borderNew = 0, activity = 0;
            long sx = 0, sz = 0;
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            Set<Long> compSet = new HashSet<>(comp);
            for (long k : comp) {
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                sx += cx; sz += cz;
                minX = Math.min(minX, cx); maxX = Math.max(maxX, cx); minZ = Math.min(minZ, cz); maxZ = Math.max(maxZ, cz);
                if ((map.get(k) & ChunkHistory.ACTIVITY) != 0) activity++;
                for (int[] d : n4) {
                    long nk = ChunkPos.pack(cx + d[0], cz + d[1]);
                    if (compSet.contains(nk)) continue;
                    Byte nf = map.get(nk);
                    if (nf == null) continue;
                    border++;
                    if ((nf & ChunkHistory.NEW) != 0) borderNew++;
                }
            }
            int bx = (int) (sx * 16 / comp.size()) + 8, bz = (int) (sz * 16 / comp.size()) + 8;
            if ((long) bx * bx + (long) bz * bz < (long) spawnExclusion * spawnExclusion) continue;
            double ratio = border == 0 ? 0 : borderNew / (double) border;
            int w = maxX - minX + 1, h = maxZ - minZ + 1;
            boolean trail = comp.size() >= 6 && Math.max(w, h) >= 4 * Math.min(w, h) || comp.size() >= 6 && comp.size() < 0.35 * w * h;
            if (activity == 0 && ratio < 0.5) continue;
            if (activity == 0 && comp.size() < 2 && !trail) continue;
            String kind = activity >= 2 ? "Activity cluster" : trail ? "Old-chunk trail" : "Old island";
            double score = Math.sqrt(comp.size()) * (0.5 + ratio * 2) + activity * 3 + (trail ? 2 : 0);
            out.add(new Spot(bx, bz, comp.size(), ratio, activity, kind, score));
        }
        out.sort(Comparator.comparingDouble(s -> -s.score));
        return out.size() > 25 ? new ArrayList<>(out.subList(0, 25)) : out;
    }
}
