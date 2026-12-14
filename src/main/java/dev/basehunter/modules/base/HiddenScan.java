package dev.basehunter.modules.base;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;

import java.util.*;
import java.util.function.Predicate;

/**
 * Block-level evidence scanner for {@link HiddenBases}. Reads one loaded chunk and returns what it saw:
 * player-only blocks (ender chests, placed shulkers), storage and utility blocks, obsidian that didn't come from
 * lava meeting water, containers buried in solid blocks or boxed in obsidian, building blocks deep underground,
 * blocks on the nether roof, and dug spaces: box-shaped rooms, straight tunnels and shafts.
 * It also records natural-structure signatures (bells, spawners, crying obsidian, sculk...) so blocks those
 * structures generate with can be discounted later. It only ever looks at chunks the client has loaded.
 */
public final class HiddenScan {
    private HiddenScan() {}

    /** Filter groups the user can turn on and off. */
    public enum Group { ENDER, OBSIDIAN, STORAGE, UTILITY, UNDERGROUND }

    public enum Kind {
        ENDER_CHEST("ender chest", Group.ENDER, 30),
        SHULKER("placed shulker box", Group.STORAGE, 30),
        CHEST("chest", Group.STORAGE, 6),
        TRAPPED_CHEST("trapped chest", Group.STORAGE, 10),
        BARREL("barrel", Group.STORAGE, 6),
        OBSIDIAN("placed obsidian", Group.OBSIDIAN, 10),
        PORTAL("lit nether portal", Group.UTILITY, 5),
        UTILITY("utility block", Group.UTILITY, 0), // weight per block, see UTILITY_WEIGHTS
        BUILT("building blocks underground", Group.UNDERGROUND, 1),
        ROOF("blocks on the nether roof", Group.UNDERGROUND, 2),
        ROOM("dug room", Group.UNDERGROUND, 22),
        TUNNEL("straight tunnel", Group.UNDERGROUND, 8),
        SHAFT("dug shaft", Group.UNDERGROUND, 8);

        public final String label;
        public final Group group;
        public final int weight;
        Kind(String label, Group group, int weight) { this.label = label; this.group = group; this.weight = weight; }
    }

    /** Natural structures, how far their influence reaches and which kinds of evidence they generate. */
    public enum Nat {
        VILLAGE("village", 48, Kind.CHEST, Kind.BARREL, Kind.UTILITY, Kind.BUILT),
        DUNGEON("dungeon / spawner room", 10, Kind.CHEST, Kind.ROOM, Kind.BUILT),
        MINESHAFT("mineshaft", 20, Kind.CHEST, Kind.TUNNEL, Kind.ROOM, Kind.BUILT, Kind.SHAFT),
        STRONGHOLD("stronghold", 48, Kind.CHEST, Kind.ROOM, Kind.TUNNEL, Kind.BUILT, Kind.SHAFT),
        TRIAL("trial chamber", 40, Kind.CHEST, Kind.BARREL, Kind.UTILITY, Kind.ROOM, Kind.TUNNEL, Kind.BUILT, Kind.SHAFT),
        ANCIENT_CITY("ancient city", 56, Kind.CHEST, Kind.ROOM, Kind.TUNNEL, Kind.BUILT, Kind.SHAFT),
        RUINED_PORTAL("ruined portal", 14, Kind.OBSIDIAN, Kind.CHEST, Kind.BUILT),
        BASTION("bastion", 40, Kind.CHEST, Kind.BUILT, Kind.ROOM, Kind.ROOF),
        END_CITY("end city", 48, Kind.CHEST, Kind.UTILITY, Kind.BUILT, Kind.ROOM),
        MONUMENT("ocean monument", 40, Kind.BUILT, Kind.ROOM),
        RUINS("ruins", 20, Kind.CHEST, Kind.BUILT, Kind.ROOM),
        TEMPLE("temple", 20, Kind.CHEST, Kind.UTILITY, Kind.ROOM, Kind.TUNNEL, Kind.BUILT);

        public final String label;
        public final int radius;
        public final Set<Kind> natural;
        Nat(String label, int radius, Kind... natural) { this.label = label; this.radius = radius; this.natural = EnumSet.copyOf(Arrays.asList(natural)); }
    }

