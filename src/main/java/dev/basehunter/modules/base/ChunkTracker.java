package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.ChunkDataEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import dev.basehunter.module.Module;
import dev.basehunter.settings.SettingColor;
import dev.basehunter.event.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * New/old chunk detection, the core of trail following.
 * <ul>
 *   <li><b>New</b>: the server sent a flowing-liquid update in a chunk we hadn't seen liquid flow in yet.
 *   Freshly generated chunks have liquids that start flowing as soon as they're generated, so nobody was here before you.</li>
 *   <li><b>Old</b>: the chunk arrived with liquids already flowing, meaning it was generated (and visited) earlier.</li>
 *   <li><b>Old gen</b>: the chunk's terrain is missing blocks that every modern-generated chunk has (copper ore, kelp,
 *   deepslate in the overworld; nether gold ore, blackstone, basalt in the nether), so it was generated in an old
 *   version (e.g. 1.12 on 2b2t). Areas of old-gen chunks far from spawn = old highways, old bases.</li>
 *   <li><b>Trail</b>: an old chunk surrounded by new chunks. A line of them is someone's travel path; follow it.</li>
 * </ul>
 */
public class ChunkTracker extends Module {
    public enum State { NEW, OLD }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgOldGen = settings.createGroup("Old Generation");
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> liquidDetection = sgGeneral.add(new BoolSetting.Builder()
        .name("liquid-detection").description("New/old chunk detection using liquid flow updates.").defaultValue(true).build());

    private final Setting<Boolean> strictLiquid = sgGeneral.add(new BoolSetting.Builder()
        .name("strict-liquid").description("Only count a flowing-liquid update as a new chunk when it flows right out of a source block. Fewer false new chunks.")
        .defaultValue(true).visible(liquidDetection::get).build());

    private final Setting<Boolean> paletteDetection = sgGeneral.add(new BoolSetting.Builder()
        .name("palette-detection").description("New/old chunk detection from how the server orders block palettes (1.18+ terrain, overworld). Works on every chunk, not only ones with water or lava.")
        .defaultValue(true).build());

    private final Setting<Boolean> activityDetection = sgGeneral.add(new BoolSetting.Builder()
        .name("activity-detection").description("Marks chunks where blocks were mined or broken since the server last loaded them, i.e. someone was here recently.")
        .defaultValue(true).build());

    private final Setting<Boolean> activityChat = sgGeneral.add(new BoolSetting.Builder()
        .name("activity-chat").description("Say in chat when a chunk with recent non-mining activity loads.").defaultValue(false).visible(activityDetection::get).build());

    private final Setting<Boolean> trails = sgGeneral.add(new BoolSetting.Builder()
        .name("highlight-trails").description("Old chunks surrounded by new chunks get the trail color.").defaultValue(true).build());

    private final Setting<Integer> trailNeighbours = sgGeneral.add(new IntSetting.Builder()
        .name("trail-min-new-neighbours").description("How many of the 8 neighbours must be new for an old chunk to count as trail.")
        .defaultValue(4).range(1, 8).sliderRange(1, 8).visible(trails::get).build());

    private final Setting<Boolean> logTrails = sgGeneral.add(new BoolSetting.Builder()
        .name("log-trail-chunks").description("Writes trail chunks to trails.csv so you can map them later.").defaultValue(true).build());

    private final Setting<Boolean> oldGenDetection = sgOldGen.add(new BoolSetting.Builder()
        .name("old-gen-detection").description("Detects chunks generated in old versions by missing modern blocks.").defaultValue(true).build());

