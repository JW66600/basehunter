package dev.basehunter.util;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.*;

/**
 * Reads what a chunk's block palettes give away, right as the server sends the chunk.
 * <ul>
 *   <li><b>Fresh chunk</b> (1.18+ terrain): a section that was just generated still has AIR as palette entry 0,
 *   because generation starts from an empty section. A section the server loaded from disk has its palette
 *   rebuilt in block order, so entry 0 is whatever block sits in its corner (usually stone). Heuristic taken
 *   from Trouser-Streak's NewerNewChunks: over half the sections looking fresh = chunk was generated just now.</li>
 *   <li><b>Recent activity</b>: palettes only grow while a chunk is loaded on the server. If an entry is in the
 *   palette but no block uses it anymore, that block was removed since the chunk last loaded from disk: someone
 *   mined it, broke it or picked it up. Natural churn (water, leaves, plants, snow, endermen) is ignored.</li>
 * </ul>
 */
public final class ChunkForensics {
    private ChunkForensics() {}

    public record Result(boolean fresh, int freshSections, int sections,
                         Set<Block> removed, Set<Block> removedOres, int activityY) {
        public boolean activity() { return !removed.isEmpty(); }
    }

    private static final Set<Block> NOISE = new HashSet<>();
    private static final Set<Block> ORES = new HashSet<>();

    static {
        Set<String> exact = Set.of("air", "cave_air", "void_air", "water", "lava", "stone", "deepslate", "dirt", "coarse_dirt",
            "rooted_dirt", "grass_block", "gravel", "sand", "red_sand", "sandstone", "red_sandstone", "snow", "snow_block",
            "powder_snow", "ice", "packed_ice", "blue_ice", "frosted_ice", "netherrack", "magma_block", "bubble_column", "tuff",
            "calcite", "granite", "diorite", "andesite", "mud", "clay", "obsidian", "cobblestone", "basalt", "smooth_basalt",
            "podzol", "mycelium", "bedrock", "end_stone", "blackstone", "soul_sand", "soul_soil", "fire", "soul_fire",
            "farmland", "tnt", "shroomlight", "glowstone");
        String[] parts = {"kelp", "seagrass", "vine", "lichen", "sugar_cane", "bamboo", "cactus", "berr", "leaves", "fern",
            "flower", "tulip", "dandelion", "poppy", "orchid", "allium", "bluet", "daisy", "cornflower", "lily", "rose_bush",
            "peony", "lilac", "sunflower", "petals", "mushroom", "dripleaf", "dripstone", "amethyst", "moss", "azalea",
            "sculk", "roots", "spore", "infested", "turtle_egg", "frogspawn", "sniffer", "pumpkin", "melon", "wheat",
            "carrots", "potatoes", "beetroots", "cocoa", "torchflower", "pitcher", "sapling", "propagule", "nylium", "wart",
            "fungus", "weeping", "twisting", "chorus", "eyeblossom", "bush", "leaf_litter", "creaking", "coral",
            "sea_pickle", "short_grass", "tall_grass", "seagrass"};
        for (Block b : BuiltInRegistries.BLOCK) {
            String p = BuiltInRegistries.BLOCK.getKey(b).getPath();
            if (p.endsWith("_ore") || p.equals("ancient_debris")) { ORES.add(b); continue; }
            if (exact.contains(p)) { NOISE.add(b); continue; }
            for (String part : parts) if (p.contains(part)) { NOISE.add(b); break; }
        }
    }

    private static final Set<Block> FRESH_P1 = Set.of(Blocks.WATER, Blocks.STONE, Blocks.GRASS_BLOCK, Blocks.SNOW_BLOCK, Blocks.DEEPSLATE);
    private static final Set<Block> FRESH_P2 = Set.of(Blocks.SNOW_BLOCK, Blocks.DIRT, Blocks.POWDER_SNOW, Blocks.STONE, Blocks.DEEPSLATE);

    /** Must run as soon as the chunk arrives, before anything changes its blocks client-side. */
    public static Result analyze(LevelChunk chunk, boolean overworld) {
        LevelChunkSection[] sections = chunk.getSections();
        Set<Block> removed = new HashSet<>(), removedOres = new HashSet<>();
        int fresh = 0, nonEmpty = 0, activityY = 0;
        boolean firstFresh = false;

        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section == null || section.hasOnlyAir()) continue;
            List<BlockState> palette = new ArrayList<>(8);
            section.getStates().maybeHas(s -> { palette.add(s); return false; });
            if (palette.size() < 2) { nonEmpty++; continue; } // single block or global palette: nothing to read

            if (overworld) {
                int pts = 0;
                if (palette.get(0).isAir()) pts++;
                if (FRESH_P1.contains(palette.get(1).getBlock())) pts++;
                if (palette.size() > 2 && FRESH_P2.contains(palette.get(2).getBlock())) pts++;
                if (pts >= 2) fresh++;
                if (nonEmpty == 0 && palette.get(0).isAir()) firstFresh = true;
            }
            nonEmpty++;

            Set<BlockState> used = new HashSet<>(palette.size() * 2);
            section.getStates().count((state, count) -> used.add(state));
            for (BlockState s : palette) {
                if (used.contains(s)) continue;
                Block b = s.getBlock();
                if (ORES.contains(b)) removedOres.add(b);
                else if (!NOISE.contains(b)) { removed.add(b); activityY = (chunk.getSectionYFromSectionIndex(i) << 4) + 8; }
            }
        }
        boolean isFresh = overworld && nonEmpty > 0 && (firstFresh || fresh * 100 / nonEmpty >= 51);
        // In a freshly generated chunk leftovers come from terrain generation, not players.
        if (isFresh) { removed.clear(); removedOres.clear(); }
        return new Result(isFresh, fresh, nonEmpty, removed, removedOres, activityY);
    }

    public static String names(Set<Block> blocks, int max) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Block b : blocks) {
            if (n++ == max) { sb.append(", +").append(blocks.size() - max); break; }
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(BuiltInRegistries.BLOCK.getKey(b).getPath());
        }
        return sb.toString();
    }
}
