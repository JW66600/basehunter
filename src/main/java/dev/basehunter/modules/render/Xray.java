package dev.basehunter.modules.render;

import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Set;

/**
 * Hides every block except the ones in the list. Works with Sodium: the block-state mixin makes hidden blocks
 * invisible and non-occluding, so the faces of the blocks you want show through.
 */
public class Xray extends Module {
    /** Read from chunk-building threads, so these are swapped atomically rather than mutated. */
    public static volatile boolean enabled;
    public static volatile Set<Block> visible = Set.of();

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("visible-blocks").description("Blocks that stay visible. Everything else is hidden.")
        .defaultValue(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.ANCIENT_DEBRIS, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
            Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
            Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.COAL_ORE,
            Blocks.DEEPSLATE_COAL_ORE, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, Blocks.NETHER_QUARTZ_ORE,
            Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.ENDER_CHEST, Blocks.BARREL, Blocks.SHULKER_BOX, Blocks.SPAWNER, Blocks.TRIAL_SPAWNER,
            Blocks.HOPPER, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.CRAFTING_TABLE, Blocks.ENCHANTING_TABLE, Blocks.BEACON,
            Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.NETHER_PORTAL, Blocks.END_PORTAL_FRAME, Blocks.BEDROCK,
            Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK, Blocks.GOLD_BLOCK, Blocks.IRON_BLOCK, Blocks.NETHERITE_BLOCK,
            Blocks.WATER, Blocks.LAVA, Blocks.TNT, Blocks.RAIL, Blocks.POWERED_RAIL, Blocks.TORCH, Blocks.WALL_TORCH)
        .onChanged(v -> { if (isActive()) apply(); })
        .build());
    private final Setting<Boolean> fullbright = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-fullbright").description("Turns on Fullbright with Xray so caves aren't pitch black.").defaultValue(true).build());

    public Xray() {
        super(Category.Render, "xray", "See ores, chests and spawners through the ground. Works with Sodium.");
    }

    private void apply() {
        visible = Set.copyOf(blocks.get());
        reload();
    }

    private void reload() {
        mc.execute(() -> {
            if (mc.level != null) mc.levelExtractor.allChanged();
        });
    }

    @Override
    public void onActivate() {
        enabled = true;
        visible = Set.copyOf(blocks.get());
        if (fullbright.get()) {
            Fullbright fb = Modules.get().get(Fullbright.class);
            if (!fb.isActive()) fb.toggle();
        }
        reload();
    }

    @Override
    public void onDeactivate() {
        enabled = false;
        reload();
    }

    public static boolean hidden(Block b) {
        return enabled && !visible.contains(b);
    }

    /**
     * Occlusion overrides also feed the lighting engine. In singleplayer the built-in server shares these classes,
     * so skip them on server / shared worker threads to keep the saved world's lighting intact.
     */
    public static boolean occlusionSafe() {
        if (net.minecraft.client.Minecraft.getInstance().getSingleplayerServer() == null) return true;
        String t = Thread.currentThread().getName();
        return !(t.startsWith("Server") || t.startsWith("Worker-") || t.contains("IO-"));
    }
}
