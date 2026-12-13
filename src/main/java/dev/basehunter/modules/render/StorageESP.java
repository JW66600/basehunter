package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.Waypoints;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.vehicle.boat.AbstractChestBoat;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.entity.vehicle.minecart.MinecartHopper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every kind of storage, each with its own toggle and colour: chests, trapped chests, barrels, ender chests,
 * shulkers (in their own dye colour), hoppers, furnaces, dispensers/droppers, crafters, brewing stands, pots,
 * bookshelves, plus chest/hopper minecarts, chest boats and item frames. Also remembers containers you've opened
 * and alerts you to chunks packed with storage (stashes).
 */
public class StorageESP extends Module {
    private record Hit(AABB box, SettingColor color, boolean tracer) {}

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgBlocks = settings.createGroup("Blocks");
    private final SettingGroup sgEntities = settings.createGroup("Entities");
    private final SettingGroup sgOpened = settings.createGroup("Opened");
    private final SettingGroup sgStash = settings.createGroup("Stash Alert");

    // General
    private final Setting<ShapeMode> shape = sgGeneral.add(new EnumSetting.Builder<ShapeMode>().name("shape-mode").defaultValue(ShapeMode.Both).build());
    private final Setting<Integer> fill = sgGeneral.add(new IntSetting.Builder().name("fill-opacity").description("How see-through the box sides are (0-255).").defaultValue(50).range(0, 255).build());
    private final Setting<Boolean> tracers = sgGeneral.add(new BoolSetting.Builder().name("tracers").defaultValue(false).build());
    private final Setting<Boolean> tracersValuable = sgGeneral.add(new BoolSetting.Builder().name("tracers-only-valuable").description("Tracers only to shulkers, ender chests and chests.").defaultValue(true).visible(tracers::get).build());
    private final Setting<Integer> maxDistance = sgGeneral.add(new IntSetting.Builder().name("max-distance").description("0 = whole render distance.").defaultValue(0).range(0, 512).sliderRange(0, 256).build());
    private final Setting<Boolean> fadeWithDistance = sgGeneral.add(new BoolSetting.Builder().name("fade-with-distance").defaultValue(false).build());

    // Blocks
    private final Setting<Boolean> chests = bool(sgBlocks, "chests", true);
    private final Setting<SettingColor> chestColor = color(sgBlocks, "chest-color", 255, 165, 30, chests);
    private final Setting<Boolean> trapped = bool(sgBlocks, "trapped-chests", true);
    private final Setting<SettingColor> trappedColor = color(sgBlocks, "trapped-color", 255, 70, 50, trapped);
    private final Setting<Boolean> barrels = bool(sgBlocks, "barrels", true);
    private final Setting<SettingColor> barrelColor = color(sgBlocks, "barrel-color", 200, 130, 60, barrels);
    private final Setting<Boolean> enderChests = bool(sgBlocks, "ender-chests", true);
    private final Setting<SettingColor> enderColor = color(sgBlocks, "ender-color", 150, 40, 255, enderChests);
    private final Setting<Boolean> shulkers = bool(sgBlocks, "shulkers", true);
    private final Setting<Boolean> shulkerDye = sgBlocks.add(new BoolSetting.Builder().name("shulker-own-color").description("Use each shulker's dye colour.").defaultValue(true).visible(shulkers::get).build());
    private final Setting<SettingColor> shulkerColor = color(sgBlocks, "shulker-color", 255, 60, 220, shulkers);
    private final Setting<Boolean> hoppers = bool(sgBlocks, "hoppers", true);
    private final Setting<Boolean> furnaces = bool(sgBlocks, "furnaces", true);
    private final Setting<Boolean> dispensers = bool(sgBlocks, "dispensers-droppers", true);
    private final Setting<Boolean> crafters = bool(sgBlocks, "crafters", true);
    private final Setting<Boolean> brewing = bool(sgBlocks, "brewing-stands", true);
    private final Setting<SettingColor> utilColor = color(sgBlocks, "utility-color", 150, 150, 150, null);
    private final Setting<Boolean> pots = bool(sgBlocks, "decorated-pots", false);
    private final Setting<Boolean> bookshelves = bool(sgBlocks, "chiseled-bookshelves", false);
    private final Setting<Boolean> lecterns = bool(sgBlocks, "lecterns", false);
    private final Setting<Boolean> spawners = bool(sgBlocks, "spawners", true);
    private final Setting<Boolean> beacons = bool(sgBlocks, "beacons", true);
    private final Setting<SettingColor> rareColor = color(sgBlocks, "spawner-beacon-color", 60, 230, 255, null);

