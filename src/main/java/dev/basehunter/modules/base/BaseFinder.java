package dev.basehunter.modules.base;

import dev.basehunter.event.ChunkDataEvent;
import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.Dir;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import dev.basehunter.util.BaseMarks;
import dev.basehunter.util.ChatUtils;
import dev.basehunter.util.Color;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.util.Waypoints;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import dev.basehunter.mixin.BaseSpawnerAccessor;
import dev.basehunter.util.ChunkForensics;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Base detector.
 * <ul>
 *   <li>Scores every chunk by player-made blocks, with diminishing returns so one big wall can't fake a base.</li>
 *   <li>Recognises natural structures (villages, trial chambers, ancient cities, strongholds, mineshafts, bastions,
 *   end cities, ruined portals, monuments, ruins, jungle temples) by their signature blocks and ignores the blocks
 *   they generate with, so they stop showing up as false bases.</li>
 *   <li>Extra evidence: signs with writing, anything on the nether roof, tamed / name-tagged / chested animals,
 *   variety of player blocks.</li>
 *   <li>Player traces: sideways deepslate/basalt, placed / activated / lit spawners, dug tunnels, blocks removed since
 *   the chunk last loaded (palette), traded villagers, stasis pearls.</li>
 *   <li>Joins neighbouring chunks into one base, gives its real centre (x, y, z from the blocks themselves),
 *   a type (stash, farm, roof base, portal, base) and a confidence, and updates the find when it turns out bigger.</li>
 *   <li>Block ESP outlines every suspicious block through walls, merged into clean shapes and coloured by type.</li>
 *   <li>Scanning is spread over ticks with a time budget, so joining a busy server doesn't freeze the game.</li>
 * </ul>
 */
public class BaseFinder extends Module {
    public enum EspMode { Off, BasesOnly, AllSuspicious }

    private static final int CAT_STORAGE = 0, CAT_REDSTONE = 1, CAT_VALUABLE = 2, CAT_BUILD = 3, CAT_PORTAL = 4, CAT_TRACE = 5, CATS = 6;

    private final SettingGroup sgDetect = settings.getDefaultGroup();
    private final SettingGroup sgAccuracy = settings.createGroup("Accuracy");
    private final SettingGroup sgTraces = settings.createGroup("Player Traces");
    private final SettingGroup sgEsp = settings.createGroup("Block ESP");
    private final SettingGroup sgBlocks = settings.createGroup("Blocks");
    private final SettingGroup sgEntities = settings.createGroup("Entities");
    private final SettingGroup sgAlert = settings.createGroup("Alerts");
    private final SettingGroup sgRender = settings.createGroup("Markers");

    // ---- Detection ----
    private final Setting<Integer> threshold = sgDetect.add(new IntSetting.Builder().name("score-threshold")
        .description("Base score needed to report it. Lower finds more, higher only finds big bases.").defaultValue(40).min(1).sliderRange(5, 300).build());
    private final Setting<Integer> minSpawnDistance = sgDetect.add(new IntSetting.Builder().name("min-distance-from-spawn")
        .description("Ignore everything closer than this to 0,0 (spawn is one giant ruin on most anarchy servers).").defaultValue(2000).min(0).sliderMax(50000).build());
    private final Setting<Integer> dedupeRadius = sgDetect.add(new IntSetting.Builder().name("merge-radius")
        .description("Finds within this many chunks of each other count as the same base.").defaultValue(6).min(0).sliderMax(32).build());
    private final Setting<Boolean> updateFinds = sgDetect.add(new BoolSetting.Builder().name("update-finds")
        .description("When more of a base loads in, update its score, centre and waypoint.").defaultValue(true).build());
    private final Setting<Boolean> learn = sgDetect.add(new BoolSetting.Builder().name("learn-from-marks")
        .description("Blocks that keep showing up in finds you marked 'not a base' count for less.").defaultValue(true).build());
    private final Setting<Boolean> respectMarks = sgDetect.add(new BoolSetting.Builder().name("hide-not-a-base")
        .description("Never report a spot again once you marked it 'not a base'.").defaultValue(true).build());
    private final Setting<Integer> growthAlert = sgDetect.add(new IntSetting.Builder().name("growth-alert-percent")
        .description("Alert again when a known base's score grows by this much.").defaultValue(60).range(10, 500).visible(updateFinds::get).build());

    // ---- Accuracy ----
    private final Setting<Boolean> structureFilter = sgAccuracy.add(new BoolSetting.Builder().name("structure-filter")
        .description("Ignore blocks that natural structures generate with, near those structures.").defaultValue(true).build());
    private final Setting<Integer> filterStrength = sgAccuracy.add(new IntSetting.Builder().name("filter-strength")
        .description("How much natural-structure blocks are discounted (100 = ignored completely).").defaultValue(95).range(0, 100).visible(structureFilter::get).build());
    private final Setting<Integer> saturation = sgAccuracy.add(new IntSetting.Builder().name("saturation")
        .description("A block type's score levels off after about this many. Stops one huge obsidian wall from counting as a base.").defaultValue(12).range(1, 64).build());
    private final Setting<Integer> diversityBonus = sgAccuracy.add(new IntSetting.Builder().name("variety-bonus")
        .description("Extra score for each different player block type past 2. Real bases use lots of different blocks.").defaultValue(4).range(0, 20).build());
    private final Setting<Integer> signWeight = sgAccuracy.add(new IntSetting.Builder().name("written-sign-weight")
        .description("Score per sign with writing on it (natural signs are always blank).").defaultValue(12).range(0, 50).build());
    private final Setting<Integer> roofWeight = sgAccuracy.add(new IntSetting.Builder().name("nether-roof-weight")
        .description("Score per block above the nether roof (nothing generates up there).").defaultValue(3).range(0, 20).build());
    private final Setting<Integer> minChunkScore = sgAccuracy.add(new IntSetting.Builder().name("min-chunk-score")
        .description("A chunk needs this much to join a base, and to show in block ESP.").defaultValue(8).range(1, 60).build());
    private final Setting<Integer> maxCluster = sgAccuracy.add(new IntSetting.Builder().name("max-base-chunks")
        .description("Largest group of chunks treated as one base.").defaultValue(64).range(4, 400).build());
    private final Setting<Integer> scanBudget = sgAccuracy.add(new IntSetting.Builder().name("scan-budget-ms")
        .description("Max milliseconds per tick spent scanning chunks. Lower = smoother, higher = faster scans.").defaultValue(3).range(1, 20).build());

    // ---- Player traces ----
    private final Setting<Boolean> rotatedTrace = sgTraces.add(new BoolSetting.Builder().name("rotated-deepslate")
        .description("Deepslate or basalt lying sideways. Terrain always generates it upright, so sideways = placed by a player (hidden underground bases).").defaultValue(true).build());
    private final Setting<Integer> rotatedWeight = sgTraces.add(new IntSetting.Builder().name("rotated-weight")
        .description("Max score a chunk gets from sideways deepslate.").defaultValue(30).range(0, 100).visible(rotatedTrace::get).build());
    private final Setting<Boolean> spawnerTrace = sgTraces.add(new BoolSetting.Builder().name("spawners")
        .description("Placed spawners (no dungeon/mineshaft/fortress around them), spawners a player has been near, and spawners lit up with torches.").defaultValue(true).build());
    private final Setting<Integer> placedSpawnerWeight = sgTraces.add(new IntSetting.Builder().name("placed-spawner-weight").defaultValue(30).range(0, 100).visible(spawnerTrace::get).build());
    private final Setting<Integer> activeSpawnerWeight = sgTraces.add(new IntSetting.Builder().name("activated-spawner-weight")
        .description("A natural spawner whose timer moved, so a player was within 16 blocks of it at some point.").defaultValue(6).range(0, 50).visible(spawnerTrace::get).build());
    private final Setting<Integer> litSpawnerWeight = sgTraces.add(new IntSetting.Builder().name("lit-spawner-weight")
        .description("An activated spawner with torches/lights right next to it (disabled or turned into a farm).").defaultValue(15).range(0, 50).visible(spawnerTrace::get).build());
    private final Setting<Boolean> tunnelTrace = sgTraces.add(new BoolSetting.Builder().name("tunnels")
        .description("Straight dug tunnels (1-2 wide, 2-3 tall) underground. Caves are never that straight.").defaultValue(true).build());
    private final Setting<Integer> tunnelLength = sgTraces.add(new IntSetting.Builder().name("tunnel-min-length").defaultValue(10).range(5, 40).visible(tunnelTrace::get).build());
    private final Setting<Integer> tunnelWeight = sgTraces.add(new IntSetting.Builder().name("tunnel-weight")
        .description("Max score a chunk gets from tunnels. Kept low so a lone travel tunnel isn't a base, but a tunnel network is.").defaultValue(20).range(0, 100).visible(tunnelTrace::get).build());
    private final Setting<Boolean> skyTrace = sgTraces.add(new BoolSetting.Builder().name("sky-builds")
        .description("Anything built above the highest natural terrain (overworld).").defaultValue(true).build());
    private final Setting<Integer> skyY = sgTraces.add(new IntSetting.Builder().name("sky-build-y").description("Blocks at or above this Y count. Natural terrain tops out around 260.")
        .defaultValue(270).range(200, 319).visible(skyTrace::get).build());
    private final Setting<Integer> skyWeight = sgTraces.add(new IntSetting.Builder().name("sky-build-weight").defaultValue(40).range(0, 100).visible(skyTrace::get).build());
    private final Setting<Boolean> bedrockTrace = sgTraces.add(new BoolSetting.Builder().name("placed-bedrock")
        .description("Bedrock where it can't generate (above the bottom floor, below the nether roof).").defaultValue(true).build());
    private final Setting<Integer> bedrockWeight = sgTraces.add(new IntSetting.Builder().name("bedrock-weight").defaultValue(60).range(0, 100).visible(bedrockTrace::get).build());
    private final Setting<Boolean> portalTrace = sgTraces.add(new BoolSetting.Builder().name("lit-portals")
        .description("Lit nether portals. Ruined portals generate unlit, so a lit one was made or lit by a player.").defaultValue(true).build());
    private final Setting<Integer> portalWeight = sgTraces.add(new IntSetting.Builder().name("lit-portal-weight").defaultValue(45).range(0, 100).visible(portalTrace::get).build());
    private final Setting<Boolean> bubbleTrace = sgTraces.add(new BoolSetting.Builder().name("bubble-elevators")
        .description("Upward bubble columns (soul sand under water): item and player elevators.").defaultValue(true).build());
    private final Setting<Integer> bubbleWeight = sgTraces.add(new IntSetting.Builder().name("bubble-weight").defaultValue(45).range(0, 100).visible(bubbleTrace::get).build());
    private final Setting<Boolean> activityTrace = sgTraces.add(new BoolSetting.Builder().name("recent-activity")
        .description("Blocks removed since the server last loaded the chunk (read from its block palette): someone was here recently.").defaultValue(true).build());
    private final Setting<Integer> activityWeight = sgTraces.add(new IntSetting.Builder().name("activity-weight").defaultValue(20).range(0, 100).visible(activityTrace::get).build());
    private final Setting<Integer> minedOreWeight = sgTraces.add(new IntSetting.Builder().name("mined-ore-weight")
        .description("Same, but for ores only (someone mining).").defaultValue(4).range(0, 50).visible(activityTrace::get).build());
    private final Setting<Integer> villagerWeight = sgTraces.add(new IntSetting.Builder().name("traded-villager-weight")
        .description("Villagers above novice level have been traded with (trading halls).").defaultValue(6).range(0, 50).build());
    private final Setting<Integer> stasisWeight = sgTraces.add(new IntSetting.Builder().name("stasis-pearl-weight")
        .description("An ender pearl hanging still in a stasis chamber.").defaultValue(25).range(0, 100).build());

