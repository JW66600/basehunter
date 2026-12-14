package dev.basehunter.modules.base;

import dev.basehunter.event.*;
import dev.basehunter.hud.Notifications;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.modules.base.HiddenScan.Ev;
import dev.basehunter.modules.base.HiddenScan.Group;
import dev.basehunter.modules.base.HiddenScan.Kind;
import dev.basehunter.modules.base.HiddenScan.Nat;
import dev.basehunter.modules.base.HiddenScan.Sig;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.util.Waypoints;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Hidden base detector. A base doesn't have to be a building: one ender chest in a hole, an obsidian box, a chest
 * buried in stone or a dug room is enough. This reads every loaded chunk block by block (see {@link HiddenScan}),
 * groups nearby evidence into locations, scores each one with diminishing returns per block type, discounts blocks
 * that natural structures generate with, and reports a suspicion tier with the evidence behind it.
 * <p>It only sees chunks your client has loaded. Nothing here can scan unloaded or out-of-range terrain.
 */
public class HiddenBases extends Module {
    public enum Tier {
        None(0), Low(10), Medium(30), High(60), VeryHigh(100);
        public final int min;
        Tier(int min) { this.min = min; }
        public static Tier of(double score) {
            Tier t = None;
            for (Tier x : values()) if (score >= x.min) t = x;
            return t;
        }
        public String label() { return this == VeryHigh ? "very high" : name().toLowerCase(Locale.ROOT); }
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgFilter = settings.createGroup("Filters");
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Tier> reportTier = sgGeneral.add(new EnumSetting.Builder<Tier>().name("report-at")
        .description("Lowest suspicion that gets logged to the Base Map and announced. Low catches lone obsidian and small builds, which are often nothing.").defaultValue(Tier.Medium).build());
    private final Setting<Integer> groupDistance = sgGeneral.add(new IntSetting.Builder().name("group-distance")
        .description("Evidence closer than this (blocks) belongs to the same location.").defaultValue(12).range(3, 48).build());
    private final Setting<Integer> mergeRadius = sgGeneral.add(new IntSetting.Builder().name("merge-radius")
        .description("A location within this many blocks of one already reported updates it instead of creating a new find.").defaultValue(40).range(8, 256).build());
    private final Setting<Integer> spawnRadius = sgGeneral.add(new IntSetting.Builder().name("ignore-spawn-radius")
        .description("Ignore everything this close to 0,0 (overworld blocks; divided by 8 in the nether).").defaultValue(1000).range(0, 100000).sliderRange(0, 10000).build());
    private final Setting<Boolean> cavities = sgGeneral.add(new BoolSetting.Builder().name("dug-spaces")
        .description("Look for box-shaped rooms, straight tunnels and shafts underground. Costs the most CPU.").defaultValue(true).build());
    private final Setting<Integer> budget = sgGeneral.add(new IntSetting.Builder().name("scan-budget-ms")
        .description("Max milliseconds per tick spent scanning. Lower = smoother, higher = faster.").defaultValue(4).range(1, 20).build());
    private final Setting<Boolean> chat = sgGeneral.add(new BoolSetting.Builder().name("chat").defaultValue(true).build());
    private final Setting<Boolean> toast = sgGeneral.add(new BoolSetting.Builder().name("toast").defaultValue(true).build());
    private final Setting<Boolean> waypoint = sgGeneral.add(new BoolSetting.Builder().name("add-waypoint").description("Add a waypoint for high and very high locations.").defaultValue(false).build());

    private final Setting<Boolean> fEnder = sgFilter.add(new BoolSetting.Builder().name("ender-chests").description("Count ender chests.").defaultValue(true).build());
    private final Setting<Boolean> fObsidian = sgFilter.add(new BoolSetting.Builder().name("obsidian").description("Count placed obsidian.").defaultValue(true).build());
    private final Setting<Boolean> fStorage = sgFilter.add(new BoolSetting.Builder().name("storage").description("Count chests, trapped chests, barrels and placed shulkers.").defaultValue(true).build());
    private final Setting<Boolean> fUtility = sgFilter.add(new BoolSetting.Builder().name("utility").description("Count furnaces, crafting tables, anvils, hoppers, brewing stands, portals...").defaultValue(true).build());
    private final Setting<Boolean> fUnderground = sgFilter.add(new BoolSetting.Builder().name("underground").description("Count dug rooms, tunnels, shafts, buried building blocks and the nether roof.").defaultValue(true).build());

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder().name("boxes").description("Box around each location, brighter = more suspicious.").defaultValue(true).build());
    private final Setting<Tier> renderTier = sgRender.add(new EnumSetting.Builder<Tier>().name("show-from").defaultValue(Tier.Low).visible(render::get).build());
    private final Setting<Boolean> renderEvidence = sgRender.add(new BoolSetting.Builder().name("evidence-blocks").description("Outline each piece of evidence too.").defaultValue(true).build());
    private final Setting<Integer> renderRange = sgRender.add(new IntSetting.Builder().name("range").defaultValue(256).range(16, 2048).build());