    // Entities
    private final Setting<Boolean> chestCarts = bool(sgEntities, "chest-minecarts", true);
    private final Setting<Boolean> hopperCarts = bool(sgEntities, "hopper-minecarts", true);
    private final Setting<Boolean> chestBoats = bool(sgEntities, "chest-boats", true);
    private final Setting<SettingColor> cartColor = color(sgEntities, "vehicle-color", 255, 200, 90, null);
    private final Setting<Boolean> itemFrames = bool(sgEntities, "item-frames", false);
    private final Setting<Boolean> onlyFilledFrames = sgEntities.add(new BoolSetting.Builder().name("only-frames-with-items").defaultValue(true).visible(itemFrames::get).build());
    private final Setting<SettingColor> frameColor = color(sgEntities, "frame-color", 230, 230, 230, itemFrames);

    // Opened
    private final Setting<Boolean> trackOpened = sgOpened.add(new BoolSetting.Builder().name("track-opened").description("Remembers containers you've opened this session.").defaultValue(true).build());
    private final Setting<Boolean> hideOpened = sgOpened.add(new BoolSetting.Builder().name("hide-opened").description("Hide them instead of greying them out.").defaultValue(false).visible(trackOpened::get).build());
    private final Setting<SettingColor> openedColor = color(sgOpened, "opened-color", 90, 90, 90, trackOpened);

    // Stash alert
    private final Setting<Boolean> stashAlert = sgStash.add(new BoolSetting.Builder().name("stash-alert").description("Alert when one chunk has lots of storage.").defaultValue(true).build());
    private final Setting<Integer> stashMin = sgStash.add(new IntSetting.Builder().name("min-containers").defaultValue(12).range(3, 100).sliderRange(3, 60).visible(stashAlert::get).build());
    private final Setting<Boolean> stashShulkerWeight = sgStash.add(new BoolSetting.Builder().name("shulkers-count-double").defaultValue(true).visible(stashAlert::get).build());
    private final Setting<Boolean> stashWaypoint = sgStash.add(new BoolSetting.Builder().name("add-waypoint").defaultValue(true).visible(stashAlert::get).build());
    private final Setting<Boolean> stashSound = sgStash.add(new BoolSetting.Builder().name("sound").defaultValue(true).visible(stashAlert::get).build());

    private volatile List<Hit> hits = List.of();
    private final Set<BlockPos> opened = ConcurrentHashMap.newKeySet();
    private final Set<Long> alertedChunks = new HashSet<>();
    private BlockPos lastClicked;
    private int timer, shulkerCount, chestCount, enderCount;

    public StorageESP() {
        super(Category.Render, "storage-esp", "Highlights every kind of storage, remembers opened ones and spots stashes.");
    }

    private Setting<Boolean> bool(SettingGroup g, String name, boolean def) {
        return g.add(new BoolSetting.Builder().name(name).defaultValue(def).build());
    }

    private Setting<SettingColor> color(SettingGroup g, String name, int r, int gr, int b, Setting<Boolean> visibleIf) {
        var builder = new ColorSetting.Builder().name(name).defaultValue(new SettingColor(r, gr, b, 255));
        if (visibleIf != null) builder.visible(visibleIf::get);
        return g.add(builder.build());
    }

    @EventHandler
    private void onLeave(GameLeftEvent e) { opened.clear(); alertedChunks.clear(); }

