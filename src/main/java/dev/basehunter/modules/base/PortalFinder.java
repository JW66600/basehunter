package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.ChunkDataEvent;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import dev.basehunter.module.Module;
import dev.basehunter.settings.SettingColor;
import dev.basehunter.event.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Logs every lit nether portal / end gateway / end portal you load, with the linked coordinates in the other
 * dimension. Random portals in the middle of nowhere are usually someone's way home.
 */
public class PortalFinder extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> netherPortals = sgGeneral.add(new BoolSetting.Builder().name("nether-portals").defaultValue(true).build());
    private final Setting<Boolean> endGateways = sgGeneral.add(new BoolSetting.Builder().name("end-gateways").defaultValue(true).build());
    private final Setting<Boolean> endPortals = sgGeneral.add(new BoolSetting.Builder().name("end-portals").description("Lit end portals (usually strongholds someone activated).").defaultValue(true).build());
    private final Setting<Integer> minSpawnDistance = sgGeneral.add(new IntSetting.Builder()
        .name("min-distance-from-spawn").defaultValue(1000).min(0).sliderMax(50000).build());
    private final Setting<Boolean> chat = sgGeneral.add(new BoolSetting.Builder().name("chat").defaultValue(true).build());
    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder()
        .name("color").defaultValue(new SettingColor(170, 0, 255, 60)).build());

    private final Map<Long, BlockPos> portals = new ConcurrentHashMap<>();

    public PortalFinder() {
        super(Category.BaseHunting, "portal-finder", "Logs portals you load with the matching coords in the other dimension.");
    }

    @Override
    public void onDeactivate() {
        portals.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        portals.clear();
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (mc.level == null) return;
        LevelChunk chunk = event.chunk();
        ChunkPos cp = chunk.getPos();
        if (Math.hypot(cp.getMiddleBlockX(), cp.getMiddleBlockZ()) < minSpawnDistance.get()) return;
        long key = cp.pack();
        if (portals.containsKey(key)) return;

        Set<Block> targets = new java.util.HashSet<>();
        if (netherPortals.get()) targets.add(Blocks.NETHER_PORTAL);
        if (endGateways.get()) targets.add(Blocks.END_GATEWAY);
        if (endPortals.get()) targets.add(Blocks.END_PORTAL);
        if (targets.isEmpty()) return;

        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection s = sections[i];
            if (s == null || s.hasOnlyAir() || !s.maybeHas(st -> targets.contains(st.getBlock()))) continue;
            int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                Block b = s.getBlockState(x, y, z).getBlock();
                if (!targets.contains(b)) continue;
                BlockPos pos = new BlockPos(cp.getMinBlockX() + x, baseY + y, cp.getMinBlockZ() + z);
                portals.put(key, pos);
                found(b, pos);
                return;
            }
        }
    }

    private void found(Block b, BlockPos pos) {
        String dim = Dims.name(mc.level);
        String type = b == Blocks.NETHER_PORTAL ? "Nether portal" : b == Blocks.END_GATEWAY ? "End gateway" : "End portal";
        String linked = "";
        if (b == Blocks.NETHER_PORTAL) {
            if (dim.equals("overworld")) linked = "nether " + (pos.getX() / 8) + ", " + (pos.getZ() / 8);
            else if (dim.equals("nether")) linked = "overworld " + (pos.getX() * 8) + ", " + (pos.getZ() * 8);
        }
        FindStore.appendLine("portals.csv", "time,dimension,type,x,y,z,linked", String.join(",",
            FindStore.now(), dim, type, String.valueOf(pos.getX()), String.valueOf(pos.getY()), String.valueOf(pos.getZ()), FindStore.csv(linked)));
        if (chat.get()) infoThrottled("(highlight)%s(default) at (highlight)%d, %d, %d(default)%s", type, pos.getX(), pos.getY(), pos.getZ(),
            linked.isEmpty() ? "" : " -> " + linked);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        for (BlockPos pos : portals.values()) {
            event.renderer.box(pos.getX() - 1, pos.getY() - 1, pos.getZ() - 1, pos.getX() + 2, pos.getY() + 3, pos.getZ() + 2,
                color.get(), color.get(), ShapeMode.Lines, 0);
        }
    }

    @Override
    public String getInfoString() {
        return String.valueOf(portals.size());
    }
}