    // ---- Block ESP ----
    private final Setting<EspMode> espMode = sgEsp.add(new EnumSetting.Builder<EspMode>().name("block-esp")
        .description("Outline suspicious blocks through walls. BasesOnly: only inside reported bases.").defaultValue(EspMode.AllSuspicious).build());
    private final Setting<ShapeMode> espShape = sgEsp.add(new EnumSetting.Builder<ShapeMode>().name("shape").defaultValue(ShapeMode.Both).build());
    private final Setting<Boolean> espMerge = sgEsp.add(new BoolSetting.Builder().name("merge-outlines")
        .description("Neighbouring blocks of the same kind share one outline instead of a box each.").defaultValue(true).build());
    private final Setting<Integer> espRange = sgEsp.add(new IntSetting.Builder().name("range").description("Blocks.").defaultValue(160).range(16, 512).build());
    private final Setting<Integer> espFill = sgEsp.add(new IntSetting.Builder().name("fill-opacity").defaultValue(28).range(0, 255).build());
    private final Setting<Integer> espMax = sgEsp.add(new IntSetting.Builder().name("max-blocks").description("Cap on outlined blocks, for FPS.").defaultValue(6000).range(200, 50000).build());
    private final Setting<Boolean> espStorage = sgEsp.add(new BoolSetting.Builder().name("storage").description("Chests, barrels, shulkers, ender chests.").defaultValue(true).build());
    private final Setting<SettingColor> cStorage = sgEsp.add(new ColorSetting.Builder().name("storage-color").defaultValue(new SettingColor(255, 140, 40, 255)).build());
    private final Setting<Boolean> espRedstone = sgEsp.add(new BoolSetting.Builder().name("redstone").description("Hoppers, pistons, observers, farms.").defaultValue(true).build());
    private final Setting<SettingColor> cRedstone = sgEsp.add(new ColorSetting.Builder().name("redstone-color").defaultValue(new SettingColor(235, 235, 235, 255)).build());
    private final Setting<Boolean> espValuable = sgEsp.add(new BoolSetting.Builder().name("valuable").description("Beacons, ore blocks, anvils, enchanting tables.").defaultValue(true).build());
    private final Setting<SettingColor> cValuable = sgEsp.add(new ColorSetting.Builder().name("valuable-color").defaultValue(new SettingColor(80, 230, 255, 255)).build());
    private final Setting<Boolean> espBuild = sgEsp.add(new BoolSetting.Builder().name("build").description("Concrete, glass, beds, banners, carpets, signs...").defaultValue(true).build());
    private final Setting<SettingColor> cBuild = sgEsp.add(new ColorSetting.Builder().name("build-color").defaultValue(new SettingColor(150, 150, 150, 200)).build());
    private final Setting<Boolean> espPortal = sgEsp.add(new BoolSetting.Builder().name("portals").defaultValue(true).build());
    private final Setting<SettingColor> cPortal = sgEsp.add(new ColorSetting.Builder().name("portal-color").defaultValue(new SettingColor(170, 90, 255, 255)).build());
    private final Setting<Boolean> espTrace = sgEsp.add(new BoolSetting.Builder().name("traces").description("Sideways deepslate, suspicious spawners and dug tunnels.").defaultValue(true).build());
    private final Setting<SettingColor> cTrace = sgEsp.add(new ColorSetting.Builder().name("trace-color").defaultValue(new SettingColor(255, 70, 200, 255)).build());

    // ---- Blocks ----
    private final Setting<List<Block>> highBlocks = sgBlocks.add(new BlockListSetting.Builder().name("high-value-blocks")
        .description("Blocks that basically never generate naturally.").defaultValue(defaultHigh()).build());
    private final Setting<Integer> highWeight = sgBlocks.add(new IntSetting.Builder().name("high-weight").defaultValue(10).min(0).sliderMax(50).build());
    private final Setting<List<Block>> mediumBlocks = sgBlocks.add(new BlockListSetting.Builder().name("medium-value-blocks")
        .description("Blocks that are uncommon in nature (redstone, hoppers, portals...).").defaultValue(defaultMedium()).build());
    private final Setting<Integer> mediumWeight = sgBlocks.add(new IntSetting.Builder().name("medium-weight").defaultValue(3).min(0).sliderMax(20).build());
    private final Setting<List<Block>> lowBlocks = sgBlocks.add(new BlockListSetting.Builder().name("low-value-blocks")
        .description("Blocks that also show up in villages and structures. Only matter in bulk.").defaultValue(defaultLow()).build());
    private final Setting<Integer> lowWeight = sgBlocks.add(new IntSetting.Builder().name("low-weight").defaultValue(1).min(0).sliderMax(10).build());
    private final Setting<List<Block>> certainBlocks = sgBlocks.add(new BlockListSetting.Builder().name("certain-blocks")
        .description("Blocks that can never generate. Enough of them in one chunk is a find on its own, whatever the score.").defaultValue(defaultCertain()).build());
    private final Setting<Integer> certainCount = sgBlocks.add(new IntSetting.Builder().name("certain-count")
        .description("How many certain blocks in one chunk make it a find. 1 also catches dropped shulkers on highways.").defaultValue(2).range(1, 20).build());

    // ---- Entities ----
    private final Setting<Set<EntityType<?>>> entities = sgEntities.add(new EntityTypeListSetting.Builder().name("entities")
        .description("Entities that hint at a base.")
        .defaultValue(EntityTypes.ITEM_FRAME, EntityTypes.GLOW_ITEM_FRAME, EntityTypes.ARMOR_STAND, EntityTypes.END_CRYSTAL,
            EntityTypes.HOPPER_MINECART, EntityTypes.FURNACE_MINECART, EntityTypes.TNT_MINECART)
        .build());
    private final Setting<Integer> entityWeight = sgEntities.add(new IntSetting.Builder().name("entity-weight").defaultValue(4).min(0).sliderMax(30).build());
    private final Setting<Integer> tamedWeight = sgEntities.add(new IntSetting.Builder().name("tamed-pet-weight").defaultValue(8).min(0).sliderMax(30).build());
    private final Setting<Integer> namedWeight = sgEntities.add(new IntSetting.Builder().name("name-tagged-weight").defaultValue(8).min(0).sliderMax(30).build());
    private final Setting<Integer> chestedWeight = sgEntities.add(new IntSetting.Builder().name("chested-animal-weight")
        .description("Donkey/mule/llama carrying a chest (mobile stash).").defaultValue(15).min(0).sliderMax(50).build());
    private final Setting<Integer> mapArtWeight = sgEntities.add(new IntSetting.Builder().name("map-art-weight")
        .description("Item frames holding maps (map art walls, base maps).").defaultValue(12).min(0).sliderMax(40).build());
    private final Setting<Integer> leashedWeight = sgEntities.add(new IntSetting.Builder().name("leashed-mob-weight")
        .description("Mobs tied to fences with leads.").defaultValue(8).min(0).sliderMax(30).build());
    private final Setting<Integer> chestBoatWeight = sgEntities.add(new IntSetting.Builder().name("chest-boat-weight")
        .description("Boats and minecarts with chests away from mineshafts: mobile storage.").defaultValue(10).min(0).sliderMax(40).build());
    private final Setting<Integer> armorStandWeight = sgEntities.add(new IntSetting.Builder().name("dressed-armor-stand-weight")
        .description("Armor stands wearing armor or holding items.").defaultValue(10).min(0).sliderMax(40).build());
    private final Setting<Integer> frameWeight = sgEntities.add(new IntSetting.Builder().name("item-frame-weight")
        .description("Item frames outside the End. Outside end cities they never generate.").defaultValue(40).min(0).sliderMax(80).build());
    private final Setting<Integer> boatWeight = sgEntities.add(new IntSetting.Builder().name("boat-weight")
        .description("Any boat. Boats never spawn on their own.").defaultValue(6).min(0).sliderMax(40).build());
    private final Setting<Integer> herdSize = sgEntities.add(new IntSetting.Builder().name("animal-pen-size")
        .description("This many farm animals in one chunk counts as an animal pen.").defaultValue(12).range(4, 60).build());
    private final Setting<Integer> herdWeight = sgEntities.add(new IntSetting.Builder().name("animal-pen-weight").defaultValue(45).min(0).sliderMax(80).build());
    private final Setting<Integer> entityScanDelay = sgEntities.add(new IntSetting.Builder().name("scan-delay").description("Ticks between entity scans.").defaultValue(20).min(1).sliderMax(100).build());

    // ---- Alerts ----
    private final Setting<Boolean> chat = sgAlert.add(new BoolSetting.Builder().name("chat").defaultValue(true).build());
    private final Setting<Boolean> toast = sgAlert.add(new BoolSetting.Builder().name("toast").defaultValue(true).build());
    private final Setting<Boolean> sound = sgAlert.add(new BoolSetting.Builder().name("sound").defaultValue(true).build());
    private final Setting<Boolean> waypoint = sgAlert.add(new BoolSetting.Builder().name("add-waypoint").defaultValue(true).build());