    // Remember what you open: the block you right-clicked just before a container screen opened.
    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (event.packet instanceof ServerboundUseItemOnPacket p) lastClicked = p.getHitResult().getBlockPos();
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (trackOpened.get() && event.packet instanceof ClientboundOpenScreenPacket && lastClicked != null) {
            opened.add(lastClicked);
            BlockPos other = otherChestHalf(lastClicked);
            if (other != null) opened.add(other);
            lastClicked = null;
        }
    }

    private BlockPos otherChestHalf(BlockPos pos) {
        if (mc.level == null) return null;
        var st = mc.level.getBlockState(pos);
        if (!(st.getBlock() instanceof net.minecraft.world.level.block.ChestBlock)) return null;
        try {
            var type = st.getValue(net.minecraft.world.level.block.ChestBlock.TYPE);
            if (type == net.minecraft.world.level.block.state.properties.ChestType.SINGLE) return null;
            return pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(st));
        } catch (Exception e) { return null; }
    }

    private SettingColor blockColor(BlockEntity be) {
        return switch (be) {
            case ShulkerBoxBlockEntity s when shulkers.get() -> {
                if (shulkerDye.get() && s.getColor() != null) {
                    int c = s.getColor().getTextureDiffuseColor();
                    yield new SettingColor((c >> 16) & 255, (c >> 8) & 255, c & 255, 255);
                }
                yield shulkerColor.get();
            }
            case EnderChestBlockEntity _ when enderChests.get() -> enderColor.get();
            case TrappedChestBlockEntity _ when trapped.get() -> trappedColor.get();
            case ChestBlockEntity _ when chests.get() && !(be instanceof TrappedChestBlockEntity) -> chestColor.get();
            case BarrelBlockEntity _ when barrels.get() -> barrelColor.get();
            case HopperBlockEntity _ when hoppers.get() -> utilColor.get();
            case AbstractFurnaceBlockEntity _ when furnaces.get() -> utilColor.get();
            case DispenserBlockEntity _ when dispensers.get() -> utilColor.get();
            case CrafterBlockEntity _ when crafters.get() -> utilColor.get();
            case BrewingStandBlockEntity _ when brewing.get() -> utilColor.get();
            case DecoratedPotBlockEntity _ when pots.get() -> utilColor.get();
            case ChiseledBookShelfBlockEntity _ when bookshelves.get() -> utilColor.get();
            case LecternBlockEntity _ when lecterns.get() -> utilColor.get();
            case SpawnerBlockEntity _ when spawners.get() -> rareColor.get();
            case BeaconBlockEntity _ when beacons.get() -> rareColor.get();
            default -> null;
        };
    }

    private static boolean valuable(BlockEntity be) {
        return be instanceof ShulkerBoxBlockEntity || be instanceof EnderChestBlockEntity || be instanceof ChestBlockEntity;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++timer < 10) return;
        timer = 0;
        List<Hit> out = new ArrayList<>();
        int shul = 0, ch = 0, en = 0;
        int r = mc.options.getEffectiveRenderDistance();
        double maxSq = maxDistance.get() == 0 ? Double.MAX_VALUE : (double) maxDistance.get() * maxDistance.get();
        ChunkPos center = mc.player.chunkPosition();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            LevelChunk c = mc.level.getChunkSource().getChunk(center.x() + x, center.z() + z, false);
            if (c == null) continue;
            int stash = 0;
            for (BlockEntity be : c.getBlockEntities().values()) {
                if (be instanceof ShulkerBoxBlockEntity) { shul++; stash += stashShulkerWeight.get() ? 2 : 1; }
                else if (be instanceof EnderChestBlockEntity) en++;
                else if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) { ch++; stash++; }
                SettingColor col = blockColor(be);
                if (col == null) continue;
                BlockPos p = be.getBlockPos();
                if (mc.player.distanceToSqr(Vec3.atCenterOf(p)) > maxSq) continue;
                if (trackOpened.get() && opened.contains(p)) {
                    if (hideOpened.get()) continue;
                    col = openedColor.get();
                }
                out.add(new Hit(new AABB(p), col, !tracersValuable.get() || valuable(be)));
            }
            if (stashAlert.get() && stash >= stashMin.get()) alertStash(c.getPos(), stash);
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e)) continue;
            SettingColor col = null;
            if (e instanceof MinecartChest && chestCarts.get()) col = cartColor.get();
            else if (e instanceof MinecartHopper && hopperCarts.get()) col = cartColor.get();
            else if (e instanceof AbstractChestBoat && chestBoats.get()) col = cartColor.get();
            else if (e instanceof ItemFrame f && itemFrames.get() && (!onlyFilledFrames.get() || !f.getItem().isEmpty())) col = frameColor.get();
            if (col == null || mc.player.distanceToSqr(e) > maxSq) continue;
            out.add(new Hit(e.getBoundingBox(), col, e instanceof MinecartChest || e instanceof AbstractChestBoat));
        }
        hits = out;
        shulkerCount = shul;
        chestCount = ch;
        enderCount = en;
    }

    private void alertStash(ChunkPos cp, int count) {
        if (!alertedChunks.add(cp.pack())) return;
        int x = cp.getMiddleBlockX(), z = cp.getMiddleBlockZ();
        warning("Stash: (highlight)%d(default) containers in chunk at (highlight)%d, %d", count, x, z);
        if (stashWaypoint.get()) Waypoints.add("Stash " + count + " (" + x + "," + z + ")", Dims.name(mc.level), x, (int) mc.player.getY(), z);
        if (stashSound.get()) mc.player.playSound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_PLING.value(), 1f, 1.6f);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        for (Hit h : hits) {
            SettingColor line = h.color();
            if (fadeWithDistance.get()) {
                double d = Math.sqrt(mc.player.distanceToSqr(h.box().getCenter()));
                line = line.copy();
                line.a = (int) Math.max(40, line.a * Math.min(1, 24 / Math.max(1, d) + 0.25));
            }
            SettingColor side = line.copy();
            side.a = Math.min(line.a, fill.get());
            event.renderer.box(h.box(), side, line, shape.get(), 0);
            if (tracers.get() && h.tracer()) {
                Vec3 c = h.box().getCenter();
                event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, c.x, c.y, c.z, line);
            }
        }
    }

    @Override
    public String getInfoString() {
        return "§d" + shulkerCount + "§7/§5" + enderCount + "§7/§6" + chestCount;
    }
}
