package dev.basehunter.modules.base;

import dev.basehunter.event.ChunkDataEvent;
import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.settings.*;
import dev.basehunter.util.ChunkHistory;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;

/**
 * Records your search history (every chunk you load, Chunk Tracker's new/old verdicts, activity and your path)
 * and opens the Base Map: a zoomable map of everywhere you've searched, with finds, waypoints and players.
 */
public class BaseMap extends Module {
    public static BaseMap INSTANCE;
    private final SettingGroup sg = settings.getDefaultGroup();
    public final Setting<Integer> openKey = sg.add(new KeybindSetting.Builder().name("open-map-key").description("Opens the Base Map.").defaultValue(org.lwjgl.glfw.GLFW.GLFW_KEY_M).build());
    private final Setting<Boolean> recordPath = sg.add(new BoolSetting.Builder().name("record-path").description("Remember the route you travelled.").defaultValue(true).build());
    public final Setting<Boolean> showPlayers = sg.add(new BoolSetting.Builder().name("show-players").description("Players currently in render distance on the map.").defaultValue(true).build());

    private int timer, saveTimer;

    public BaseMap() {
        super(Category.BaseHunting, "base-map", "Records every chunk you search and shows it on a map with new/old chunks, finds and your route. Default key: M.");
        INSTANCE = this;
        showInArrayList = false;
        enabledByDefault = true;
    }

    public static void ensureWorld() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null) ChunkHistory.use(FindStore.worldName(), Dims.name(mc.level));
    }

    @Override
    public void onDeactivate() { ChunkHistory.save(); }

    @EventHandler
    private void onChunk(ChunkDataEvent e) {
        if (e.chunk() != null) ChunkHistory.mark(e.chunk().getPos().pack(), ChunkHistory.SEEN);
    }

    @EventHandler
    private void onLeave(GameLeftEvent e) { ChunkHistory.save(); }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        ensureWorld();
        if (((KeybindSetting) (Setting<?>) openKey).pressed() && mc.gui.screen() == null) mc.gui.setScreen(new dev.basehunter.gui.BaseMapScreen());
        if (++timer >= 20) {
            timer = 0;
            if (recordPath.get()) ChunkHistory.addPathPoint(mc.player.getBlockX(), mc.player.getBlockZ());
            ChunkTracker ct = Modules.get().get(ChunkTracker.class);
            if (ct != null && ct.isActive()) {
                for (var en : ct.states().entrySet()) ChunkHistory.mark(en.getKey(), en.getValue() == ChunkTracker.State.NEW ? ChunkHistory.NEW : ChunkHistory.OLD);
                for (long k : ct.oldGenChunks()) ChunkHistory.mark(k, ChunkHistory.OLD_GEN);
                for (long k : ct.activityChunks()) ChunkHistory.mark(k, ChunkHistory.ACTIVITY);
            }
        }
        if (++saveTimer >= 1200) { saveTimer = 0; ChunkHistory.save(); }
    }
}
