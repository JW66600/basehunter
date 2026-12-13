package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.settings.*;
import dev.basehunter.module.Module;
import dev.basehunter.module.Modules;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.SettingColor;
import dev.basehunter.event.EventHandler;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

import java.util.Map;

/**
 * Automatically follows a trail of old chunks through new terrain, using Chunk Tracker's data.
 * Every few ticks it looks for old (or old-gen) chunks in a cone in front of you and steers toward the one that
 * continues the trail best. Pair it with ElytraFly. Turns itself off (and optionally disconnects) when the trail ends.
 */
public class TrailFollower extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgControl = settings.createGroup("Control");

    private final Setting<Integer> lookAhead = sgGeneral.add(new IntSetting.Builder()
        .name("look-ahead").description("How many chunks ahead to search for trail.").defaultValue(10).min(2).sliderMax(32).build());

    private final Setting<Double> cone = sgGeneral.add(new DoubleSetting.Builder()
        .name("cone-angle").description("Only consider chunks within this many degrees of your current heading.").defaultValue(50).range(10, 90).sliderRange(10, 90).build());

    private final Setting<Boolean> followOldGen = sgGeneral.add(new BoolSetting.Builder()
        .name("follow-old-gen").description("Also count old-generation chunks as trail.").defaultValue(false).build());

    private final Setting<Integer> lostSeconds = sgGeneral.add(new IntSetting.Builder()
        .name("lost-timeout").description("Seconds with no trail ahead before giving up.").defaultValue(8).min(1).sliderMax(60).build());

    private final Setting<Boolean> disconnectOnLost = sgGeneral.add(new BoolSetting.Builder()
        .name("disconnect-when-lost").description("Disconnect when the trail ends (for AFK following).").defaultValue(false).build());

    private final Setting<Double> turnSpeed = sgControl.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Max degrees per tick.").defaultValue(3).min(0.5).sliderMax(20).build());

    private final Setting<Boolean> holdForward = sgControl.add(new BoolSetting.Builder()
        .name("hold-forward").defaultValue(true).build());

    private final Setting<SettingColor> color = sgControl.add(new ColorSetting.Builder()
        .name("target-color").defaultValue(new SettingColor(0, 200, 255, 255)).build());

    private float targetYaw;
    private double tx, tz;
    private boolean hasTarget;
    private int ticksLost, scanTimer;

    public TrailFollower() {
        super(Category.BaseHunting, "trail-follower", "Auto-steers along trails of old chunks found by Chunk Tracker.");
    }

    @Override
    public void onActivate() {
        ChunkTracker tracker = Modules.get().get(ChunkTracker.class);
        if (!tracker.isActive()) {
            tracker.toggle();
            info("Turned on Chunk Tracker (needed for trail data).");
        }
        if (mc.player != null) targetYaw = mc.player.getYRot();
        ticksLost = 0;
        hasTarget = false;
    }

    @Override
    public void onDeactivate() {
        if (mc.options != null) mc.options.keyUp.setDown(false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;
        ChunkTracker tracker = Modules.get().get(ChunkTracker.class);

        if (++scanTimer >= 5) {
            scanTimer = 0;
            if (scan(tracker)) ticksLost = 0;
            else ticksLost += 5;

            if (ticksLost >= lostSeconds.get() * 20) {
                warning("Trail lost at %d, %d.", (int) mc.player.getX(), (int) mc.player.getZ());
                toggle();
                if (disconnectOnLost.get()) {
                    mc.player.connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("[Base Hunter] Trail ended"));
                }
                return;
            }
        }

        float current = mc.player.getYRot();
        float diff = (float) Mth.clamp(Mth.wrapDegrees(targetYaw - current), -turnSpeed.get(), turnSpeed.get());
        mc.player.setYRot(current + diff);
        if (holdForward.get()) mc.options.keyUp.setDown(true);
    }

    /** Picks the best trail chunk ahead. Returns false if there isn't one. */
    private boolean scan(ChunkTracker tracker) {
        Map<Long, ChunkTracker.State> states = tracker.states();
        ChunkPos me = mc.player.chunkPosition();
        double px = mc.player.getX(), pz = mc.player.getZ();
        float heading = mc.player.getYRot();
        int r = lookAhead.get();

        double bestScore = Double.NEGATIVE_INFINITY;
        double bx = 0, bz = 0;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int cx = me.x() + dx, cz = me.z() + dz;
            boolean trail = states.get(ChunkPos.pack(cx, cz)) == ChunkTracker.State.OLD
                || (followOldGen.get() && tracker.isOldGen(cx, cz));
            if (!trail) continue;

            double x = (cx << 4) + 8, z = (cz << 4) + 8;
            double ox = x - px, oz = z - pz;
            double dist = Math.hypot(ox, oz);
            if (dist < 24) continue; // the chunk we're in / just passed
            float yaw = (float) (Math.toDegrees(Math.atan2(oz, ox)) - 90.0);
            double off = Math.abs(Mth.wrapDegrees(yaw - heading));
            if (off > cone.get()) continue;

            // Prefer chunks that are far ahead and close to our heading.
            double score = dist * Math.cos(Math.toRadians(off)) - off * 4;
            if (score > bestScore) {
                bestScore = score;
                bx = x;
                bz = z;
            }
        }

        if (bestScore == Double.NEGATIVE_INFINITY) {
            hasTarget = false;
            return false;
        }
        tx = bx;
        tz = bz;
        hasTarget = true;
        targetYaw = (float) (Math.toDegrees(Math.atan2(bz - pz, bx - px)) - 90.0);
        return true;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!hasTarget || mc.player == null) return;
        event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, tx, mc.player.getEyeY(), tz, color.get());
    }

    @Override
    public String getInfoString() {
        return hasTarget ? "following" : "searching";
    }
}