    private final Setting<List<Block>> overworldMarkers = sgOldGen.add(new BlockListSetting.Builder()
        .name("overworld-modern-blocks")
        .description("If none of these appear at Y >= 0, the chunk is old gen. Only checked above Y=0 since servers regenerate below it.")
        .defaultValue(Blocks.COPPER_ORE, Blocks.DEEPSLATE, Blocks.DEEPSLATE_COPPER_ORE, Blocks.DEEPSLATE_IRON_ORE,
            Blocks.DEEPSLATE_COAL_ORE, Blocks.KELP, Blocks.KELP_PLANT, Blocks.SEAGRASS, Blocks.TALL_SEAGRASS,
            Blocks.GLOW_LICHEN, Blocks.AMETHYST_BLOCK, Blocks.CALCITE, Blocks.SMOOTH_BASALT, Blocks.POWDER_SNOW,
            Blocks.MOSS_BLOCK, Blocks.POINTED_DRIPSTONE, Blocks.DRIPSTONE_BLOCK, Blocks.TUFF)
        .build());

    private final Setting<List<Block>> netherMarkers = sgOldGen.add(new BlockListSetting.Builder()
        .name("nether-modern-blocks")
        .description("If none of these appear, the nether chunk is pre-1.16 gen.")
        .defaultValue(Blocks.NETHER_GOLD_ORE, Blocks.ANCIENT_DEBRIS, Blocks.BLACKSTONE, Blocks.BASALT,
            Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM, Blocks.SOUL_SOIL, Blocks.CRIMSON_STEM, Blocks.WARPED_STEM)
        .build());

    private final Setting<Integer> renderRadius = sgRender.add(new IntSetting.Builder()
        .name("render-radius").description("Chunks around you to draw.").defaultValue(32).min(1).sliderMax(64).build());

    private final Setting<Integer> renderY = sgRender.add(new IntSetting.Builder()
        .name("render-y").description("Y level of the chunk overlay. -999 = follow your feet.").defaultValue(-999).range(-999, 320).sliderRange(-64, 320).build());

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode").defaultValue(ShapeMode.Both).build());

    private final Setting<Boolean> showNew = sgRender.add(new BoolSetting.Builder().name("show-new").defaultValue(true).build());
    private final Setting<SettingColor> newColor = sgRender.add(new ColorSetting.Builder()
        .name("new-color").defaultValue(new SettingColor(255, 40, 40, 40)).visible(showNew::get).build());
    private final Setting<Boolean> showOld = sgRender.add(new BoolSetting.Builder().name("show-old").defaultValue(true).build());
    private final Setting<SettingColor> oldColor = sgRender.add(new ColorSetting.Builder()
        .name("old-color").defaultValue(new SettingColor(40, 255, 40, 40)).visible(showOld::get).build());
    private final Setting<SettingColor> trailColor = sgRender.add(new ColorSetting.Builder()
        .name("trail-color").defaultValue(new SettingColor(0, 200, 255, 90)).visible(trails::get).build());
    private final Setting<Boolean> showActivity = sgRender.add(new BoolSetting.Builder().name("show-activity").defaultValue(true).build());
    private final Setting<SettingColor> activityColor = sgRender.add(new ColorSetting.Builder()
        .name("activity-color").defaultValue(new SettingColor(200, 60, 255, 70)).visible(showActivity::get).build());
    private final Setting<Boolean> showOldGen = sgRender.add(new BoolSetting.Builder().name("show-old-gen").defaultValue(true).build());
    private final Setting<SettingColor> oldGenColor = sgRender.add(new ColorSetting.Builder()
        .name("old-gen-color").defaultValue(new SettingColor(255, 210, 0, 50)).visible(showOldGen::get).build());

    private final Setting<Boolean> showHistory = sgRender.add(new BoolSetting.Builder().name("show-history")
        .description("Also draw new/old chunks remembered from earlier sessions (Base Map history), fainter.").defaultValue(true).build());

    private final Map<Long, State> states = new ConcurrentHashMap<>();
    private final Set<Long> oldGen = ConcurrentHashMap.newKeySet();
    private final Set<Long> activity = ConcurrentHashMap.newKeySet();
    private final Set<Long> loggedTrails = ConcurrentHashMap.newKeySet();
    private Level lastLevel;

    public ChunkTracker() {
        super(Category.BaseHunting, "chunk-tracker", "New/old chunk + old-generation detection and trail highlighting.");
    }

