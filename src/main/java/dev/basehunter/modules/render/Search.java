package dev.basehunter.modules.render;

import dev.basehunter.event.ChunkDataEvent;
import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Highlights chosen blocks in every loaded chunk (spawners, shulkers, beds, portals...). */
public class Search extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder().name("blocks")
        .defaultValue(Blocks.SPAWNER, Blocks.SHULKER_BOX, Blocks.ENDER_CHEST,
            Blocks.NETHER_PORTAL, Blocks.END_PORTAL_FRAME, Blocks.BEACON, Blocks.ENCHANTING_TABLE,
            Blocks.ANCIENT_DEBRIS, Blocks.DIAMOND_BLOCK, Blocks.NETHERITE_BLOCK)
        .onChanged(v -> { if (isActive()) rescanAll(); }).build());
    private final Setting<Boolean> allShulkers = sgGeneral.add(new BoolSetting.Builder().name("all-shulker-colors").defaultValue(true).onChanged(v -> { if (isActive()) rescanAll(); }).build());
    private final Setting<Boolean> beds = sgGeneral.add(new BoolSetting.Builder().name("beds").description("Any colour bed - spawn points often mean a base.").defaultValue(true).onChanged(v -> { if (isActive()) rescanAll(); }).build());
    private final Setting<Integer> maxBlocks = sgGeneral.add(new IntSetting.Builder().name("max-shown").defaultValue(2000).range(50, 20000).build());
    private final Setting<ShapeMode> shape = sgGeneral.add(new EnumSetting.Builder<ShapeMode>().name("shape-mode").defaultValue(ShapeMode.Both).build());
    private final Setting<Boolean> tracers = sgGeneral.add(new BoolSetting.Builder().name("tracers").defaultValue(false).build());
    private final Setting<Boolean> chatAlert = sgGeneral.add(new BoolSetting.Builder().name("chat-alert").description("Says in chat when a new chunk has a match.").defaultValue(false).build());
    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 230)).build());

    private final Map<Long, List<BlockPos>> found = new ConcurrentHashMap<>();
    private Set<Block> wanted = Set.of();
    private int timer;

    public Search() {
        super(Category.Render, "search", "Highlights chosen blocks in all loaded chunks. Edit the block list in settings.");
    }

    @Override
    public void onActivate() { rescanAll(); }

    @Override
    public void onDeactivate() { found.clear(); }

    @EventHandler
    private void onLeave(GameLeftEvent event) { found.clear(); }

    private void rescanAll() {
        found.clear();
        wanted = Set.copyOf(blocks.get());
        if (mc.level == null || mc.player == null) return;
        int r = mc.options.getEffectiveRenderDistance();
        ChunkPos c = mc.player.chunkPosition();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            LevelChunk ch = mc.level.getChunkSource().getChunk(c.x() + x, c.z() + z, false);
            if (ch != null) scan(ch, false);
        }
    }

    private boolean match(Set<Block> w, Block b) {
        return w.contains(b) || (allShulkers.get() && b instanceof net.minecraft.world.level.block.ShulkerBoxBlock)
            || (beds.get() && b instanceof net.minecraft.world.level.block.BedBlock);
    }

    private void scan(LevelChunk ch, boolean alert) {
        Set<Block> w = wanted;
        if (w.isEmpty() && !allShulkers.get() && !beds.get()) return;
        List<BlockPos> list = new ArrayList<>();
        LevelChunkSection[] sections = ch.getSections();
        int minX = ch.getPos().getMinBlockX(), minZ = ch.getPos().getMinBlockZ();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s == null || s.hasOnlyAir() || !s.maybeHas(st -> match(w, st.getBlock()))) continue;
            int baseY = ch.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                if (match(w, s.getBlockState(x, y, z).getBlock())) list.add(new BlockPos(minX + x, baseY + y, minZ + z));
            }
        }
        long key = ch.getPos().pack();
        if (list.isEmpty()) { found.remove(key); return; }
        if (alert && chatAlert.get() && !found.containsKey(key)) info("Found (highlight)%d(default) matching blocks near (highlight)%d, %d", list.size(), list.get(0).getX(), list.get(0).getZ());
        found.put(key, list);
    }

    @EventHandler
    private void onChunk(ChunkDataEvent event) { scan(event.chunk(), true); }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        // Re-scan the chunks right around you every 2s so placed / broken blocks update.
        if (++timer < 40) return;
        timer = 0;
        ChunkPos c = mc.player.chunkPosition();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            LevelChunk ch = mc.level.getChunkSource().getChunk(c.x() + x, c.z() + z, false);
            if (ch != null) scan(ch, false);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        int n = 0;
        SettingColor side = color.get().copy();
        side.a = color.get().a / 5;
        for (List<BlockPos> l : found.values()) for (BlockPos pos : l) {
            if (n++ >= maxBlocks.get()) return;
            event.renderer.box(pos, side, color.get(), shape.get(), 0);
            if (tracers.get()) { Vec3 v = Vec3.atCenterOf(pos); event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, v.x, v.y, v.z, color.get()); }
        }
    }

    @Override
    public String getInfoString() { int n = 0; for (List<BlockPos> l : found.values()) n += l.size(); return String.valueOf(n); }
}