    // ---- flags on evidence ----
    public static final int UNDER = 1, ENCLOSED = 2, OBBY_BOX = 4, ON_ROOF = 8, BURIED_TREASURE_LIKE = 16, VERTICAL = 32, FRAME = 64, BUILT_WALLS = 128, WATERLOGGED = 256;

    /** One piece of evidence. For rooms/tunnels/shafts a, b, c are the size and vol the air volume. */
    public static final class Ev {
        public final Kind kind;
        public final Block block;
        public final int x, y, z;
        public int flags, depth, a, b, c, vol;
        Ev(Kind kind, Block block, int x, int y, int z) { this.kind = kind; this.block = block; this.x = x; this.y = y; this.z = z; }
        public boolean has(int f) { return (flags & f) != 0; }
    }

    public record Sig(Nat nat, int x, int y, int z) {}

    public record Result(List<Ev> evidence, List<Sig> signatures) {}

    // ---- block tables ----
    static final Map<Block, Integer> UTILITY_WEIGHTS = new HashMap<>();
    private static final Map<Block, Nat> SIGNATURES = new HashMap<>();
    private static final Set<Block> BUILT_BLOCKS = new HashSet<>();
    private static final Set<Block> INTEREST = new HashSet<>();
    private static final Set<Block> SOFT_GROUND = Set.of(Blocks.SAND, Blocks.RED_SAND, Blocks.SANDSTONE, Blocks.GRAVEL, Blocks.CLAY, Blocks.SUSPICIOUS_SAND, Blocks.SUSPICIOUS_GRAVEL);

    static {
        put(15, Blocks.ENCHANTING_TABLE, Blocks.LODESTONE);
        put(30, Blocks.BEACON);
        put(20, Blocks.RESPAWN_ANCHOR);
        put(8, Blocks.ANVIL, Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL);
        put(6, Blocks.BREWING_STAND);
        put(5, Blocks.HOPPER);
        put(4, Blocks.DISPENSER, Blocks.DROPPER, Blocks.CRAFTER);
        put(3, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER, Blocks.CRAFTING_TABLE, Blocks.SMITHING_TABLE, Blocks.GRINDSTONE, Blocks.STONECUTTER);
        put(2, Blocks.LOOM, Blocks.CARTOGRAPHY_TABLE, Blocks.FLETCHING_TABLE);

        SIGNATURES.put(Blocks.BELL, Nat.VILLAGE);
        SIGNATURES.put(Blocks.SPAWNER, Nat.DUNGEON);
        SIGNATURES.put(Blocks.END_PORTAL_FRAME, Nat.STRONGHOLD);
        SIGNATURES.put(Blocks.INFESTED_STONE_BRICKS, Nat.STRONGHOLD);
        SIGNATURES.put(Blocks.INFESTED_MOSSY_STONE_BRICKS, Nat.STRONGHOLD);
        SIGNATURES.put(Blocks.VAULT, Nat.TRIAL);
        SIGNATURES.put(Blocks.TRIAL_SPAWNER, Nat.TRIAL);
        SIGNATURES.put(Blocks.SCULK_SHRIEKER, Nat.ANCIENT_CITY);
        SIGNATURES.put(Blocks.SCULK_CATALYST, Nat.ANCIENT_CITY);
        SIGNATURES.put(Blocks.REINFORCED_DEEPSLATE, Nat.ANCIENT_CITY);
        SIGNATURES.put(Blocks.CRYING_OBSIDIAN, Nat.RUINED_PORTAL);
        SIGNATURES.put(Blocks.GILDED_BLACKSTONE, Nat.BASTION);
        SIGNATURES.put(Blocks.PURPUR_PILLAR, Nat.END_CITY);
        SIGNATURES.put(Blocks.PURPUR_BLOCK, Nat.END_CITY);
        SIGNATURES.put(Blocks.PRISMARINE_BRICKS, Nat.MONUMENT);
        SIGNATURES.put(Blocks.DARK_PRISMARINE, Nat.MONUMENT);
        SIGNATURES.put(Blocks.SUSPICIOUS_SAND, Nat.RUINS);
        SIGNATURES.put(Blocks.SUSPICIOUS_GRAVEL, Nat.RUINS);
        SIGNATURES.put(Blocks.TNT, Nat.TEMPLE);
        SIGNATURES.put(Blocks.TRIPWIRE_HOOK, Nat.TEMPLE);
        // mineshafts and dirt-path villages are detected from counts in scan()

        for (Block b : BuiltInRegistries.BLOCK) {
            String p = BuiltInRegistries.BLOCK.getKey(b).getPath();
            if (p.endsWith("_planks") || p.contains("stone_bricks") || p.equals("glass") || p.endsWith("_stained_glass") || p.endsWith("_concrete")
                || p.endsWith("_wool") || p.startsWith("quartz_") || p.equals("bricks") || p.equals("smooth_stone") || p.endsWith("glazed_terracotta")
                || p.equals("deepslate_bricks") || p.equals("deepslate_tiles") || p.equals("polished_andesite") || p.equals("polished_diorite")
                || p.equals("polished_granite") || p.equals("iron_block") || p.equals("gold_block") || p.equals("diamond_block") || p.equals("netherite_block")
                || p.equals("emerald_block") || p.equals("sea_lantern"))
                BUILT_BLOCKS.add(b);
        }
        INTEREST.addAll(UTILITY_WEIGHTS.keySet());
        INTEREST.addAll(SIGNATURES.keySet());
        INTEREST.addAll(BUILT_BLOCKS);
        INTEREST.addAll(List.of(Blocks.ENDER_CHEST, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL,
            Blocks.RAIL, Blocks.COBWEB, Blocks.OAK_FENCE, Blocks.DARK_OAK_FENCE, Blocks.DIRT_PATH));
        for (Block b : BuiltInRegistries.BLOCK) if (b instanceof ShulkerBoxBlock) INTEREST.add(b);
    }