    @Override
    public void onDeactivate() {
        clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        clear();
    }

    private void clear() {
        states.clear();
        oldGen.clear();
        activity.clear();
        loggedTrails.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.level != lastLevel) {
            clear();
            lastLevel = mc.level;
        }
    }

    public State getState(int cx, int cz) {
        return states.get(ChunkPos.pack(cx, cz));
    }

    /** Live view of liquid-based chunk states (packed ChunkPos -> state). */
    public Map<Long, State> states() {
        return states;
    }

    public boolean hasActivity(int cx, int cz) {
        return activity.contains(ChunkPos.pack(cx, cz));
    }

    public Set<Long> oldGenChunks() { return oldGen; }
    public Set<Long> activityChunks() { return activity; }

    /** Human readable verdict for the HUD. */
    public String verdict(ChunkPos c) {
        State st = getState(c.x(), c.z());
        String v = st == null ? "§7unknown" : st == State.NEW ? "§anew" : "§cold (visited)";
        if (isOldGen(c.x(), c.z())) v += " §6old gen";
        if (hasActivity(c.x(), c.z())) v += " §drecent activity";
        return v;
    }

    public boolean isOldGen(int cx, int cz) {
        return oldGen.contains(ChunkPos.pack(cx, cz));
    }

    // Runs on the network thread.
    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!liquidDetection.get()) return;
        if (event.packet instanceof ClientboundBlockUpdatePacket p) {
            handleUpdate(p.getPos(), p.getBlockState());
        } else if (event.packet instanceof ClientboundSectionBlocksUpdatePacket p) {
            p.runUpdates(this::handleUpdate);
        }
    }

    private void handleUpdate(BlockPos pos, BlockState state) {
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty() || fluid.isSource()) return;
        long key = ChunkPos.pack(pos);
        if (states.containsKey(key)) return;
        if (strictLiquid.get() && mc.level != null) {
            boolean fromSource = false;
            for (net.minecraft.core.Direction d : new net.minecraft.core.Direction[]{net.minecraft.core.Direction.EAST,
                net.minecraft.core.Direction.WEST, net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.UP}) {
                if (mc.level.getBlockState(pos.relative(d)).getFluidState().isSource()) { fromSource = true; break; }
            }
            if (!fromSource) return;
        }
        if (states.putIfAbsent(key, State.NEW) == null) FindStore.newChunks++;
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        LevelChunk chunk = event.chunk();
        if (chunk == null || mc.level == null) return;
        long key = chunk.getPos().pack();
        LevelChunkSection[] sections = chunk.getSections();

        if (paletteDetection.get() || activityDetection.get()) {
            dev.basehunter.util.ChunkForensics.Result r = dev.basehunter.util.ChunkForensics.analyze(chunk, Dims.isOverworld(mc.level));
            if (paletteDetection.get() && Dims.isOverworld(mc.level) && r.sections() > 0 && !states.containsKey(key)) {
                State st = r.fresh() ? State.NEW : State.OLD;
                if (states.putIfAbsent(key, st) == null) { if (st == State.NEW) FindStore.newChunks++; else FindStore.oldChunks++; }
            }
            if (activityDetection.get() && r.activity() && activity.add(key) && activityChat.get()) {
                var cp = chunk.getPos();
                info("Recent activity at (highlight)%d %d %d(default): removed %s", cp.getMiddleBlockX(), r.activityY(), cp.getMiddleBlockZ(),
                    dev.basehunter.util.ChunkForensics.names(r.removed(), 4));
            }
        }

        if (liquidDetection.get() && !states.containsKey(key)) {
            outer:
            for (LevelChunkSection section : sections) {
                if (section == null || section.hasOnlyAir()) continue;
                if (!section.maybeHas(s -> !s.getFluidState().isEmpty() && !s.getFluidState().isSource())) continue;
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    FluidState f = section.getFluidState(x, y, z);
                    if (!f.isEmpty() && !f.isSource()) {
                        if (states.putIfAbsent(key, State.OLD) == null) FindStore.oldChunks++;
                        break outer;
                    }
                }
            }
        }

        if (oldGenDetection.get() && !oldGen.contains(key)) {
            if (detectOldGen(chunk, sections)) {
                oldGen.add(key);
                FindStore.oldGenChunks++;
            }
        }
    }

    private boolean detectOldGen(LevelChunk chunk, LevelChunkSection[] sections) {
        boolean overworld = Dims.isOverworld(mc.level), nether = Dims.isNether(mc.level);
        if (!overworld && !nether) return false;
        Set<Block> markers = Set.copyOf(overworld ? overworldMarkers.get() : netherMarkers.get());
        if (markers.isEmpty()) return false;
        Block terrain = overworld ? Blocks.STONE : Blocks.NETHERRACK;

        boolean hasTerrain = false;
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section == null || section.hasOnlyAir()) continue;
            if (overworld && chunk.getSectionYFromSectionIndex(i) < 0) continue;
            if (section.maybeHas(s -> markers.contains(s.getBlock()))) {
                // Palettes can contain stale entries, so confirm with a real scan.
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    if (markers.contains(section.getBlockState(x, y, z).getBlock())) return false;
                }
            }
            if (!hasTerrain && section.maybeHas(s -> s.is(terrain))) hasTerrain = true;
        }
        return hasTerrain;
    }

    private int newNeighbours(int cx, int cz) {
        int n = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            if (states.get(ChunkPos.pack(cx + dx, cz + dz)) == State.NEW) n++;
        }
        return n;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null || mc.level == null) return;
        int r = renderRadius.get();
        ChunkPos center = mc.player.chunkPosition();
        double y = renderY.get() == -999 ? Math.floor(mc.player.getY()) : renderY.get();
        String dim = Dims.name(mc.level);

        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int cx = center.x() + dx, cz = center.z() + dz;
            long key = ChunkPos.pack(cx, cz);
            SettingColor c = null;
            State s = states.get(key);

            if (s == State.OLD && trails.get() && newNeighbours(cx, cz) >= trailNeighbours.get()) {
                c = trailColor.get();
                if (logTrails.get() && loggedTrails.add(key)) {
                    FindStore.appendLine("trails.csv", "time,dimension,x,z", FindStore.now() + "," + dim + "," + ((cx << 4) + 8) + "," + ((cz << 4) + 8));
                }
            } else if (s == State.NEW && showNew.get()) c = newColor.get();
            else if (s == State.OLD && showOld.get()) c = oldColor.get();
            if (showActivity.get() && activity.contains(key)) c = activityColor.get();
            else if (showOldGen.get() && oldGen.contains(key) && c == null) c = oldGenColor.get();

            if (c == null && s == null && showHistory.get()) {
                Byte f = dev.basehunter.util.ChunkHistory.chunks().get(key);
                if (f != null) {
                    SettingColor h = null;
                    if (showActivity.get() && (f & dev.basehunter.util.ChunkHistory.ACTIVITY) != 0) h = activityColor.get();
                    else if (showNew.get() && (f & dev.basehunter.util.ChunkHistory.NEW) != 0) h = newColor.get();
                    else if (showOld.get() && (f & dev.basehunter.util.ChunkHistory.OLD) != 0) h = oldColor.get();
                    if (h != null) { SettingColor hc = h.copy(); hc.a = Math.max(8, h.a / 2); c = hc; }
                }
            }
            if (c == null) continue;
            double x1 = cx << 4, z1 = cz << 4;
            event.renderer.sideHorizontal(x1, y, z1, x1 + 16, z1 + 16, c, c.copy().a(Math.min(255, c.a * 3)), shapeMode.get());
        }
    }

    @Override
    public String getInfoString() {
        return states.size() + "/" + oldGen.size() + (activity.isEmpty() ? "" : " §d" + activity.size());
    }
}