    // ---- Markers ----
    private final Setting<Boolean> renderBeam = sgRender.add(new BoolSetting.Builder().name("beam").description("A vertical line at each base's centre.").defaultValue(true).build());
    private final Setting<Boolean> renderTracer = sgRender.add(new BoolSetting.Builder().name("tracers").defaultValue(true).build());
    private final Setting<Boolean> renderChunks = sgRender.add(new BoolSetting.Builder().name("chunk-outline").description("Outline the chunks a base covers.").defaultValue(false).build());
    private final Setting<Integer> renderDistance = sgRender.add(new IntSetting.Builder().name("render-distance").description("Blocks.").defaultValue(3000).min(64).sliderMax(20000).build());

    // ---- Structures ----
    private enum Struct {
        VILLAGE("village", 3), TRIAL("trial chamber", 2), ANCIENT_CITY("ancient city", 3), STRONGHOLD("stronghold", 3),
        DUNGEON("dungeon/mineshaft", 1), BASTION("bastion", 2), END_CITY("end city", 2), RUINED_PORTAL("ruined portal", 1),
        MONUMENT("ocean monument", 2), RUINS("ruins/temple", 1), JUNGLE_TEMPLE("jungle temple", 1);

        final String label;
        final int radius;
        Struct(String label, int radius) { this.label = label; this.radius = radius; }
    }

    private static final Map<Block, Struct> SIGNATURES = new HashMap<>();
    private static final EnumMap<Struct, Set<Block>> NATURAL = new EnumMap<>(Struct.class);

    static {
        SIGNATURES.put(Blocks.BELL, Struct.VILLAGE);
        SIGNATURES.put(Blocks.VAULT, Struct.TRIAL);
        SIGNATURES.put(Blocks.TRIAL_SPAWNER, Struct.TRIAL);
        SIGNATURES.put(Blocks.SCULK_SHRIEKER, Struct.ANCIENT_CITY);
        SIGNATURES.put(Blocks.REINFORCED_DEEPSLATE, Struct.ANCIENT_CITY);
        SIGNATURES.put(Blocks.END_PORTAL_FRAME, Struct.STRONGHOLD);
        SIGNATURES.put(Blocks.INFESTED_STONE_BRICKS, Struct.STRONGHOLD);
        SIGNATURES.put(Blocks.GILDED_BLACKSTONE, Struct.BASTION);
        SIGNATURES.put(Blocks.CRYING_OBSIDIAN, Struct.RUINED_PORTAL);
        SIGNATURES.put(Blocks.PRISMARINE_BRICKS, Struct.MONUMENT);
        SIGNATURES.put(Blocks.DARK_PRISMARINE, Struct.MONUMENT);
        SIGNATURES.put(Blocks.SUSPICIOUS_SAND, Struct.RUINS);
        SIGNATURES.put(Blocks.SUSPICIOUS_GRAVEL, Struct.RUINS);
        // checked in combination after the scan: cobweb+rail (mineshaft), purpur in the End, jungle temple parts

        natural(Struct.VILLAGE, "_bed", "chest", "barrel", "furnace", "smoker", "crafting_table", "composter", "lectern", "loom",
            "cartography", "grindstone", "smithing", "stonecutter", "fletching", "cauldron", "brewing_stand", "bell", "glass",
            "torch", "lantern", "_carpet", "flower_pot", "potted_", "farmland", "hay_block", "bookshelf", "terracotta", "_wool");
        natural(Struct.TRIAL, "crafter", "dispenser", "dropper", "hopper", "chest", "barrel", "decorated_pot", "copper", "tuff",
            "redstone", "candle", "vault", "spawner");
        natural(Struct.ANCIENT_CITY, "candle", "chest", "_wool", "_carpet", "lantern", "soul_fire", "skull", "redstone_lamp", "sculk");
        natural(Struct.STRONGHOLD, "iron_bars", "chest", "bookshelf", "torch", "iron_door", "button", "end_portal", "cobweb", "ladder");
        natural(Struct.DUNGEON, "chest", "rail", "torch", "cobweb", "fence", "spawner");
        natural(Struct.BASTION, "gold_block", "chest", "chain", "lantern", "gilded", "magma", "soul");
        natural(Struct.RUINED_PORTAL, "obsidian", "gold_block", "netherrack", "magma", "chest", "iron_bars");
        natural(Struct.MONUMENT, "sea_lantern", "gold_block", "sponge", "prismarine");
        natural(Struct.RUINS, "terracotta", "decorated_pot", "glass", "candle", "tnt", "chest", "_wool", "_carpet");
        natural(Struct.JUNGLE_TEMPLE, "piston", "repeater", "redstone", "dispenser", "tripwire", "lever", "chest");
        NATURAL.put(Struct.END_CITY, null); // null = everything
    }