    /** A scored group of evidence. */
    public record Location(String dim, int x, int y, int z, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                           double score, Tier tier, Group main, List<String> evidence, List<Ev> items, long time) {
        public String type() {
            return switch (main) {
                case ENDER -> "ender stash";
                case OBSIDIAN -> "obsidian build";
                case STORAGE -> "storage";
                case UTILITY -> "utility spot";
                case UNDERGROUND -> "underground";
            };
        }
        public String details() { return tier.label().toUpperCase(Locale.ROOT) + " " + Math.round(score) + " · " + String.join("; ", evidence); }
    }

    private static final class ChunkData { List<Ev> evs; List<Sig> sigs; }

    private final Map<Long, ChunkData> data = new HashMap<>();
    private final ConcurrentLinkedQueue<Long> queue = new ConcurrentLinkedQueue<>();
    private final Set<Long> queued = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> rescanAt = new ConcurrentHashMap<>();
    private final List<Location> locations = new ArrayList<>();
    private final List<Location> reported = new ArrayList<>();
    private final Map<Location, FindStore.Find> reportedFinds = new HashMap<>();
    private boolean dirty;
    private int ticks, chunksScanned;
    private String dimension = "";

    public static HiddenBases INSTANCE;

    public HiddenBases() {
        super(Category.BaseHunting, "hidden-bases",
            "Finds hidden bases block by block: lone ender chests, obsidian boxes, buried chests, dug rooms and tunnels. Gives each spot a suspicion tier with the evidence.");
        INSTANCE = this;
    }

    public List<Location> locations() { return locations; }
    public int chunksScanned() { return chunksScanned; }

    /** Evidence counts per kind across every scanned chunk (for tests and .hidden debug). */
    public String debugSummary() {
        EnumMap<Kind, Integer> n = new EnumMap<>(Kind.class);
        int sigs = 0;
        for (ChunkData d : data.values()) { for (Ev e : d.evs) n.merge(e.kind, 1, Integer::sum); sigs += d.sigs.size(); }
        return "chunks with data=" + data.size() + " evidence=" + n + " signatures=" + sigs + " locations=" + locations.size() + " dim=" + dimension;
    }

    @Override
    public void onActivate() {
        clear();
        queueLoaded();
    }

    @Override
    public void onDeactivate() { clear(); }

    private void clear() {
        data.clear(); queue.clear(); queued.clear(); rescanAt.clear(); locations.clear(); reported.clear(); reportedFinds.clear();
        chunksScanned = 0;
        dirty = false;
    }

    @EventHandler
    private void onLeave(GameLeftEvent e) { clear(); }

    /** Queues every chunk the client has right now (only loaded ones: that's all there is to scan). */
    private void queueLoaded() {
        if (mc.level == null || mc.player == null) return;
        int r = mc.options.renderDistance().get() + 2;
        ChunkPos me = mc.player.chunkPosition();
        List<long[]> order = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
            if (mc.level.hasChunk(me.x() + dx, me.z() + dz)) order.add(new long[]{ChunkPos.pack(me.x() + dx, me.z() + dz), dx * dx + dz * dz});
        order.sort(Comparator.comparingLong(a -> a[1]));
        for (long[] o : order) enqueue(o[0]);
    }

    private void enqueue(long key) { if (queued.add(key)) queue.add(key); }

    @EventHandler
    private void onChunk(ChunkDataEvent e) {
        if (e.chunk() != null) enqueue(e.chunk().getPos().pack());
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive e) {
        if (e.packet instanceof ClientboundBlockUpdatePacket p) touch(p.getPos());
        else if (e.packet instanceof ClientboundSectionBlocksUpdatePacket p) p.runUpdates((pos, st) -> touch(pos));
    }

