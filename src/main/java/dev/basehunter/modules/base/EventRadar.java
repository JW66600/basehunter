package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.util.Dims;
import dev.basehunter.util.FindStore;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.settings.*;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.SettingColor;
import dev.basehunter.event.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.LevelEvent;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Listens for packets that give away positions far outside render distance:
 * <ul>
 *   <li>Global level events (wither spawn, ender dragon death, end portal activation) which vanilla broadcasts to
 *   the whole dimension with the real coordinates. Wither spawns far from spawn = someone's base/farm.</li>
 *   <li>Lightning thunder, which is sent with its strike position from very far away.</li>
 *   <li>Any other sound coming from further than you can see (doors, chests, pistons... = live activity).</li>
 * </ul>
 * Many anarchy servers patch these, so if every event comes from exactly the same distance, the coords are faked
 * and only the direction is useful.
 */
public class EventRadar extends Module {
    private record Event(String what, double x, double y, double z, long time) {}

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> globalEvents = sgGeneral.add(new BoolSetting.Builder()
        .name("global-events").description("Wither spawns, dragon deaths, end portal activations.").defaultValue(true).build());

    private final Setting<Boolean> thunder = sgGeneral.add(new BoolSetting.Builder()
        .name("lightning").description("Log lightning strike positions.").defaultValue(false).build());

    private final Setting<Boolean> farSounds = sgGeneral.add(new BoolSetting.Builder()
        .name("far-sounds").description("Log any sound coming from further than far-sound-distance.").defaultValue(true).build());

    private final Setting<Integer> farDistance = sgGeneral.add(new IntSetting.Builder()
        .name("far-sound-distance").defaultValue(160).min(16).sliderMax(1000).visible(farSounds::get).build());

    private final Setting<Boolean> chat = sgGeneral.add(new BoolSetting.Builder().name("chat").defaultValue(true).build());

    private final Setting<Integer> renderSeconds = sgRender.add(new IntSetting.Builder()
        .name("tracer-seconds").description("How long to show a tracer to each event.").defaultValue(60).min(0).sliderMax(600).build());

    private final Setting<SettingColor> color = sgRender.add(new ColorSetting.Builder()
        .name("color").defaultValue(new SettingColor(255, 0, 200, 255)).build());

    private final List<Event> events = new CopyOnWriteArrayList<>();

    public EventRadar() {
        super(Category.BaseHunting, "event-radar", "Logs far-away positions leaked by global events, thunder and distant sounds.");
    }

    @Override
    public void onDeactivate() {
        events.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        events.clear();
    }

    // Network thread: only record here, print on the main thread.
    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (mc.player == null) return;

        if (event.packet instanceof ClientboundLevelEventPacket p && globalEvents.get() && p.isGlobalEvent()) {
            String what = switch (p.getType()) {
                case LevelEvent.SOUND_WITHER_BOSS_SPAWN -> "Wither spawned";
                case LevelEvent.SOUND_DRAGON_DEATH -> "Ender dragon died";
                case LevelEvent.SOUND_END_PORTAL_SPAWN -> "End portal activated";
                default -> "Global event " + p.getType();
            };
            BlockPos pos = p.getPos();
            record(what, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        } else if (event.packet instanceof ClientboundSoundPacket p) {
            SoundEvent sound = p.getSound().value();
            double dist = Math.hypot(p.getX() - mc.player.getX(), p.getZ() - mc.player.getZ());
            boolean isThunder = sound == SoundEvents.LIGHTNING_BOLT_THUNDER;
            if (isThunder) {
                if (thunder.get()) record("Lightning", p.getX(), p.getY(), p.getZ());
            } else if (farSounds.get() && dist >= farDistance.get()) {
                record("Sound " + id(sound), p.getX(), p.getY(), p.getZ());
            }
        }
    }

    private void record(String what, double x, double y, double z) {
        Event e = new Event(what, x, y, z, System.currentTimeMillis());
        events.add(e);
        mc.execute(() -> {
            if (mc.player == null || mc.level == null) return;
            double dx = x - mc.player.getX(), dz = z - mc.player.getZ();
            int dist = (int) Math.hypot(dx, dz);
            String dir = direction(dx, dz);
            FindStore.appendLine("events.csv", "time,dimension,event,x,y,z,distance", String.join(",",
                FindStore.now(), Dims.name(mc.level), FindStore.csv(what), String.valueOf((int) x), String.valueOf((int) y), String.valueOf((int) z), String.valueOf(dist)));
            if (chat.get()) infoThrottled("(highlight)%s(default) at (highlight)%d, %d, %d(default) - %dm %s", what, (int) x, (int) y, (int) z, dist, dir);
        });
    }

    private static String direction(double dx, double dz) {
        String[] names = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        int i = (int) Math.round(((yaw % 360) + 360) % 360 / 45.0) % 8;
        return names[i];
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null) return;
        long cutoff = System.currentTimeMillis() - renderSeconds.get() * 1000L;
        events.removeIf(e -> e.time() < cutoff);
        for (Event e : events) {
            event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, e.x(), e.y(), e.z(), color.get());
        }
    }

    @Override
    public String getInfoString() {
        return String.valueOf(events.size());
    }

    private static String id(SoundEvent s) {
        var key = BuiltInRegistries.SOUND_EVENT.getKey(s);
        return key == null ? "?" : key.getPath();
    }
}