    private static void natural(Struct s, String... parts) {
        Set<Block> set = new HashSet<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            String path = BuiltInRegistries.BLOCK.getKey(b).getPath();
            for (String p : parts) if (path.contains(p)) { set.add(b); break; }
        }
        NATURAL.put(s, set);
    }

    // ---- State ----
    private static final class ChunkInfo {
        final Map<Block, long[]> counts = new HashMap<>(); // block -> [count, sumX, sumY, sumZ]
        int structs;
        int signs; long signX, signY, signZ;
        int roof; long roofX, roofY, roofZ;
        int rot; long rotX, rotY, rotZ;
        int tunnels, tunnelCells; long tunX, tunY, tunZ, tunLen;
        int placedSp, activeSp, litSp; long spX, spY, spZ; int spN;
        int sky, bedrock, portal, bubble; long exX, exY, exZ; int exN; // sky builds / placed bedrock / lit portals / elevators
        ChunkForensics.Result forensics;
        long[] trace = new long[16];
        int tn;

        void addTrace(long p) {
            if (tn == trace.length) trace = Arrays.copyOf(trace, tn * 2);
            if (tn < 4096) trace[tn++] = p;
        }
        long[] pos = new long[64];
        Block[] blocks = new Block[64];
        int n;

        void addBlock(long p, Block b) {
            if (n == pos.length) {
                pos = Arrays.copyOf(pos, n * 2);
                blocks = Arrays.copyOf(blocks, n * 2);
            }
            pos[n] = p;
            blocks[n++] = b;
        }
    }

    /** Running totals for one chunk or a whole base. */
    private final class Acc {
        double score, wx, wy, wz, w, blockPoints;
        final double[] cat = new double[CATS];
        double roofPts, signPts, entityPts, rotPts, tunnelPts, spawnerPts, activityPts, extraPts, certainPts;
        int sky, bedrock, portal, bubble, certainChunks, frames, boats, pens;
        final Map<Block, Integer> counts = new HashMap<>();
        final Set<Block> removed = new HashSet<>();
        int signs, roof, filtered, rot, tunnels, placedSp, activeSp, litSp, minedOres, villagers, pearls;

        void point(double x, double y, double z, double weight) {
            wx += x * weight; wy += y * weight; wz += z * weight; w += weight;
        }
    }

    private record BaseRec(String dim, Set<Long> chunks, FindStore.Find[] find, boolean adopted) {}

    private final Map<Long, ChunkInfo> infos = new HashMap<>();
    private final Map<Long, double[]> entityScores = new HashMap<>(); // chunk -> [score, sumX, sumY, sumZ, villagers, pearls]
    private final Map<Long, ChunkForensics.Result> forensics = new HashMap<>();
    private final Map<Long, Integer> spawnerFirstDelay = new HashMap<>();
    private final Map<Block, Integer> weights = new HashMap<>();
    private final Map<Block, Integer> cats = new HashMap<>();
    private final Set<Block> interest = new HashSet<>();
    private final Set<Block> certain = new HashSet<>();
    private final ConcurrentLinkedQueue<Long> queue = new ConcurrentLinkedQueue<>();
    private final Set<Long> queued = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> rescanAt = new ConcurrentHashMap<>();
    private final List<BaseRec> bases = new ArrayList<>();
    private final Set<Long> scanned = new HashSet<>();
    private final Map<Long, Integer> pendingEval = new LinkedHashMap<>(); // chunk -> tick it was queued

    // ESP buffers, rebuilt when something changes
    private long[] espPos = new long[0];
    private byte[] espCat = new byte[0], espExcl = new byte[0];
    private int espN;
    private boolean espDirty;
    private int timer, ticks;
    private String infoDim = "";

    public static BaseFinder INSTANCE;

    public BaseFinder() {
        super(Category.BaseHunting, "base-finder", "Finds bases: scores chunks for player-made blocks, filters natural structures, outlines suspicious blocks.");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        rebuildWeights();
        if (mc.level != null && mc.player != null) {
            int r = mc.options.renderDistance().get();
            ChunkPos c = mc.player.chunkPosition();
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                LevelChunk lc = mc.level.getChunkSource().getChunk(c.x() + x, c.z() + z, false);
                if (lc != null) analyze(lc);
                enqueue(ChunkPos.pack(c.x() + x, c.z() + z));
            }
        }
    }

    @Override
    public void onDeactivate() {
        clearScan();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        clearScan();
        bases.clear();
    }

    private void clearScan() {
        infos.clear();
        entityScores.clear();
        forensics.clear();
        spawnerFirstDelay.clear();
        scanned.clear();
        pendingEval.clear();
        queue.clear();
        queued.clear();
        rescanAt.clear();
        espN = 0;
    }

    private void rebuildWeights() {
        weights.clear();
        cats.clear();
        interest.clear();
        for (Block b : lowBlocks.get()) weights.put(b, lowWeight.get());
        for (Block b : mediumBlocks.get()) weights.put(b, mediumWeight.get());
        for (Block b : highBlocks.get()) weights.put(b, highWeight.get());
        certain.clear();
        certain.addAll(certainBlocks.get());
        for (Block b : certain) weights.putIfAbsent(b, highWeight.get());
        for (Block b : weights.keySet()) cats.put(b, category(b));
        interest.addAll(weights.keySet());
        interest.addAll(SIGNATURES.keySet());
        interest.addAll(List.of(Blocks.COBWEB, Blocks.RAIL, Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR,
            Blocks.CHISELED_STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.TRIPWIRE_HOOK));
    }

    private static int category(Block b) {
        String p = BuiltInRegistries.BLOCK.getKey(b).getPath();
        if (p.contains("shulker_box") || p.contains("chest") || p.equals("barrel")) return CAT_STORAGE;
        if (p.equals("nether_portal") || p.equals("end_portal_frame")) return CAT_PORTAL;
        if (p.contains("hopper") || p.contains("observer") || p.contains("piston") || p.contains("comparator") || p.contains("repeater")
            || p.contains("dropper") || p.contains("dispenser") || p.contains("slime") || p.contains("honey_block") || p.contains("redstone")
            || p.contains("rail") || p.contains("target") || p.contains("crafter") || p.contains("note_block") || p.contains("daylight")) return CAT_REDSTONE;
        if (p.equals("beacon") || p.contains("netherite_block") || p.equals("diamond_block") || p.equals("emerald_block") || p.contains("anvil")
            || p.equals("enchanting_table") || p.equals("conduit") || p.equals("respawn_anchor") || p.equals("lodestone") || p.equals("gold_block")
            || p.contains("dragon_head") || p.contains("wither_skeleton")) return CAT_VALUABLE;
        return CAT_BUILD;
    }

    // ---- Scanning (budgeted) ----

    private void enqueue(long key) {
        if (queued.add(key)) queue.add(key);
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (event.chunk() == null || mc.level == null) return;
        analyze(event.chunk());
        enqueue(event.chunk().getPos().pack());
    }

    /** Palette reading has to happen right when the chunk arrives. */
    private void analyze(LevelChunk chunk) {
        if (!activityTrace.get()) return;
        ChunkForensics.Result r = ChunkForensics.analyze(chunk, Dims.isOverworld(mc.level));
        long key = chunk.getPos().pack();
        if (r.activity() || !r.removedOres().isEmpty()) forensics.put(key, r);
        else forensics.remove(key);
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        // Blocks changed while we're here (someone building, chests placed): rescan that chunk, at most every 2 s.
        if (event.packet instanceof ClientboundBlockUpdatePacket p) {
            if (interest.contains(p.getBlockState().getBlock()) || p.getBlockState().isAir()) scheduleRescan(p.getPos());
        } else if (event.packet instanceof ClientboundSectionBlocksUpdatePacket p) {
            p.runUpdates((pos, state) -> { if (interest.contains(state.getBlock())) scheduleRescan(pos); });
        }
    }

    private void scheduleRescan(BlockPos pos) {
        rescanAt.putIfAbsent(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4), System.currentTimeMillis() + 2000);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;
        FindStore.ensureLoaded();
        ticks++;
        String dim = Dims.name(mc.level);
        if (!dim.equals(infoDim)) { infoDim = dim; clearScan(); onActivate(); }

        long now = System.currentTimeMillis();
        if (!rescanAt.isEmpty()) rescanAt.entrySet().removeIf(e -> { if (e.getValue() <= now) { enqueue(e.getKey()); return true; } return false; });

        if (weights.isEmpty()) rebuildWeights();
        long deadline = System.nanoTime() + scanBudget.get() * 1_000_000L;
        Set<Long> evaluated = new HashSet<>();
        Long key;
        while (System.nanoTime() < deadline && (key = queue.poll()) != null) {
            queued.remove(key);
            LevelChunk c = mc.level.getChunkSource().getChunk(ChunkPos.getX(key), ChunkPos.getZ(key), false);
            if (c == null) continue;
            scanned.add(key);
            boolean had = infos.containsKey(key);
            if (scanChunk(c) || had) {
                espDirty = true;
                pendingEval.putIfAbsent(key, ticks);
                ChunkInfo ci = infos.get(key);
                if (ci != null && ci.structs != 0) {
                    // A structure turned up: re-judge everything around it (may retract a false alarm).
                    int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
                    for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                        long n = ChunkPos.pack(cx + dx, cz + dz);
                        if (infos.containsKey(n)) pendingEval.putIfAbsent(n, ticks);
                    }
                }
            }
        }

        // Judge a chunk only once everything around it has been scanned, so a structure in the next chunk
        // can't be missed. Chunks at the edge of view wait for their neighbours to load (up to 10 s).
        if (!pendingEval.isEmpty()) {
            var it = pendingEval.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                long k = e.getKey();
                if (!neighbourhoodReady(k) && ticks - e.getValue() < 200) continue;
                it.remove();
                if (!evaluated.contains(k)) evaluate(ChunkPos.getX(k), ChunkPos.getZ(k), evaluated);
            }
        }

        if (++timer >= entityScanDelay.get()) {
            timer = 0;
            scanEntities();
            for (long k : new ArrayList<>(entityScores.keySet())) if (!evaluated.contains(k)) evaluate(ChunkPos.getX(k), ChunkPos.getZ(k), evaluated);
        }

        if (ticks % 200 == 0) purgeFar();
        if (espDirty && ticks % 5 == 0) rebuildEsp();
    }

    private boolean neighbourhoodReady(long key) {
        int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            long n = ChunkPos.pack(cx + dx, cz + dz);
            if (queued.contains(n)) return false;
            if (!scanned.contains(n)) {
                if (mc.level.getChunkSource().getChunk(cx + dx, cz + dz, false) != null) return false; // loaded, scan pending
                return false; // not loaded yet: wait for it
            }
        }
        return true;
    }

    /** @return true if the chunk has anything of interest. */
    private boolean scanChunk(LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        long key = pos.pack();
        FindStore.chunksScanned++;
        if (Math.hypot(pos.getMiddleBlockX(), pos.getMiddleBlockZ()) < minSpawnDistance.get()) { infos.remove(key); return false; }

        boolean nether = Dims.isNether(mc.level), end = Dims.isEnd(mc.level), overworld = !nether && !end;
        ChunkInfo ci = new ChunkInfo();
        int minY = mc.level.getMinY();
        LevelChunkSection[] sections = chunk.getSections();
        int bx = pos.getMinBlockX(), bz = pos.getMinBlockZ();

        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section == null || section.hasOnlyAir()) continue;
            int by = chunk.getSectionYFromSectionIndex(i) << 4;
            boolean roof = nether && by >= 128;
            boolean sky = overworld && skyTrace.get() && by + 15 >= skyY.get();
            // Bedrock outside its natural layers: overworld above the bottom section, nether between floor and roof sections.
            if (bedrockTrace.get() && !end && section.maybeHas(s -> s.is(Blocks.BEDROCK))) {
                for (int y = 0; y < 16; y++) {
                    int wy = by + y;
                    boolean naturalLayer = nether ? wy < 5 || wy >= 123 && wy <= 127 : wy < minY + 5;
                    if (naturalLayer) continue;
                    for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
                        if (section.getBlockState(x, y, z).is(Blocks.BEDROCK)) { ci.bedrock++; extra(ci, bx + x, wy, bz + z); }
                }
            }
            if (!roof && !sky && !section.maybeHas(s -> interest.contains(s.getBlock()) || rotated(s) || special(s))) continue;

            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState state = section.getBlockState(x, y, z);
                if (state.isAir()) continue;
                Block block = state.getBlock();
                int wx = bx + x, wy = by + y, wz = bz + z;
                if (roof && block != Blocks.BEDROCK) {
                    ci.roof++; ci.roofX += wx; ci.roofY += wy; ci.roofZ += wz;
                }
                if (sky && wy >= skyY.get()) { ci.sky++; extra(ci, wx, wy, wz); }
                if (portalTrace.get() && block == Blocks.NETHER_PORTAL) { ci.portal++; extra(ci, wx, wy, wz); }
                else if (bubbleTrace.get() && block == Blocks.BUBBLE_COLUMN && !state.getValue(net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN)) {
                    ci.bubble++; extra(ci, wx, wy, wz);
                }
                if (rotated(state)) {
                    ci.rot++; ci.rotX += wx; ci.rotY += wy; ci.rotZ += wz;
                    ci.addTrace(BlockPos.asLong(wx, wy, wz));
                    continue;
                }
                if (!interest.contains(block)) continue;
                long[] c = ci.counts.computeIfAbsent(block, b -> new long[4]);
                c[0]++; c[1] += wx; c[2] += wy; c[3] += wz;
                Struct sig = SIGNATURES.get(block);
                if (sig != null) ci.structs |= 1 << sig.ordinal();
                if (weights.containsKey(block) && ci.n < 4096) ci.addBlock(BlockPos.asLong(wx, wy, wz), block);
            }
        }

        if (ci.counts.containsKey(Blocks.COBWEB) && ci.counts.containsKey(Blocks.RAIL)) ci.structs |= 1 << Struct.DUNGEON.ordinal();
        if (end && (ci.counts.containsKey(Blocks.PURPUR_BLOCK) || ci.counts.containsKey(Blocks.PURPUR_PILLAR))) ci.structs |= 1 << Struct.END_CITY.ordinal();
        if (ci.counts.containsKey(Blocks.CHISELED_STONE_BRICKS) && ci.counts.containsKey(Blocks.MOSSY_COBBLESTONE) && ci.counts.containsKey(Blocks.TRIPWIRE_HOOK))
            ci.structs |= 1 << Struct.JUNGLE_TEMPLE.ordinal();

        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be instanceof SignBlockEntity sign && hasWriting(sign)) {
                BlockPos p = be.getBlockPos();
                ci.signs++; ci.signX += p.getX(); ci.signY += p.getY(); ci.signZ += p.getZ();
            } else if (be instanceof SpawnerBlockEntity sp) {
                checkSpawner(sp, ci, nether);
            }
        }

        if (tunnelTrace.get() && !end) scanTunnels(chunk, ci, nether);
        ci.forensics = activityTrace.get() ? forensics.get(key) : null;

        boolean any = ci.n > 0 || ci.structs != 0 || ci.signs > 0 || ci.roof > 0 || ci.rot > 0 || ci.tunnels > 0
            || ci.placedSp + ci.activeSp > 0 || ci.forensics != null || ci.exN > 0;
        if (any) infos.put(key, ci);
        else if (infos.remove(key) != null) return true;
        return any;
    }

    // ---- Player traces ----

    private boolean special(BlockState s) {
        return portalTrace.get() && s.is(Blocks.NETHER_PORTAL) || bubbleTrace.get() && s.is(Blocks.BUBBLE_COLUMN);
    }

    private static void extra(ChunkInfo ci, int x, int y, int z) {
        ci.exX += x; ci.exY += y; ci.exZ += z; ci.exN++;
        ci.addTrace(BlockPos.asLong(x, y, z));
    }

    private boolean rotated(BlockState s) {
        if (!rotatedTrace.get()) return false;
        if (!s.is(Blocks.DEEPSLATE) && !s.is(Blocks.BASALT)) return false;
        return s.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y;
    }

    private static final Set<Block> SPAWNER_COMPANIONS = Set.of(Blocks.MOSSY_COBBLESTONE, Blocks.COBWEB, Blocks.RAIL,
        Blocks.OAK_FENCE, Blocks.DARK_OAK_FENCE, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS,
        Blocks.INFESTED_STONE_BRICKS, Blocks.END_PORTAL_FRAME, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
        Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, Blocks.GILDED_BLACKSTONE);

    private static final Set<Block> LIGHTS = Set.of(Blocks.TORCH, Blocks.WALL_TORCH, Blocks.SOUL_TORCH, Blocks.SOUL_WALL_TORCH,
        Blocks.REDSTONE_TORCH, Blocks.REDSTONE_WALL_TORCH, Blocks.LANTERN, Blocks.SOUL_LANTERN, Blocks.GLOWSTONE,
        Blocks.SHROOMLIGHT, Blocks.SEA_LANTERN, Blocks.JACK_O_LANTERN, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE,
        Blocks.OCHRE_FROGLIGHT, Blocks.VERDANT_FROGLIGHT, Blocks.PEARLESCENT_FROGLIGHT, Blocks.END_ROD);

    private void checkSpawner(SpawnerBlockEntity sp, ChunkInfo ci, boolean nether) {
        if (!spawnerTrace.get()) return;
        BlockPos p = sp.getBlockPos();
        int cx = p.getX() >> 4, cz = p.getZ() >> 4;
        boolean neighboursLoaded = mc.level.hasChunk(cx - 1, cz) && mc.level.hasChunk(cx + 1, cz)
            && mc.level.hasChunk(cx, cz - 1) && mc.level.hasChunk(cx, cz + 1);
        int companions = 0, lights = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) for (int dy = -3; dy <= 3; dy++) for (int dz = -4; dz <= 4; dz++) {
            Block b = mc.level.getBlockState(m.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz)).getBlock();
            if (SPAWNER_COMPANIONS.contains(b)) companions++;
            if (Math.abs(dx) <= 2 && Math.abs(dy) <= 2 && Math.abs(dz) <= 2 && LIGHTS.contains(b)) lights++;
        }
        // Unloaded neighbours read as air, so only call it "placed" when we could see the whole room.
        boolean natural = companions >= 3 || !neighboursLoaded;
        if (natural) ci.structs |= 1 << Struct.DUNGEON.ordinal();

        // The timer changes as soon as WE get within 16 blocks, so judge it by the value from when it first loaded.
        int delay = spawnerFirstDelay.computeIfAbsent(p.asLong(), k -> ((BaseSpawnerAccessor) sp.getSpawner()).basehunter$getSpawnDelay());
        boolean activated = delay != 20 && !(nether && delay == 0);
        boolean lit = activated && lights > 0;

        boolean counted = false;
        if (!natural) { ci.placedSp++; counted = true; }
        if (activated) { ci.activeSp++; counted = true; }
        if (lit) ci.litSp++;
        if (counted) {
            ci.spX += p.getX(); ci.spY += p.getY(); ci.spZ += p.getZ(); ci.spN++;
            ci.addTrace(p.asLong());
        }
    }

    private BlockState st(LevelChunk chunk, BlockPos.MutableBlockPos m, int x, int y, int z) {
        m.set(x, y, z);
        if ((x >> 4) == chunk.getPos().x() && (z >> 4) == chunk.getPos().z()) return chunk.getBlockState(m);
        return mc.level.getBlockState(m);
    }

    private static boolean open(BlockState s) {
        if (s.isAir()) return true;
        if (!s.getFluidState().isEmpty()) return false;
        if (s.is(Blocks.LADDER) || s.is(Blocks.SCAFFOLDING)) return true;
        return s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    private static boolean solid(BlockState s) {
        return !open(s) && s.getFluidState().isEmpty();
    }

    /** Height (2-3) and width (1-2) of a clean tunnel cross-section starting at x,y,z, packed as h*10+w, or 0. */
    private int section(LevelChunk c, BlockPos.MutableBlockPos m, int x, int y, int z, boolean alongX) {
        int px = alongX ? 0 : 1, pz = alongX ? 1 : 0; // perpendicular step
        if (!open(st(c, m, x, y, z)) || !solid(st(c, m, x, y - 1, z))) return 0;
        int h = 1;
        while (h <= 3 && open(st(c, m, x, y + h, z))) h++;
        if (h < 2 || h > 3 || !solid(st(c, m, x, y + h, z))) return 0;
        for (int w = 1; w <= 2; w++) {
            boolean ok = true;
            // left wall
            for (int dy = 0; dy < h && ok; dy++) if (!solid(st(c, m, x - px, y + dy, z - pz))) ok = false;
            if (!ok) return 0;
            // columns 2..w must be open with floor and ceiling
            for (int i = 1; i < w && ok; i++) {
                int ax = x + px * i, az = z + pz * i;
                if (!solid(st(c, m, ax, y - 1, az)) || !solid(st(c, m, ax, y + h, az))) ok = false;
                for (int dy = 0; dy < h && ok; dy++) if (!open(st(c, m, ax, y + dy, az))) ok = false;
            }
            if (!ok) continue;
            // right wall
            boolean right = true;
            for (int dy = 0; dy < h && right; dy++) if (!solid(st(c, m, x + px * w, y + dy, z + pz * w))) right = false;
            if (right) return h * 10 + w;
        }
        return 0;
    }

    private void scanTunnels(LevelChunk chunk, ChunkInfo ci, boolean nether) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        int minY = mc.level.getMinY() + 5, minLen = tunnelLength.get();
        for (int lx = 0; lx < 16; lx++) for (int lz = 0; lz < 16; lz++) {
            int top = nether ? 118 : Math.min(100, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, lx, lz) - 8);
            int x = bx + lx, z = bz + lz;
            for (int y = minY; y < top; y++) {
                if (!open(st(chunk, m, x, y, z))) continue;
                for (int axis = 0; axis < 2; axis++) {
                    boolean alongX = axis == 0;
                    int dx = alongX ? 1 : 0, dz = alongX ? 0 : 1;
                    int sec = section(chunk, m, x, y, z, alongX);
                    if (sec == 0 || section(chunk, m, x - dx, y, z - dz, alongX) == sec) continue; // not the start of a run
                    int len = 1;
                    while (len < 64 && section(chunk, m, x + dx * len, y, z + dz * len, alongX) == sec) len++;
                    if (len < minLen) continue;
                    int h = sec / 10, w = sec % 10;
                    ci.tunnels++;
                    ci.tunnelCells += len * h * w;
                    ci.tunLen += len;
                    ci.tunX += (long) (x + dx * len / 2) * len; ci.tunY += (long) y * len; ci.tunZ += (long) (z + dz * len / 2) * len;
                    int px = alongX ? 0 : 1, pz = alongX ? 1 : 0;
                    for (int i = 0; i < len; i++) for (int j = 0; j < w; j++) for (int dy = 0; dy < h; dy++)
                        ci.addTrace(BlockPos.asLong(x + dx * i + px * j, y + dy, z + dz * i + pz * j));
                }
            }
        }
    }

    private static boolean hasWriting(SignBlockEntity s) {
        for (var line : s.getFrontText().getMessages(false)) if (!line.getString().isBlank()) return true;
        for (var line : s.getBackText().getMessages(false)) if (!line.getString().isBlank()) return true;
        return false;
    }

    private final Map<Long, Integer> herd = new HashMap<>();

    private void scanEntities() {
        entityScores.clear();
        herd.clear();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (dev.basehunter.util.FakeEntities.is(e) || e == mc.player || e instanceof net.minecraft.world.entity.player.Player) continue;
            int w = 0;
            if (entities.get().contains(e.getType())) w += entityWeight.get();
            if (e instanceof TamableAnimal t && t.isTame()) w += tamedWeight.get();
            if (e instanceof net.minecraft.world.entity.animal.equine.AbstractChestedHorse h && h.hasChest()) w += chestedWeight.get();
            if (e.hasCustomName()) w += namedWeight.get();
            if (e instanceof net.minecraft.world.entity.decoration.ItemFrame f && f.getItem().is(net.minecraft.world.item.Items.FILLED_MAP)) w += mapArtWeight.get();
            if (e instanceof net.minecraft.world.entity.Leashable l && l.isLeashed()) w += leashedWeight.get();
            if (e instanceof net.minecraft.world.entity.vehicle.boat.AbstractChestBoat) w += chestBoatWeight.get();
            if (e instanceof net.minecraft.world.entity.decoration.ArmorStand as) {
                boolean dressed = false;
                for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) if (!as.getItemBySlot(slot).isEmpty()) { dressed = true; break; }
                if (dressed) w += armorStandWeight.get();
            }
            boolean frame = e instanceof net.minecraft.world.entity.decoration.ItemFrame f2 && !Dims.isEnd(mc.level)
                && !f2.getItem().is(net.minecraft.world.item.Items.ELYTRA);
            boolean boat = e instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat;
            if (frame) w += frameWeight.get();
            if (boat) w += boatWeight.get();
            if (e instanceof net.minecraft.world.entity.animal.Animal && !(e instanceof TamableAnimal) && herdWeight.get() > 0) {
                herd.merge(e.chunkPosition().pack(), 1, Integer::sum);
            }
            boolean traded = e instanceof Villager v && v.getVillagerData().level() > 1;
            boolean pearl = e instanceof ThrownEnderpearl && e.getDeltaMovement().lengthSqr() < 0.0025;
            if (traded) w += villagerWeight.get();
            if (pearl) w += stasisWeight.get();
            if (w == 0) continue;
            ChunkPos cp = e.chunkPosition();
            if (Math.hypot(cp.getMiddleBlockX(), cp.getMiddleBlockZ()) < minSpawnDistance.get()) continue;
            double[] d = entityScores.computeIfAbsent(cp.pack(), k -> new double[9]);
            d[0] += w; d[1] += e.getX() * w; d[2] += e.getY() * w; d[3] += e.getZ() * w;
            if (traded) d[4]++;
            if (pearl) d[5]++;
            if (frame) d[6]++;
            if (boat) d[7]++;
        }
        // Animal pens: lots of farm animals packed into one chunk.
        // Pens often straddle chunk borders, so count every 2x2 chunk window and credit its fullest chunk.
        Set<Long> pens = new HashSet<>();
        for (long k0 : herd.keySet()) {
            int x0 = ChunkPos.getX(k0), z0 = ChunkPos.getZ(k0);
            for (int ox = -1; ox <= 0; ox++) for (int oz = -1; oz <= 0; oz++) {
                int total = 0, best = 0; long bestK = k0;
                for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++) {
                    long kk = ChunkPos.pack(x0 + ox + dx, z0 + oz + dz);
                    int n = herd.getOrDefault(kk, 0);
                    total += n;
                    if (n > best) { best = n; bestK = kk; }
                }
                if (total >= herdSize.get()) pens.add(bestK);
            }
        }
        for (long k : pens) {
            int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
            if (Math.hypot((cx << 4) + 8, (cz << 4) + 8) < minSpawnDistance.get()) continue;
            double w = herdWeight.get();
            double[] d = entityScores.computeIfAbsent(k, kk -> new double[9]);
            d[0] += w; d[1] += ((cx << 4) + 8) * w; d[2] += mc.player.getY() * w; d[3] += ((cz << 4) + 8) * w;
            d[8]++;
        }
    }

    private void purgeFar() {
        ChunkPos c = mc.player.chunkPosition();
        int keep = Math.max(48, mc.options.renderDistance().get() + 16);
        scanned.removeIf(k -> Math.max(Math.abs(ChunkPos.getX(k) - c.x()), Math.abs(ChunkPos.getZ(k) - c.z())) > keep);
        if (infos.entrySet().removeIf(e -> Math.max(Math.abs(ChunkPos.getX(e.getKey()) - c.x()), Math.abs(ChunkPos.getZ(e.getKey()) - c.z())) > keep)) espDirty = true;
        forensics.keySet().removeIf(k -> Math.max(Math.abs(ChunkPos.getX(k) - c.x()), Math.abs(ChunkPos.getZ(k) - c.z())) > keep);
        int bx = mc.player.getBlockX(), bz = mc.player.getBlockZ(), far = keep * 16;
        spawnerFirstDelay.keySet().removeIf(k -> Math.abs(BlockPos.getX(k) - bx) > far || Math.abs(BlockPos.getZ(k) - bz) > far);
    }

    // ---- Scoring ----

    /** Structures whose area reaches this chunk. */
    private int nearStructs(int cx, int cz) {
        if (!structureFilter.get()) return 0;
        int mask = 0;
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            ChunkInfo o = infos.get(ChunkPos.pack(cx + dx, cz + dz));
            if (o == null || o.structs == 0) continue;
            int d = Math.max(Math.abs(dx), Math.abs(dz));
            for (Struct s : Struct.values()) if ((o.structs & (1 << s.ordinal())) != 0 && d <= s.radius) mask |= 1 << s.ordinal();
        }
        return mask;
    }

    private boolean natural(Block b, int mask) {
        if (mask == 0) return false;
        for (Struct s : Struct.values()) {
            if ((mask & (1 << s.ordinal())) == 0) continue;
            Set<Block> set = NATURAL.get(s);
            if (set == null || set.contains(b)) return true;
        }
        return false;
    }

    /** Scores one chunk into acc (if given) and returns its score. */
    private double scoreChunk(int cx, int cz, Acc acc) {
        long key = ChunkPos.pack(cx, cz);
        ChunkInfo ci = infos.get(key);
        double[] ent = entityScores.get(key);
        if (ci == null && ent == null) return 0;
        double score = 0;
        if (ci != null) {
            int mask = nearStructs(cx, cz);
            double keep = 1 - filterStrength.get() / 100.0;
            int sat = saturation.get();
            int variety = 0, certainN = 0;
            boolean learnOn = learn.get();
            for (var e : ci.counts.entrySet()) {
                Integer w0 = weights.get(e.getKey());
                if (w0 == null || w0 == 0) continue;
                long[] c = e.getValue();
                boolean nat = natural(e.getKey(), mask);
                double pen = learnOn ? BaseMarks.penalty(e.getKey()) : 1;
                if (!nat && pen > 0.5 && certain.contains(e.getKey())) certainN += (int) c[0];
                double w = (nat ? w0 * keep : w0) * pen;
                double pts = w * sat * (1 - Math.exp(-c[0] / (double) sat));
                score += pts;
                if (!nat && w0 >= mediumWeight.get()) variety++;
                if (acc != null) {
                    if (nat) acc.filtered |= mask;
                    acc.blockPoints += pts;
                    acc.cat[cats.getOrDefault(e.getKey(), CAT_BUILD)] += pts;
                    if (!nat) acc.counts.merge(e.getKey(), (int) c[0], Integer::sum);
                    if (pts > 0.01) acc.point(c[1] / (double) c[0], c[2] / (double) c[0], c[3] / (double) c[0], pts);
                }
            }
            double vb = Math.max(0, variety - 2) * diversityBonus.get();
            double sp = signWeight.get() * 6 * (1 - Math.exp(-ci.signs / 6.0));
            double rp = roofWeight.get() * 40 * (1 - Math.exp(-ci.roof / 40.0));
            double rot = rotatedWeight.get() * (1 - Math.exp(-ci.rot / 6.0));
            double tun = tunnelWeight.get() * (1 - Math.exp(-ci.tunnelCells / 40.0));
            double spw = Math.min(120, placedSpawnerWeight.get() * ci.placedSp + activeSpawnerWeight.get() * ci.activeSp + litSpawnerWeight.get() * ci.litSp);
            double act = 0;
            ChunkForensics.Result fr = ci.forensics;
            if (fr != null) act = activityWeight.get() * (1 - Math.exp(-fr.removed().size() / 3.0)) + minedOreWeight.get() * (1 - Math.exp(-fr.removedOres().size() / 3.0));
            // Never-natural blocks: enough of them make the chunk a find by themselves (Trouser-Streak style).
            double cert = certainN >= certainCount.get() ? threshold.get() : 0;
            double ex = skyWeight.get() * (1 - Math.exp(-ci.sky / 4.0)) + bedrockWeight.get() * (1 - Math.exp(-ci.bedrock / 1.0))
                + portalWeight.get() * (1 - Math.exp(-ci.portal / 2.0)) + bubbleWeight.get() * (1 - Math.exp(-ci.bubble / 4.0));
            score += vb + sp + rp + rot + tun + spw + act + cert + ex;
            if (acc != null) {
                acc.certainPts += cert; acc.extraPts += ex;
                if (cert > 0) acc.certainChunks++;
                acc.sky += ci.sky; acc.bedrock += ci.bedrock; acc.portal += ci.portal; acc.bubble += ci.bubble;
                if (ci.exN > 0 && ex > 0) acc.point(ci.exX / (double) ci.exN, ci.exY / (double) ci.exN, ci.exZ / (double) ci.exN, ex);
            }
            if (acc != null) {
                acc.rotPts += rot; acc.tunnelPts += tun; acc.spawnerPts += spw; acc.activityPts += act;
                acc.rot += ci.rot; acc.tunnels += ci.tunnels; acc.placedSp += ci.placedSp; acc.activeSp += ci.activeSp; acc.litSp += ci.litSp;
                if (ci.rot > 0) acc.point(ci.rotX / (double) ci.rot, ci.rotY / (double) ci.rot, ci.rotZ / (double) ci.rot, rot);
                if (ci.tunLen > 0 && tun > 0) acc.point(ci.tunX / (double) ci.tunLen, ci.tunY / (double) ci.tunLen, ci.tunZ / (double) ci.tunLen, tun);
                if (ci.spN > 0) acc.point(ci.spX / (double) ci.spN, ci.spY / (double) ci.spN, ci.spZ / (double) ci.spN, spw);
                if (fr != null) {
                    acc.removed.addAll(fr.removed());
                    acc.minedOres += fr.removedOres().size();
                    acc.point((cx << 4) + 8, fr.activityY() == 0 ? 64 : fr.activityY(), (cz << 4) + 8, act);
                }
            }
            if (acc != null) {
                acc.signs += ci.signs; acc.roof += ci.roof; acc.signPts += sp; acc.roofPts += rp;
                if (ci.signs > 0) acc.point(ci.signX / (double) ci.signs, ci.signY / (double) ci.signs, ci.signZ / (double) ci.signs, sp);
                if (ci.roof > 0) acc.point(ci.roofX / (double) ci.roof, ci.roofY / (double) ci.roof, ci.roofZ / (double) ci.roof, rp);
            }
        }
        if (ent != null) {
            score += ent[0];
            if (acc != null) {
                acc.entityPts += ent[0]; acc.point(ent[1] / ent[0], ent[2] / ent[0], ent[3] / ent[0], ent[0]);
                if (ent.length > 5) { acc.villagers += (int) ent[4]; acc.pearls += (int) ent[5]; }
                if (ent.length > 8) { acc.frames += (int) ent[6]; acc.boats += (int) ent[7]; acc.pens += (int) ent[8]; }
            }
        }
        if (acc != null) acc.score += score;
        return score;
    }

    /** Groups neighbouring scoring chunks into one base, then reports or updates it. */
    private void evaluate(int sx, int sz, Set<Long> evaluated) {
        int min = minChunkScore.get();
        Map<Long, Double> memo = new HashMap<>();
        java.util.function.LongToDoubleFunction sc = k -> memo.computeIfAbsent(k, kk -> scoreChunk(ChunkPos.getX(kk), ChunkPos.getZ(kk), null));
        long seed = ChunkPos.pack(sx, sz);
        if (sc.applyAsDouble(seed) < min) { retract(Set.of(seed)); return; }

        Set<Long> cluster = new LinkedHashSet<>();
        ArrayDeque<Long> open = new ArrayDeque<>(List.of(seed));
        while (!open.isEmpty() && cluster.size() < maxCluster.get()) {
            long k = open.poll();
            if (cluster.contains(k) || sc.applyAsDouble(k) < min) continue;
            cluster.add(k);
            int x = ChunkPos.getX(k), z = ChunkPos.getZ(k);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                long n = ChunkPos.pack(x + dx, z + dz);
                if (!cluster.contains(n)) open.add(n);
            }
        }
        // Edges of the base: weaker neighbouring chunks still count.
        Set<Long> all = new LinkedHashSet<>(cluster);
        for (long k : cluster) {
            int x = ChunkPos.getX(k), z = ChunkPos.getZ(k);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                long n = ChunkPos.pack(x + dx, z + dz);
                if (sc.applyAsDouble(n) > 0) all.add(n);
            }
        }
        evaluated.addAll(all);

        Acc acc = new Acc();
        for (long k : all) scoreChunk(ChunkPos.getX(k), ChunkPos.getZ(k), acc);
        if (acc.score < threshold.get() || acc.w <= 0) { retract(all); return; }
        report(all, acc);
    }

    /** Withdraws this session's finds in these chunks that a newly seen structure explains away. */
    private void retract(Set<Long> chunks) {
        String dim = infoDim;
        for (BaseRec b : new ArrayList<>(bases)) {
            if (b.adopted() || !b.dim().equals(dim) || Collections.disjoint(b.chunks(), chunks)) continue;
            Acc a = new Acc();
            for (long k : b.chunks()) scoreChunk(ChunkPos.getX(k), ChunkPos.getZ(k), a);
            if (a.score >= threshold.get() * 0.6 || a.filtered == 0) continue;
            FindStore.Find f = b.find()[0];
            bases.remove(b);
            FindStore.remove(f);
            Waypoints.remove(f.dimension(), f.x(), f.z());
            List<String> names = new ArrayList<>();
            for (Struct s : Struct.values()) if ((a.filtered & (1 << s.ordinal())) != 0) names.add(s.label);
            if (chat.get()) info("False alarm at %d, %d: it's a %s. Removed.", f.x(), f.z(), String.join("/", names));
            espDirty = true;
        }
    }

    private String type(Acc a) {
        String t = baseType(a);
        return a.score >= threshold.get() * 5 ? "mega " + t : t;
    }

    private String baseType(Acc a) {
        double bp = Math.max(1, a.blockPoints);
        if (a.roofPts >= a.score * 0.4) return "roof base";
        if (a.sky > 0 && a.extraPts >= a.score * 0.4) return "sky base";
        if (a.bubble > 0 && a.extraPts >= a.score * 0.4) return "farm";
        if (a.spawnerPts >= a.score * 0.4 && (a.placedSp > 0 || a.litSp > 0)) return "spawner base";
        if (a.pearls > 0 && a.entityPts >= a.score * 0.3) return "stasis";
        if (a.rotPts >= a.score * 0.4) return "hidden base";
        if (a.tunnelPts >= a.score * 0.5) return "tunnels";
        if (a.activityPts >= a.score * 0.5) return "recent activity";
        if (a.cat[CAT_STORAGE] >= bp * 0.45 && a.cat[CAT_STORAGE] >= highWeight.get() * 3) return "stash";
        if (a.cat[CAT_REDSTONE] >= bp * 0.45) return "farm";
        if (a.cat[CAT_PORTAL] >= bp * 0.5) return "portal";
        return "base";
    }

    private int confidence(Acc a) {
        double c = 1 - Math.exp(-1.1 * a.score / threshold.get());
        if (a.filtered != 0) c *= 0.85;
        int distinct = a.counts.size();
        boolean traces = a.rot > 0 || a.placedSp > 0 || a.litSp > 0 || !a.removed.isEmpty() || a.certainChunks > 0 || a.bedrock > 0 || a.sky > 0;
        if (distinct <= 1 && a.signs == 0 && a.entityPts == 0 && !traces) c *= 0.75; // one block type only: could be a natural fluke
        return (int) Math.round(Mth.clamp(c, 0, 0.99) * 100);
    }

    private void report(Set<Long> chunks, Acc a) {
        String dim = Dims.name(mc.level);
        int x = (int) Math.floor(a.wx / a.w), y = (int) Math.floor(a.wy / a.w), z = (int) Math.floor(a.wz / a.w);
        int score = (int) Math.round(a.score);
        String type = type(a);
        int conf = confidence(a);
        String details = conf + "% | " + describe(a);

        BaseRec rec = null;
        int r = dedupeRadius.get();
        if (respectMarks.get()) {
            BaseMarks.Mark m = BaseMarks.near(dim, x, z, Math.max(48, r * 16));
            if (m != null && m.status() == BaseMarks.Status.NOT_BASE) return; // you said it isn't one
        }
        for (BaseRec b : bases) {
            if (!b.dim().equals(dim)) continue;
            FindStore.Find f = b.find()[0];
            if (!Collections.disjoint(b.chunks(), chunks) || (Math.abs((f.x() >> 4) - (x >> 4)) <= r && Math.abs((f.z() >> 4) - (z >> 4)) <= r)) { rec = b; break; }
        }
        if (rec == null) {
            // Known from an earlier session? adopt it quietly.
            for (FindStore.Find f : FindStore.FINDS) {
                if (!f.dimension().equals(dim)) continue;
                if (Math.abs((f.x() >> 4) - (x >> 4)) <= r && Math.abs((f.z() >> 4) - (z >> 4)) <= r) {
                    rec = new BaseRec(dim, new HashSet<>(chunks), new FindStore.Find[]{f}, true);
                    bases.add(rec);
                    break;
                }
            }
        }

        FindStore.Find find = new FindStore.Find(type, dim, x, y, z, score, details, System.currentTimeMillis());
        if (rec == null) {
            bases.add(new BaseRec(dim, new HashSet<>(chunks), new FindStore.Find[]{find}, false));
            FindStore.add(find);
            if (waypoint.get()) Waypoints.add(waypointName(find), dim, x, y, z);
            alert(find, false);
            return;
        }

        rec.chunks().addAll(chunks);
        FindStore.Find old = rec.find()[0];
        if (!updateFinds.get() || score <= old.score()) return;
        boolean grew = score >= old.score() * (1 + growthAlert.get() / 100.0);
        rec.find()[0] = find;
        FindStore.replace(old, find, grew);
        if (waypoint.get()) Waypoints.replace(old.dimension(), old.x(), old.z(), waypointName(find), x, y, z);
        if (grew) alert(find, true);
    }

    private static String waypointName(FindStore.Find f) {
        return cap(f.type()) + " " + f.score() + " (" + f.x() + "," + f.z() + ")";
    }

    private String describe(Acc a) {
        StringBuilder sb = new StringBuilder();
        List<Map.Entry<Block, Integer>> top = new ArrayList<>(a.counts.entrySet());
        top.sort((p, q) -> Double.compare(weights.getOrDefault(q.getKey(), 0) * Math.min(q.getValue(), 12), weights.getOrDefault(p.getKey(), 0) * Math.min(p.getValue(), 12)));
        for (int i = 0; i < Math.min(5, top.size()); i++) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(top.get(i).getValue()).append("x ").append(BuiltInRegistries.BLOCK.getKey(top.get(i).getKey()).getPath());
        }
        if (a.signs > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.signs).append(" written sign").append(a.signs > 1 ? "s" : "");
        if (a.roof > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.roof).append(" blocks on nether roof");
        if (a.rot > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.rot).append(" sideways deepslate/basalt");
        if (a.placedSp + a.activeSp > 0) {
            sb.append(sb.isEmpty() ? "" : ", ").append("spawners:");
            if (a.placedSp > 0) sb.append(" ").append(a.placedSp).append(" placed");
            if (a.activeSp > 0) sb.append(" ").append(a.activeSp).append(" activated");
            if (a.litSp > 0) sb.append(" ").append(a.litSp).append(" lit");
        }
        if (a.sky > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.sky).append(" blocks built in the sky");
        if (a.bedrock > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.bedrock).append(" placed bedrock");
        if (a.portal > 0) sb.append(sb.isEmpty() ? "" : ", ").append("lit portal");
        if (a.bubble > 0) sb.append(sb.isEmpty() ? "" : ", ").append("bubble elevator");
        if (a.frames > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.frames).append(" item frame").append(a.frames > 1 ? "s" : "");
        if (a.boats > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.boats).append(" boat").append(a.boats > 1 ? "s" : "");
        if (a.pens > 0) sb.append(sb.isEmpty() ? "" : ", ").append("animal pen");
        if (a.tunnels > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.tunnels).append(" dug tunnel").append(a.tunnels > 1 ? "s" : "");
        if (!a.removed.isEmpty()) sb.append(sb.isEmpty() ? "" : ", ").append("recently removed ").append(ChunkForensics.names(a.removed, 3));
        if (a.minedOres > 0) sb.append(sb.isEmpty() ? "" : ", ").append("ores mined recently");
        if (a.villagers > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.villagers).append(" traded villager").append(a.villagers > 1 ? "s" : "");
        if (a.pearls > 0) sb.append(sb.isEmpty() ? "" : ", ").append(a.pearls).append(" stasis pearl").append(a.pearls > 1 ? "s" : "");
        if (a.entityPts > 0) sb.append(sb.isEmpty() ? "" : ", ").append("entities +").append((int) a.entityPts);
        if (a.filtered != 0) {
            List<String> names = new ArrayList<>();
            for (Struct s : Struct.values()) if ((a.filtered & (1 << s.ordinal())) != 0) names.add(s.label);
            sb.append(" (ignored ").append(String.join("/", names)).append(" blocks)");
        }
        return sb.toString();
    }

    private void alert(FindStore.Find f, boolean grew) {
        String what = cap(f.type());
        String conf = f.details().contains("%") ? f.details().substring(0, f.details().indexOf('%') + 1) : "";
        if (chat.get()) {
            if (grew) info("(highlight)%s grew(default) at (highlight)%d %d %d(default) [%s] now score (highlight)%d(default) %s", what, f.x(), f.y(), f.z(), f.dimension(), f.score(), conf);
            else info("(highlight)%s found(default) at (highlight)%d %d %d(default) [%s] score (highlight)%d(default), %s sure - %s",
                what, f.x(), f.y(), f.z(), f.dimension(), f.score(), conf, f.details().substring(f.details().indexOf('|') + 1).trim());
        }
        if (toast.get()) ChatUtils.toast("Base Hunter", what + (grew ? " grew: " : ": ") + f.x() + ", " + f.z() + " (" + conf + ")");
        if (sound.get() && mc.player != null) mc.player.playSound(grew ? SoundEvents.NOTE_BLOCK_PLING.value() : SoundEvents.EXPERIENCE_ORB_PICKUP, 1f, grew ? 1.2f : 0.6f);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ---- Block ESP ----

    private boolean inBase(long chunkKey) {
        String dim = infoDim;
        for (BaseRec b : bases) if (b.dim().equals(dim) && b.chunks().contains(chunkKey)) return true;
        return false;
    }

    private void rebuildEsp() {
        espDirty = false;
        espN = 0;
        if (espMode.get() == EspMode.Off || mc.player == null) return;
        ChunkPos pc = mc.player.chunkPosition();
        int rc = (espRange.get() >> 4) + 1;
        int min = minChunkScore.get();
        Long2ByteOpenHashMap map = new Long2ByteOpenHashMap();
        int max = espMax.get();
        outer:
        for (var e : infos.entrySet()) {
            long key = e.getKey();
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            if (Math.abs(cx - pc.x()) > rc || Math.abs(cz - pc.z()) > rc) continue;
            if (espMode.get() == EspMode.BasesOnly ? !inBase(key) : scoreChunk(cx, cz, null) < min) continue;
            ChunkInfo ci = e.getValue();
            int mask = nearStructs(cx, cz);
            if (espTrace.get()) for (int i = 0; i < ci.tn; i++) {
                map.put(ci.trace[i], (byte) CAT_TRACE);
                if (map.size() >= max) break outer;
            }
            for (int i = 0; i < ci.n; i++) {
                if (natural(ci.blocks[i], mask)) continue;
                int cat = cats.getOrDefault(ci.blocks[i], CAT_BUILD);
                if (!catOn(cat)) continue;
                map.put(ci.pos[i], (byte) cat);
                if (map.size() >= max) break outer;
            }
        }
        int n = map.size();
        if (espPos.length < n) { espPos = new long[n]; espCat = new byte[n]; espExcl = new byte[n]; }
        boolean merge = espMerge.get();
        for (var it = map.long2ByteEntrySet().fastIterator(); it.hasNext(); ) {
            var en = it.next();
            long p = en.getLongKey();
            byte c = en.getByteValue();
            byte ex = 0;
            if (merge) {
                if (map.get(BlockPos.offset(p, 0, 1, 0)) == c && map.containsKey(BlockPos.offset(p, 0, 1, 0))) ex |= Dir.UP;
                if (map.containsKey(BlockPos.offset(p, 0, -1, 0)) && map.get(BlockPos.offset(p, 0, -1, 0)) == c) ex |= Dir.DOWN;
                if (map.containsKey(BlockPos.offset(p, 0, 0, -1)) && map.get(BlockPos.offset(p, 0, 0, -1)) == c) ex |= Dir.NORTH;
                if (map.containsKey(BlockPos.offset(p, 0, 0, 1)) && map.get(BlockPos.offset(p, 0, 0, 1)) == c) ex |= Dir.SOUTH;
                if (map.containsKey(BlockPos.offset(p, -1, 0, 0)) && map.get(BlockPos.offset(p, -1, 0, 0)) == c) ex |= Dir.WEST;
                if (map.containsKey(BlockPos.offset(p, 1, 0, 0)) && map.get(BlockPos.offset(p, 1, 0, 0)) == c) ex |= Dir.EAST;
            }
            espPos[espN] = p; espCat[espN] = c; espExcl[espN] = ex; espN++;
        }
    }

    private boolean catOn(int cat) {
        return switch (cat) {
            case CAT_STORAGE -> espStorage.get();
            case CAT_REDSTONE -> espRedstone.get();
            case CAT_VALUABLE -> espValuable.get();
            case CAT_PORTAL -> espPortal.get();
            case CAT_TRACE -> espTrace.get();
            default -> espBuild.get();
        };
    }

    private SettingColor catColor(int cat) {
        return switch (cat) {
            case CAT_STORAGE -> cStorage.get();
            case CAT_REDSTONE -> cRedstone.get();
            case CAT_VALUABLE -> cValuable.get();
            case CAT_PORTAL -> cPortal.get();
            case CAT_TRACE -> cTrace.get();
            default -> cBuild.get();
        };
    }

    private static final Color STASH = new Color(255, 140, 40, 255), FARM = new Color(235, 235, 235, 255), ROOF = new Color(200, 80, 255, 255),
        PORTAL = new Color(170, 90, 255, 255), MEGA = new Color(255, 60, 60, 255), BASE = new Color(255, 200, 60, 255),
        TRACE = new Color(255, 70, 200, 255), ACTIVITY = new Color(200, 60, 255, 255);

    private static Color typeColor(String type) {
        return switch (type) {
            case "stash" -> STASH;
            case "farm" -> FARM;
            case "roof base" -> ROOF;
            case "portal" -> PORTAL;
            case "spawner base", "hidden base", "stasis", "tunnels" -> TRACE;
            case "recent activity" -> ACTIVITY;
            default -> type.startsWith("mega ") ? MEGA : BASE;
        };
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null || mc.level == null) return;

        if (espMode.get() != EspMode.Off && espN > 0) {
            Color[] line = new Color[CATS], side = new Color[CATS];
            for (int c = 0; c < CATS; c++) {
                SettingColor sc = catColor(c);
                line[c] = sc;
                side[c] = new Color(sc.r, sc.g, sc.b, Math.min(sc.a, espFill.get()));
            }
            double range2 = (double) espRange.get() * espRange.get();
            double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
            ShapeMode shape = espShape.get();
            for (int i = 0; i < espN; i++) {
                long p = espPos[i];
                int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
                double dx = x + 0.5 - px, dy = y + 0.5 - py, dz = z + 0.5 - pz;
                if (dx * dx + dy * dy + dz * dz > range2) continue;
                int c = espCat[i];
                event.renderer.box(x, y, z, x + 1, y + 1, z + 1, side[c], line[c], shape, espExcl[i]);
            }
        }

        String dim = Dims.name(mc.level);
        int bottom = mc.level.getMinY(), top = bottom + mc.level.dimensionType().height();
        for (FindStore.Find f : FindStore.FINDS) {
            if (!f.dimension().equals(dim)) continue;
            if (f.distanceTo(mc.player.getX(), mc.player.getZ()) > renderDistance.get()) continue;
            BaseMarks.Status st = BaseMarks.statusOf(f);
            Color col = st == null ? typeColor(f.type()) : new Color(st.argb >> 16 & 255, st.argb >> 8 & 255, st.argb & 255, 255);
            double cx = f.x() + 0.5, cz = f.z() + 0.5;
            if (renderBeam.get()) {
                event.renderer.line(cx, bottom, cz, cx, top, cz, col);
                event.renderer.boxLines(f.x(), f.y(), f.z(), f.x() + 1, f.y() + 1, f.z() + 1, col, 0);
            }
            if (renderTracer.get()) event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, cx, f.y() + 0.5, cz, col);
        }
        if (renderChunks.get()) {
            for (BaseRec b : bases) {
                if (!b.dim().equals(dim)) continue;
                Color col = typeColor(b.find()[0].type());
                for (long k : b.chunks()) {
                    int x1 = ChunkPos.getX(k) << 4, z1 = ChunkPos.getZ(k) << 4;
                    event.renderer.boxLines(x1, bottom, z1, x1 + 16, top, z1 + 16, col, 0);
                }
            }
        }
    }

    /** Stops tracking a find (you marked it "not a base"). */
    public void forget(FindStore.Find f) {
        bases.removeIf(b -> b.find()[0].equals(f));
        espDirty = true;
    }

    @Override
    public String getInfoString() {
        return FindStore.FINDS.size() + (queue.isEmpty() ? "" : " §8(" + queue.size() + ")");
    }

    /** "Stash 94%" style label for the HUD and commands. */
    public static String label(FindStore.Find f) {
        String conf = f.details().contains("%") && f.details().indexOf('%') < 4 ? " " + f.details().substring(0, f.details().indexOf('%') + 1) : "";
        return cap(f.type()) + conf;
    }

    // ---- Default block lists ----

    private static List<Block> bySuffix(String... suffixes) {
        List<Block> list = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            String path = BuiltInRegistries.BLOCK.getKey(b).getPath();
            for (String s : suffixes) if (path.endsWith(s)) { list.add(b); break; }
        }
        return list;
    }

    private static List<Block> defaultHigh() {
        List<Block> l = new ArrayList<>(bySuffix("shulker_box", "_concrete", "_concrete_powder", "_stained_glass", "_stained_glass_pane"));
        l.addAll(List.of(Blocks.ENDER_CHEST, Blocks.BEACON, Blocks.ENCHANTING_TABLE, Blocks.ANVIL, Blocks.CHIPPED_ANVIL,
            Blocks.DAMAGED_ANVIL, Blocks.NETHERITE_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK, Blocks.CONDUIT,
            Blocks.RESPAWN_ANCHOR, Blocks.LODESTONE, Blocks.CRAFTER, Blocks.WITHER_SKELETON_SKULL,
            Blocks.WITHER_SKELETON_WALL_SKULL, Blocks.DRAGON_HEAD, Blocks.DRAGON_WALL_HEAD, Blocks.END_ROD));
        return l;
    }

    /** Blocks no world generator places (cross-checked against Trouser-Streak's never-natural list). */
    private static List<Block> defaultCertain() {
        List<Block> l = new ArrayList<>(bySuffix("shulker_box", "_concrete", "_concrete_powder"));
        l.addAll(List.of(Blocks.ENDER_CHEST, Blocks.BEACON, Blocks.NETHERITE_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK,
            Blocks.CONDUIT, Blocks.RESPAWN_ANCHOR, Blocks.LODESTONE, Blocks.ENCHANTING_TABLE, Blocks.JUKEBOX, Blocks.OBSERVER,
            Blocks.DAYLIGHT_DETECTOR, Blocks.BEEHIVE, Blocks.HONEY_BLOCK, Blocks.SLIME_BLOCK));
        return l;
    }

    private static List<Block> defaultMedium() {
        List<Block> l = new ArrayList<>(bySuffix("_bed", "_banner", "_wall_banner", "_carpet"));
        l.addAll(List.of(Blocks.HOPPER, Blocks.OBSERVER, Blocks.COMPARATOR, Blocks.REPEATER, Blocks.PISTON, Blocks.STICKY_PISTON,
            Blocks.BREWING_STAND, Blocks.NOTE_BLOCK, Blocks.JUKEBOX, Blocks.DROPPER, Blocks.DAYLIGHT_DETECTOR,
            Blocks.SLIME_BLOCK, Blocks.HONEY_BLOCK, Blocks.TARGET, Blocks.REDSTONE_LAMP, Blocks.SEA_LANTERN,
            Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.QUARTZ_BLOCK, Blocks.QUARTZ_PILLAR, Blocks.SMOOTH_QUARTZ,
            Blocks.FLOWER_POT, Blocks.CAKE, Blocks.CARTOGRAPHY_TABLE, Blocks.GRINDSTONE, Blocks.LOOM, Blocks.LECTERN));
        return l;
    }

    private static List<Block> defaultLow() {
        List<Block> l = new ArrayList<>(bySuffix("_sign", "_hanging_sign"));
        l.addAll(List.of(Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER,
            Blocks.CRAFTING_TABLE, Blocks.OBSIDIAN, Blocks.DISPENSER, Blocks.GLASS, Blocks.GLASS_PANE, Blocks.TORCH,
            Blocks.WALL_TORCH, Blocks.LANTERN, Blocks.BOOKSHELF, Blocks.SMITHING_TABLE, Blocks.STONECUTTER, Blocks.COMPOSTER));
        return l;
    }
}