    /** Something changed in a chunk we have: rescan it once things settle (at most every 3 s). */
    private void touch(BlockPos pos) {
        long k = ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4);
        if (data.containsKey(k)) rescanAt.putIfAbsent(k, System.currentTimeMillis() + 3000);
    }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (mc.level == null || mc.player == null) return;
        String dim = Dims.name(mc.level);
        if (!dim.equals(dimension)) { dimension = dim; clear(); queueLoaded(); }
        ticks++;
        long now = System.currentTimeMillis();
        if (!rescanAt.isEmpty()) {
            rescanAt.entrySet().removeIf(en -> {
                if (en.getValue() > now) return false;
                enqueue(en.getKey());
                return true;
            });
        }
        long until = System.nanoTime() + budget.get() * 1_000_000L;
        while (System.nanoTime() < until) {
            Long key = queue.poll();
            if (key == null) break;
            queued.remove(key);
            LevelChunk c = mc.level.getChunkSource().getChunk(ChunkPos.getX(key), ChunkPos.getZ(key), false);
            if (c == null) continue; // unloaded before we got to it: nothing to read
            try {
                HiddenScan.Result r = HiddenScan.scan(mc.level, c, cavities.get());
                ChunkData d = new ChunkData();
                d.evs = r.evidence();
                d.sigs = r.signatures();
                data.put(key, d);
                chunksScanned++;
                dirty = true;
            } catch (Exception ex) {
                // a chunk unloading mid-read; it will be rescanned if it comes back
            }
        }
        if (data.size() > 40_000) trim();
        if (dirty && ticks % 20 == 0) {
            dirty = false;
            rebuild();
        }
    }

    /** Drops evidence from chunks far away (their locations stay in the find list). */
    private void trim() {
        ChunkPos me = mc.player.chunkPosition();
        data.keySet().removeIf(k -> Math.abs(ChunkPos.getX(k) - me.x()) > 96 || Math.abs(ChunkPos.getZ(k) - me.z()) > 96);
    }

    private boolean allowed(Kind k) {
        return switch (k.group) {
            case ENDER -> fEnder.get();
            case OBSIDIAN -> fObsidian.get();
            case STORAGE -> fStorage.get();
            case UTILITY -> fUtility.get();
            case UNDERGROUND -> fUnderground.get();
        };
    }

    // ---------- grouping and scoring ----------

    private void rebuild() {
        List<Ev> evs = new ArrayList<>();
        List<Sig> sigs = new ArrayList<>();
        for (ChunkData d : data.values()) {
            for (Ev e : d.evs) if (allowed(e.kind)) evs.add(e);
            sigs.addAll(d.sigs);
        }
        List<Location> out = new ArrayList<>();
        for (List<Ev> cluster : cluster(evs, groupDistance.get())) {
            Location l = score(cluster, sigs);
            if (l != null) out.add(l);
        }
        out.sort(Comparator.comparingDouble(Location::score).reversed());
        locations.clear();
        locations.addAll(out);
        for (Location l : out) report(l);
    }

    /** Single-linkage grouping with a spatial hash: evidence within dist (3D) of each other ends up together. */
    static List<List<Ev>> cluster(List<Ev> evs, int dist) {
        int n = evs.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        Map<Long, List<Integer>> cells = new HashMap<>();
        for (int i = 0; i < n; i++) {
            Ev e = evs.get(i);
            cells.computeIfAbsent(cell(Math.floorDiv(e.x, dist), Math.floorDiv(e.y, dist), Math.floorDiv(e.z, dist)), k -> new ArrayList<>()).add(i);
        }
        long d2 = (long) dist * dist;
        for (int i = 0; i < n; i++) {
            Ev e = evs.get(i);
            int gx = Math.floorDiv(e.x, dist), gy = Math.floorDiv(e.y, dist), gz = Math.floorDiv(e.z, dist);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                List<Integer> c = cells.get(cell(gx + dx, gy + dy, gz + dz));
                if (c == null) continue;
                for (int j : c) {
                    if (j <= i) continue;
                    Ev o = evs.get(j);
                    long ddx = o.x - e.x, ddy = o.y - e.y, ddz = o.z - e.z;
                    if (ddx * ddx + ddy * ddy + ddz * ddz <= d2) union(parent, i, j);
                }
            }
        }
        Map<Integer, List<Ev>> groups = new HashMap<>();
        for (int i = 0; i < n; i++) groups.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(evs.get(i));
        return new ArrayList<>(groups.values());
    }

    private static long cell(int x, int y, int z) { return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF); }
    private static int find(int[] p, int i) { while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; } return i; }
    private static void union(int[] p, int a, int b) { p[find(p, a)] = find(p, b); }

    /** n pieces of the same evidence: the first counts fully, more add less and less (1, 2, 3 at 1, 2, 4...). */
    static double diminish(double n) { return n <= 0 ? 0 : n <= 1 ? n : 1 + Math.log(n) / Math.log(2); }

    private Location score(List<Ev> c, List<Sig> sigs) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        long sx = 0, sy = 0, sz = 0;
        for (Ev e : c) {
            minX = Math.min(minX, e.x); minY = Math.min(minY, e.y); minZ = Math.min(minZ, e.z);
            maxX = Math.max(maxX, e.x + Math.max(0, e.a - 1)); maxY = Math.max(maxY, e.y + Math.max(0, e.b - 1)); maxZ = Math.max(maxZ, e.z + Math.max(0, e.c - 1));
            sx += e.x; sy += e.y; sz += e.z;
        }
        int cx = (int) (sx / c.size()), cy = (int) (sy / c.size()), cz = (int) (sz / c.size());
        boolean nether = dimension.equals("nether");
        long r = nether ? spawnRadius.get() / 8 : spawnRadius.get();
        if ((long) cx * cx + (long) cz * cz < r * r) return null;

        // natural structures nearby, and which evidence they would explain
        EnumSet<Nat> nats = EnumSet.noneOf(Nat.class);
        for (Sig s : sigs) {
            int rr = s.nat().radius;
            if (s.x() >= minX - rr && s.x() <= maxX + rr && s.z() >= minZ - rr && s.z() <= maxZ + rr && Math.abs(s.y() - cy) <= rr + 24) nats.add(s.nat());
        }
        EnumSet<Kind> explained = EnumSet.noneOf(Kind.class);
        for (Nat n : nats) explained.addAll(n.natural);

        // effective counts per kind (discounted when a structure explains them)
        EnumMap<Kind, Double> eff = new EnumMap<>(Kind.class);
        EnumMap<Kind, Integer> raw = new EnumMap<>(Kind.class);
        Map<net.minecraft.world.level.block.Block, Integer> utility = new HashMap<>();
        int enclosed = 0, obbyBox = 0, treasureLike = 0, vertical = 0, frames = 0, under = 0, roof = 0, depthSum = 0, depthN = 0;
        double utilityPts = 0;
        List<Ev> rooms = new ArrayList<>();
        for (Ev e : c) {
            double w = explained.contains(e.kind) ? 0.15 : 1;
            if (e.has(HiddenScan.BURIED_TREASURE_LIKE)) { w *= 0.2; treasureLike++; }
            int count = e.kind == Kind.CHEST || e.kind == Kind.TRAPPED_CHEST ? Math.max(1, e.vol) : 1;
            if (e.kind == Kind.OBSIDIAN && e.has(HiddenScan.FRAME)) { frames++; w *= 0.1; } // portal frames are travel, not storage
            if (e.kind == Kind.UTILITY) { utility.merge(e.block, 1, Integer::sum); }
            else if (e.kind == Kind.ROOM || e.kind == Kind.TUNNEL || e.kind == Kind.SHAFT) { if (w > 0.5) rooms.add(e); else eff.merge(e.kind, w, Double::sum); }
            else eff.merge(e.kind, w * count, Double::sum);
            raw.merge(e.kind, count, Integer::sum);
            if (e.has(HiddenScan.ENCLOSED) && w > 0.5) enclosed++;
            if (e.has(HiddenScan.OBBY_BOX)) obbyBox++;
            if (e.kind == Kind.OBSIDIAN && e.has(HiddenScan.VERTICAL)) vertical++;
            if (e.has(HiddenScan.UNDER)) { under++; depthSum += e.depth; depthN++; }
            if (e.has(HiddenScan.ON_ROOF)) roof++;
        }
        boolean utilExplained = explained.contains(Kind.UTILITY);
        for (Map.Entry<net.minecraft.world.level.block.Block, Integer> u : utility.entrySet())
            utilityPts += HiddenScan.utilityWeight(u.getKey()) * diminish(u.getValue()) * (utilExplained ? 0.15 : 1);

        double score = utilityPts;
        EnumMap<Group, Double> byGroup = new EnumMap<>(Group.class);
        byGroup.merge(Group.UTILITY, utilityPts, Double::sum);
        for (Map.Entry<Kind, Double> en : eff.entrySet()) {
            double pts = en.getKey().weight * diminish(en.getValue());
            score += pts;
            byGroup.merge(en.getKey().group, pts, Double::sum);
        }
        // dug spaces: each one scored by its size, further ones count less
        rooms.sort(Comparator.comparingInt((Ev e) -> -e.vol));
        for (int i = 0; i < rooms.size(); i++) {
            Ev e = rooms.get(i);
            double pts = e.kind == Kind.ROOM ? 22 + Math.min(20, e.vol / 6.0) + (e.has(HiddenScan.BUILT_WALLS) ? 12 : 0)
                : e.kind == Kind.TUNNEL ? 8 + Math.min(10, Math.max(e.a, e.c) / 2.0) : 8;
            pts /= Math.sqrt(i + 1);
            score += pts;
            byGroup.merge(Group.UNDERGROUND, pts, Double::sum);
        }
        double bonus = 0;
        if (enclosed > 0) bonus += 12 * diminish(enclosed);
        if (obbyBox > 0) bonus += 20 * diminish(obbyBox);
        if (vertical >= 3) bonus += 8;
        long groups = byGroup.values().stream().filter(v -> v >= 3).count();
        if (groups > 1) bonus += 4 * (groups - 1);
        score += bonus;
        boolean mostlyUnder = under * 2 >= c.size() && under > 0;
        if (mostlyUnder) score *= 1.25;
        if (roof > 0) score *= 1.5;

        Tier tier = Tier.of(score);
        if (tier == Tier.None) return null;
        Group main = byGroup.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Group.STORAGE);

        // ---- evidence, in plain words ----
        List<String> ev = new ArrayList<>();
        for (Kind k : Kind.values()) {
            Integer n = raw.get(k);
            if (n == null || k == Kind.UTILITY || k == Kind.ROOM || k == Kind.TUNNEL || k == Kind.SHAFT) continue;
            String s = n + " " + k.label + (n == 1 || k == Kind.BUILT || k == Kind.ROOF || k == Kind.OBSIDIAN ? "" : (k.label.endsWith("x") ? "es" : "s"));
            if (k == Kind.OBSIDIAN) s += " (no lava or water next to it" + (vertical >= 3 ? ", stacked into walls/pillars" : "") + (frames > 0 ? ", " + frames + " in portal frames" : "") + ")";
            if (k == Kind.ENDER_CHEST || k == Kind.SHULKER) s += " (never generates naturally)";
            ev.add(s);
        }
        if (!utility.isEmpty()) {
            List<String> parts = new ArrayList<>();
            utility.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5)
                .forEach(u -> parts.add(u.getValue() + " " + HiddenScan.blockName(u.getKey())));
            ev.add(String.join(", ", parts));
        }
        for (Ev e : rooms) {
            if (e.kind == Kind.ROOM) ev.add("box-shaped room " + e.a + "x" + e.b + "x" + e.c + " with flat floor and ceiling" + (e.has(HiddenScan.BUILT_WALLS) ? ", built walls" : ""));
            else if (e.kind == Kind.TUNNEL) ev.add("straight tunnel " + Math.max(e.a, e.c) + " long, " + Math.min(e.a, e.c) + "x" + e.b);
            else ev.add("straight shaft " + e.b + " deep");
        }
        if (enclosed > 0) ev.add(enclosed + " container" + (enclosed == 1 ? "" : "s") + " walled in on every side");
        if (obbyBox > 0) ev.add(obbyBox + " container" + (obbyBox == 1 ? "" : "s") + " boxed in obsidian");
        if (mostlyUnder) ev.add("underground, about " + (depthSum / Math.max(1, depthN)) + " blocks below the surface");
        if (roof > 0) ev.add("on the nether roof (nothing generates there)");
        if (!nats.isEmpty()) {
            List<String> n = new ArrayList<>();
            for (Nat x : nats) n.add(x.label);
            ev.add("near natural " + String.join("/", n) + " blocks, so its usual blocks were discounted");
        }
        if (treasureLike > 0) ev.add(treasureLike + " chest" + (treasureLike == 1 ? "" : "s") + " look like buried treasure or a shipwreck (discounted)");
        ev.add(confidenceNote(tier, raw, rooms.size()));
        return new Location(dimension, cx, cy, cz, minX, minY, minZ, maxX, maxY, maxZ, score, tier, main, ev, c, System.currentTimeMillis());
    }

    private static String confidenceNote(Tier t, Map<Kind, Integer> raw, int rooms) {
        boolean playerOnly = raw.containsKey(Kind.ENDER_CHEST) || raw.containsKey(Kind.SHULKER);
        return switch (t) {
            case Low -> "low: could easily be natural or someone passing through";
            case Medium -> playerOnly ? "medium: a player was definitely here; not necessarily a base" : "medium: likely player-made, worth a look";
            case High -> "high: several independent signs of a player hideout";
            case VeryHigh -> "very high: strong, varied evidence of a stash or base";
            default -> "";
        };
    }

    // ---------- reporting ----------

    private void report(Location l) {
        if (l.tier().ordinal() < reportTier.get().ordinal()) return;
        Location old = null;
        int mr = mergeRadius.get();
        for (Location o : reported) {
            if (!o.dim().equals(l.dim())) continue;
            long dx = o.x() - l.x(), dz = o.z() - l.z();
            if (dx * dx + dz * dz <= (long) mr * mr) { old = o; break; }
        }
        if (old != null) {
            boolean better = l.tier().ordinal() > old.tier().ordinal() || l.score() >= old.score() * 1.2;
            if (!better) return;
        }
        FindStore.Find f = new FindStore.Find(l.type(), l.dim(), l.x(), l.y(), l.z(), (int) Math.round(l.score()), l.details(), l.time());
        String header = "time,tier,score,type,dimension,x,y,z,evidence";
        String line = String.join(",", FindStore.now(), l.tier().label(), String.valueOf(Math.round(l.score())), l.type(), l.dim(),
            String.valueOf(l.x()), String.valueOf(l.y()), String.valueOf(l.z()), FindStore.csv(String.join("; ", l.evidence())));
        FindStore.appendLine("hidden-bases.csv", header, line);
        if (old == null) {
            FindStore.add(f);
            reported.add(l);
            reportedFinds.put(l, f);
            announce(l, false);
        } else {
            FindStore.replace(reportedFinds.remove(old), f, true);
            reported.remove(old);
            reported.add(l);
            reportedFinds.put(l, f);
            announce(l, true);
        }
        if (waypoint.get() && l.tier().ordinal() >= Tier.High.ordinal() && old == null)
            Waypoints.add(cap(l.type()) + " " + l.tier().label(), l.dim(), l.x(), l.y(), l.z());
    }

    private void announce(Location l, boolean update) {
        String head = cap(l.tier().label()) + " suspicion" + (update ? " (updated)" : "");
        if (chat.get()) {
            info("(highlight)%s(default): %s at (highlight)%d %d %d(default), score %d", head, l.type(), l.x(), l.y(), l.z(), Math.round(l.score()));
            for (String s : l.evidence()) info("  · %s", s);
        }
        if (toast.get()) Notifications.push(head, l.type() + " · " + l.x() + ", " + l.y() + ", " + l.z(),
            l.tier().ordinal() >= Tier.High.ordinal() ? Notifications.Kind.GOOD : Notifications.Kind.INFO);
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    // ---------- render ----------

    @EventHandler
    private void onRender(Render3DEvent e) {
        if (!render.get() || mc.player == null) return;
        double px = mc.player.getX(), pz = mc.player.getZ();
        int range = renderRange.get();
        int drawn = 0;
        for (Location l : locations) {
            if (l.tier().ordinal() < renderTier.get().ordinal()) continue;
            if (Math.abs(l.x() - px) > range || Math.abs(l.z() - pz) > range) continue;
            int g = switch (l.tier()) { case Low -> 110; case Medium -> 170; case High -> 225; default -> 255; };
            dev.basehunter.settings.SettingColor col = new dev.basehunter.settings.SettingColor(g, g, g, 255);
            e.renderer.boxLines(l.minX() - 0.5, l.minY() - 0.5, l.minZ() - 0.5, l.maxX() + 1.5, l.maxY() + 1.5, l.maxZ() + 1.5, col, 0);
            if (!renderEvidence.get()) continue;
            dev.basehunter.settings.SettingColor ec = new dev.basehunter.settings.SettingColor(g, g, g, 140);
            for (Ev ev : l.items()) {
                if (++drawn > 3000) return;
                if (ev.kind == Kind.ROOM || ev.kind == Kind.TUNNEL || ev.kind == Kind.SHAFT) {
                    e.renderer.boxLines(ev.x, ev.y, ev.z, ev.x + ev.a, ev.y + ev.b, ev.z + ev.c, ec, 0);
                } else e.renderer.blockLines(ev.x, ev.y, ev.z, ec, 0);
            }
        }
    }

    @Override
    public String getInfoString() {
        long shown = locations.stream().filter(l -> l.tier().ordinal() >= reportTier.get().ordinal()).count();
        return shown + " · " + chunksScanned + " ch";
    }
}