    private static void put(int w, Block... blocks) { for (Block b : blocks) UTILITY_WEIGHTS.put(b, w); }

    private static final Predicate<BlockState> INTEREST_PRED = s -> INTEREST.contains(s.getBlock());

    /** Which filter group a block-type evidence belongs to (utility blocks are grouped by their own table). */
    public static int utilityWeight(Block b) { return UTILITY_WEIGHTS.getOrDefault(b, 2); }

    public static String blockName(Block b) { return b.getName().getString().toLowerCase(Locale.ROOT); }

    // ---- scanning ----

    /** Scans one loaded chunk. Neighbour chunks are read only when loaded; anything else counts as unknown. */
    public static Result scan(Level level, LevelChunk chunk, boolean cavities) {
        List<Ev> out = new ArrayList<>();
        List<Sig> sigs = new ArrayList<>();
        boolean nether = level.dimension() == Level.NETHER, end = level.dimension() == Level.END, over = !nether && !end;
        int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        LevelChunkSection[] sections = chunk.getSections();
        int rails = 0, webs = 0, fences = 0, paths = 0;
        long railX = 0, railY = 0, railZ = 0, pathX = 0, pathY = 0, pathZ = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int obsidianChecked = 0, built = 0, roof = 0;

        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection sec = sections[si];
            if (sec == null || sec.hasOnlyAir()) continue;
            int baseY = chunk.getSectionYFromSectionIndex(si) << 4;
            boolean roofSection = nether && baseY + 15 >= 128;
            if (!roofSection && !sec.getStates().maybeHas(INTEREST_PRED)) continue;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState st = sec.getBlockState(x, y, z);
                if (st.isAir()) continue;
                Block b = st.getBlock();
                int wx = bx + x, wy = baseY + y, wz = bz + z;
                if (nether && wy >= 128) {
                    if (b != Blocks.BEDROCK && !(b instanceof MushroomBlock) && !INTEREST.contains(b)) {
                        if (++roof > 256) continue;
                        Ev e = new Ev(Kind.ROOF, b, wx, wy, wz);
                        e.flags |= ON_ROOF;
                        out.add(e);
                        continue;
                    }
                }
                if (!INTEREST.contains(b)) continue;
                int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                int depth = over ? surface - wy : 0;

                Nat sig = SIGNATURES.get(b);
                if (sig != null) {
                    if (!(sig == Nat.END_CITY && !end) && !(sig == Nat.TEMPLE && b == Blocks.TNT && !over)) sigs.add(new Sig(sig, wx, wy, wz));
                    if (!UTILITY_WEIGHTS.containsKey(b)) continue;
                }
                if (b == Blocks.RAIL) { if (depth > 6) { rails++; railX += wx; railY += wy; railZ += wz; } continue; }
                if (b == Blocks.COBWEB) { if (depth > 6) webs++; continue; }
                if (b == Blocks.OAK_FENCE || b == Blocks.DARK_OAK_FENCE) { if (depth > 6) fences++; continue; }
                if (b == Blocks.DIRT_PATH) { paths++; pathX += wx; pathY += wy; pathZ += wz; continue; }

                Ev e = null;
                if (b == Blocks.ENDER_CHEST) e = new Ev(Kind.ENDER_CHEST, b, wx, wy, wz);
                else if (b instanceof ShulkerBoxBlock) e = new Ev(Kind.SHULKER, b, wx, wy, wz);
                else if (b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST) {
                    // a double chest is two blocks: keep only one half
                    if (st.hasProperty(ChestBlock.TYPE) && st.getValue(ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.RIGHT) continue;
                    e = new Ev(b == Blocks.CHEST ? Kind.CHEST : Kind.TRAPPED_CHEST, b, wx, wy, wz);
                    if (st.hasProperty(BlockStateProperties.WATERLOGGED) && st.getValue(BlockStateProperties.WATERLOGGED)) e.flags |= WATERLOGGED;
                    if (st.hasProperty(ChestBlock.TYPE) && st.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) e.vol = 2;
                } else if (b == Blocks.BARREL) e = new Ev(Kind.BARREL, b, wx, wy, wz);
                else if (b == Blocks.NETHER_PORTAL) e = new Ev(Kind.PORTAL, b, wx, wy, wz);
                else if (UTILITY_WEIGHTS.containsKey(b)) e = new Ev(Kind.UTILITY, b, wx, wy, wz);
                else if (b == Blocks.OBSIDIAN) {
                    if (end && (long) wx * wx + (long) wz * wz < 150L * 150) continue; // end pillars and the obsidian platform
                    if (++obsidianChecked > 1500) { // huge obsidian builds: no need to check every block
                        if ((wx + wy + wz) % 4 != 0) continue;
                    }
                    if (nearFluid(level, m, wx, wy, wz)) continue; // lava met water: natural
                    e = new Ev(Kind.OBSIDIAN, b, wx, wy, wz);
                    if (is(level, m, wx, wy + 1, wz, Blocks.OBSIDIAN) || is(level, m, wx, wy - 1, wz, Blocks.OBSIDIAN)) e.flags |= VERTICAL;
                    if (touches(level, m, wx, wy, wz, Blocks.NETHER_PORTAL)) e.flags |= FRAME;
                } else if (BUILT_BLOCKS.contains(b)) {
                    if (!over || depth < 8 || ++built > 96) continue;
                    e = new Ev(Kind.BUILT, b, wx, wy, wz);
                }
                if (e == null) continue;
                e.depth = depth;
                if (over && depth >= 6) e.flags |= UNDER;
                if (nether && wy >= 128) e.flags |= ON_ROOF;
                if (isContainer(e.kind)) {
                    int solid = 0, obby = 0, soft = 0;
                    for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                        BlockState n = get(level, m, wx + d.getStepX(), wy + d.getStepY(), wz + d.getStepZ());
                        if (n == null) continue;
                        Block nb = n.getBlock();
                        if (nb == Blocks.OBSIDIAN || nb == Blocks.CRYING_OBSIDIAN) obby++;
                        if (SOFT_GROUND.contains(nb)) soft++;
                        if (n.isSolidRender() || nb instanceof ChestBlock || nb instanceof EnderChestBlock || nb instanceof ShulkerBoxBlock || nb instanceof BarrelBlock) solid++;
                    }
                    // a chest that can't be opened from any side: buried or walled in
                    if (solid >= 6 || (solid >= 5 && is(level, m, wx, wy + 1, wz, null))) e.flags |= ENCLOSED;
                    if (obby >= 3) e.flags |= OBBY_BOX;
                    // buried treasure: one chest in sand/gravel near sea level; shipwreck: waterlogged chests
                    if ((e.kind == Kind.CHEST && over && soft >= 4 && wy > 30 && wy < 75) || e.has(WATERLOGGED)) e.flags |= BURIED_TREASURE_LIKE;
                }
                out.add(e);
            }
        }
        if (rails >= 3 && (webs >= 2 || fences >= 4)) sigs.add(new Sig(Nat.MINESHAFT, (int) (railX / rails), (int) (railY / rails), (int) (railZ / rails)));
        if (paths >= 10 && over) sigs.add(new Sig(Nat.VILLAGE, (int) (pathX / paths), (int) (pathY / paths), (int) (pathZ / paths)));
        if (cavities && !end) scanCavities(level, chunk, over, out);
        return new Result(out, sigs);
    }

    public static boolean isContainer(Kind k) {
        return k == Kind.ENDER_CHEST || k == Kind.SHULKER || k == Kind.CHEST || k == Kind.TRAPPED_CHEST || k == Kind.BARREL;
    }

    private static BlockState get(Level level, BlockPos.MutableBlockPos m, int x, int y, int z) {
        if (y < level.getMinY() || y >= level.getMaxY()) return null;
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        return level.getBlockState(m.set(x, y, z));
    }

    /** True when the block is b; with b == null, true when it's air. */
    private static boolean is(Level level, BlockPos.MutableBlockPos m, int x, int y, int z, Block b) {
        BlockState s = get(level, m, x, y, z);
        if (s == null) return false;
        return b == null ? s.isAir() : s.is(b);
    }

    private static boolean touches(Level level, BlockPos.MutableBlockPos m, int x, int y, int z, Block b) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values())
            if (is(level, m, x + d.getStepX(), y + d.getStepY(), z + d.getStepZ(), b)) return true;
        return false;
    }

    /** Lava or water within 2 blocks straight out in any direction, or diagonally next to it. */
    private static boolean nearFluid(Level level, BlockPos.MutableBlockPos m, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dy == 0 && dz == 0) continue;
            if (fluid(level, m, x + dx, y + dy, z + dz)) return true;
        }
        return fluid(level, m, x + 2, y, z) || fluid(level, m, x - 2, y, z) || fluid(level, m, x, y + 2, z)
            || fluid(level, m, x, y - 2, z) || fluid(level, m, x, y, z + 2) || fluid(level, m, x, y, z - 2);
    }

    private static boolean fluid(Level level, BlockPos.MutableBlockPos m, int x, int y, int z) {
        BlockState s = get(level, m, x, y, z);
        if (s == null) return false;
        var f = s.getFluidState().getType();
        return f == Fluids.LAVA || f == Fluids.FLOWING_LAVA || f == Fluids.WATER || f == Fluids.FLOWING_WATER;
    }

    // ---- dug spaces ----

    private static final int CAP = 2500, WIN = 16; // flood-fill cap and how far past the chunk edge it may go

    /** Open space you could walk through: air or things without collision (torches, rails, signs...), but no fluids. */
    private static boolean open(BlockState s) {
        return s.isAir() || (s.getFluidState().isEmpty() && !s.blocksMotion());
    }

    private static boolean solid(BlockState s) {
        return s != null && !open(s) && s.getFluidState().isEmpty();
    }

    /**
     * Finds underground air pockets starting in this chunk and checks their shape. Natural caves are irregular;
     * a flat floor, a flat ceiling and straight walls around a box at least 3x3x2 (a room), or a 1-2 wide, 2-3 tall
     * straight line 8+ long (a tunnel), or a straight 1-2 wide hole 10+ deep (a shaft) are what people dig.
     */
    private static void scanCavities(Level level, LevelChunk chunk, boolean over, List<Ev> out) {
        int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        int minY = level.getMinY() + 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Set<Long> visited = new HashSet<>();
        LevelChunkSection[] sections = chunk.getSections();
        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection sec = sections[si];
            if (sec == null || sec.hasOnlyAir()) continue;
            if (!sec.getStates().maybeHas(BlockState::isAir)) continue;
            int baseY = chunk.getSectionYFromSectionIndex(si) << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                int wy = baseY + y;
                if (wy <= minY) continue;
                int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                if (over ? wy > surface - 4 : wy >= 124) continue;
                if (!sec.getBlockState(x, y, z).isAir()) continue;
                long key = BlockPos.asLong(bx + x, wy, bz + z);
                if (visited.contains(key)) continue;
                analyzeComponent(level, chunk, m, bx + x, wy, bz + z, over, visited, out);
            }
        }
    }

    private static void analyzeComponent(Level level, LevelChunk chunk, BlockPos.MutableBlockPos m, int sx, int sy, int sz, boolean over, Set<Long> visited, List<Ev> out) {
        int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        int wx0 = bx - WIN, wz0 = bz - WIN, W = 16 + WIN * 2;
        ArrayDeque<long[]> q = new ArrayDeque<>();
        List<int[]> cells = new ArrayList<>();
        q.add(new long[]{sx, sy, sz});
        visited.add(BlockPos.asLong(sx, sy, sz));
        boolean overflow = false, truncated = false;
        int[] surf = new int[W * W];
        Arrays.fill(surf, Integer.MIN_VALUE);
        int minCellX = sx, minCellY = sy, minCellZ = sz;
        while (!q.isEmpty()) {
            long[] c = q.poll();
            int x = (int) c[0], y = (int) c[1], z = (int) c[2];
            if (!overflow) {
                cells.add(new int[]{x, y, z});
                if (y < minCellY || (y == minCellY && (z < minCellZ || (z == minCellZ && x < minCellX)))) { minCellX = x; minCellY = y; minCellZ = z; }
                if (cells.size() > CAP) overflow = true; // a big cave: keep marking it, inside this chunk only, so it isn't flooded again
            }
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                int nx = x + d.getStepX(), ny = y + d.getStepY(), nz = z + d.getStepZ();
                if (nx < wx0 || nz < wz0 || nx >= wx0 + W || nz >= wz0 + W) { truncated = true; continue; }
                if (overflow && ((nx >> 4) != chunk.getPos().x() || (nz >> 4) != chunk.getPos().z())) continue;
                long k = BlockPos.asLong(nx, ny, nz);
                if (visited.contains(k)) continue;
                BlockState s = get(level, m, nx, ny, nz);
                if (s == null) { truncated = true; continue; }
                if (!open(s)) continue;
                if (over) {
                    int si = (nz - wz0) * W + (nx - wx0);
                    if (surf[si] == Integer.MIN_VALUE) surf[si] = level.getHeight(Heightmap.Types.WORLD_SURFACE, nx, nz);
                    if (ny > surf[si] - 2) continue; // stop at the surface: entrances don't join the sky
                } else if (ny >= 124) continue;
                visited.add(k);
                q.add(new long[]{nx, ny, nz});
            }
        }
        // the flood also marks cells in neighbour chunks; only the chunk holding the lowest cell reports it (no duplicates)
        if (overflow || cells.size() < 6) return;
        if ((minCellX >> 4) != chunk.getPos().x() || (minCellZ >> 4) != chunk.getPos().z()) return;

        // layers: y -> occupancy grid over the window
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int[] c : cells) { minY = Math.min(minY, c[1]); maxY = Math.max(maxY, c[1]); }
        int H = maxY - minY + 1;
        boolean[][] grid = new boolean[H][W * W];
        for (int[] c : cells) grid[c[1] - minY][(c[2] - wz0) * W + (c[0] - wx0)] = true;

        int[] best = null; // {x0, z0, x1, z1, layer, area}
        for (int l = 0; l < H; l++) {
            int[] r = maxRect(grid[l], W);
            if (r != null && (best == null || r[4] > best[5])) best = new int[]{r[0], r[1], r[2], r[3], l, r[4]};
        }
        if (best == null) return;
        int rw = best[2] - best[0] + 1, rd = best[3] - best[1] + 1;
        int lo = best[4], hi = best[4];
        while (lo - 1 >= 0 && filled(grid[lo - 1], W, best) >= 0.9) lo--;
        while (hi + 1 < H && filled(grid[hi + 1], W, best) >= 0.9) hi++;
        int h = hi - lo + 1;
        int x0 = best[0] + wx0, z0 = best[1] + wz0, x1 = best[2] + wx0, z1 = best[3] + wz0, y0 = lo + minY, y1 = hi + minY;

        int small = Math.min(rw, rd), large = Math.max(rw, rd);
        Kind kind = null;
        if (small >= 3 && h >= 2 && h <= 10 && rw * rd >= 9) kind = Kind.ROOM;
        else if (small <= 2 && large >= 8 && h >= 2 && h <= 3) kind = Kind.TUNNEL;
        else if (small <= 2 && large <= 2 && h >= 10) kind = Kind.SHAFT;
        if (kind == null) return;

        // the box must have a flat floor, a flat ceiling and straight walls: what natural caves don't have
        double floor = faceSolid(level, m, x0, z0, x1, z1, y0 - 1), ceil = faceSolid(level, m, x0, z0, x1, z1, y1 + 1);
        double walls = wallSolid(level, m, x0, z0, x1, z1, y0, y1);
        if (kind == Kind.SHAFT) {
            if (walls < 0.85) return;
        } else if (floor < 0.9 || ceil < 0.9 || walls < (kind == Kind.ROOM ? 0.7 : 0.8)) return;

        Ev e = new Ev(kind, null, x0, y0, z0); // min corner; a/b/c = size
        e.a = rw; e.b = h; e.c = rd; e.vol = cells.size();
        int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, e.x, e.z);
        e.depth = over ? surface - y1 : 0;
        if (over && e.depth >= 4) e.flags |= UNDER;
        if (builtWalls(level, m, x0, z0, x1, z1, y0, y1)) e.flags |= BUILT_WALLS;
        out.add(e);
    }

    /** Largest rectangle of true cells in a W x W grid. Returns {x0, z0, x1, z1, area} or null. */
    private static int[] maxRect(boolean[] g, int W) {
        int[] heights = new int[W];
        int[] best = null;
        int bestArea = 0;
        for (int z = 0; z < W; z++) {
            for (int x = 0; x < W; x++) heights[x] = g[z * W + x] ? heights[x] + 1 : 0;
            ArrayDeque<Integer> st = new ArrayDeque<>();
            for (int x = 0; x <= W; x++) {
                int hh = x == W ? 0 : heights[x];
                while (!st.isEmpty() && heights[st.peek()] >= hh) {
                    int top = st.pop();
                    int height = heights[top];
                    int left = st.isEmpty() ? 0 : st.peek() + 1;
                    int area = height * (x - left);
                    if (height > 0 && area > bestArea) {
                        bestArea = area;
                        best = new int[]{left, z - height + 1, x - 1, z, area};
                    }
                }
                st.push(x);
            }
        }
        return best;
    }

    private static double filled(boolean[] layer, int W, int[] r) {
        int n = 0, t = 0;
        for (int z = r[1]; z <= r[3]; z++) for (int x = r[0]; x <= r[2]; x++) { t++; if (layer[z * W + x]) n++; }
        return t == 0 ? 0 : n / (double) t;
    }

    private static double faceSolid(Level level, BlockPos.MutableBlockPos m, int x0, int z0, int x1, int z1, int y) {
        int n = 0, t = 0;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) { t++; if (solid(get(level, m, x, y, z))) n++; }
        return n / (double) t;
    }

    private static double wallSolid(Level level, BlockPos.MutableBlockPos m, int x0, int z0, int x1, int z1, int y0, int y1) {
        int n = 0, t = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) { t += 2; if (solid(get(level, m, x, y, z0 - 1))) n++; if (solid(get(level, m, x, y, z1 + 1))) n++; }
            for (int z = z0; z <= z1; z++) { t += 2; if (solid(get(level, m, x0 - 1, y, z))) n++; if (solid(get(level, m, x1 + 1, y, z))) n++; }
        }
        return t == 0 ? 0 : n / (double) t;
    }

    /** True when at least a third of the room's floor, walls and ceiling are building blocks or obsidian, not raw stone. */
    private static boolean builtWalls(Level level, BlockPos.MutableBlockPos m, int x0, int z0, int x1, int z1, int y0, int y1) {
        int built = 0, t = 0;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            for (int y : new int[]{y0 - 1, y1 + 1}) {
                BlockState s = get(level, m, x, y, z);
                if (s == null) continue;
                t++;
                if (BUILT_BLOCKS.contains(s.getBlock()) || s.is(Blocks.OBSIDIAN)) built++;
            }
        }
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) for (int z : new int[]{z0 - 1, z1 + 1}) {
                BlockState s = get(level, m, x, y, z);
                if (s == null) continue;
                t++;
                if (BUILT_BLOCKS.contains(s.getBlock()) || s.is(Blocks.OBSIDIAN)) built++;
            }
        }
        return t > 0 && built * 3 >= t;
    }
}
