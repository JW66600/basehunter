package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import dev.basehunter.module.Module;
import dev.basehunter.util.ChatUtils;
import dev.basehunter.event.EventHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Logs every player that enters your render distance with their coordinates. Someone hanging around the
 * middle of nowhere usually means a base nearby. Can also bail out if someone gets too close.
 */
public class PlayerRadar extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgSafety = settings.createGroup("Safety");

    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder().name("ignore-friends").defaultValue(true).build());
    private final Setting<Boolean> chat = sgGeneral.add(new BoolSetting.Builder().name("chat").defaultValue(true).build());
    private final Setting<Boolean> toast = sgGeneral.add(new BoolSetting.Builder().name("toast").defaultValue(false).build());
    private final Setting<Boolean> sound = sgGeneral.add(new BoolSetting.Builder().name("sound").defaultValue(true).build());
    private final Setting<Boolean> logLeave = sgGeneral.add(new BoolSetting.Builder()
        .name("log-leave").description("Also log where players leave your render distance.").defaultValue(true).build());
    private final Setting<Integer> realertMinutes = sgGeneral.add(new IntSetting.Builder()
        .name("re-alert-minutes").description("Don't alert for the same player again within this many minutes.").defaultValue(5).min(0).sliderMax(60).build());
    private final Setting<Integer> minSpawnDistance = sgGeneral.add(new IntSetting.Builder()
        .name("min-distance-from-spawn").description("Ignore players near 0,0.").defaultValue(1000).min(0).sliderMax(50000).build());

    private final Setting<Boolean> panic = sgSafety.add(new BoolSetting.Builder()
        .name("panic-disconnect").description("Disconnects if a non-friend gets within panic-range.").defaultValue(false).build());
    private final Setting<Integer> panicRange = sgSafety.add(new IntSetting.Builder()
        .name("panic-range").defaultValue(32).min(1).sliderMax(256).visible(panic::get).build());
    private final Setting<Boolean> panicToggleOff = sgSafety.add(new BoolSetting.Builder()
        .name("disable-after-panic").description("Turns radar off after a panic disconnect so you don't instantly leave again on rejoin.")
        .defaultValue(true).visible(panic::get).build());

    private final Set<UUID> inRange = new HashSet<>();
    private final Map<UUID, Long> lastAlert = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    public PlayerRadar() {
        super(Category.BaseHunting, "player-radar", "Logs players that enter render distance with coords, optional panic disconnect.");
    }

    @Override
    public void onDeactivate() {
        inRange.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        inRange.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.level == null || mc.player == null) return;
        Set<UUID> now = new HashSet<>();

        for (Player p : mc.level.players()) {
            if (dev.basehunter.util.FakeEntities.is(p)) continue;
            if (p == mc.player) continue;
            if (ignoreFriends.get() && Friends.isFriend(p)) continue;
            if (Math.hypot(p.getX(), p.getZ()) < minSpawnDistance.get()) continue;
            UUID id = p.getUUID();
            now.add(id);
            String name = p.getName().getString();
            names.put(id, name);

            double dist = mc.player.distanceTo(p);
            if (panic.get() && dist <= panicRange.get()) {
                FindStore.appendLine("players.csv", "time,event,name,dimension,x,y,z", String.join(",",
                    FindStore.now(), "panic", name, Dims.name(mc.level), str(p.getX()), str(p.getY()), str(p.getZ())));
                if (panicToggleOff.get()) toggle();
                mc.player.connection.getConnection().disconnect(Component.literal("[Base Hunter] Panic: " + name + " was " + (int) dist + " blocks away"));
                return;
            }

            if (inRange.contains(id)) continue;
            FindStore.playersSeen++;
            FindStore.appendLine("players.csv", "time,event,name,dimension,x,y,z", String.join(",",
                FindStore.now(), "enter", name, Dims.name(mc.level), str(p.getX()), str(p.getY()), str(p.getZ())));

            long t = System.currentTimeMillis();
            Long last = lastAlert.get(id);
            if (last != null && t - last < realertMinutes.get() * 60_000L) continue;
            lastAlert.put(id, t);

            if (chat.get()) info("(highlight)%s(default) at (highlight)%d, %d, %d(default) (%dm away)", name, (int) p.getX(), (int) p.getY(), (int) p.getZ(), (int) dist);
            if (toast.get()) ChatUtils.toast("Player Radar", name + " at " + (int) p.getX() + ", " + (int) p.getZ());
            if (sound.get()) mc.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 1f, 1.5f);
        }

        if (logLeave.get()) {
            for (UUID id : inRange) {
                if (now.contains(id)) continue;
                FindStore.appendLine("players.csv", "time,event,name,dimension,x,y,z", String.join(",",
                    FindStore.now(), "leave", names.getOrDefault(id, id.toString()), Dims.name(mc.level), "", "", ""));
            }
        }
        inRange.clear();
        inRange.addAll(now);
    }

    private static String str(double d) {
        return String.valueOf((int) Math.floor(d));
    }

    @Override
    public String getInfoString() {
        return String.valueOf(inRange.size());
    }
}
