package dev.basehunter.modules.base;

import dev.basehunter.module.Category;
import dev.basehunter.util.FindStore;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.settings.*;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.settings.SettingColor;
import dev.basehunter.event.EventHandler;
import net.minecraft.util.Mth;

/**
 * Autopilot that steers you through a search pattern so you cover ground systematically.
 * Pair it with Meteor's ElytraFly / AutoWalk / boat fly. It only controls your heading (and optionally
 * holds W + sprint), so any movement hack works with it.
 */
public class SearchPilot extends Module {
    public enum Pattern { Spiral, Grid, Circle, Straight, Target }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgControl = settings.createGroup("Control");
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Pattern> pattern = sgGeneral.add(new EnumSetting.Builder<Pattern>()
        .name("pattern")
        .description("Spiral: square spiral outward. Grid: lawnmower lanes. Circle: expanding circle. Straight: hold a heading forever. Target: fly to origin-x/z then stop (.bh goto x z).")
        .defaultValue(Pattern.Spiral).build());

    private final Setting<Boolean> useCurrentPos = sgGeneral.add(new BoolSetting.Builder()
        .name("start-here").description("Use your position as the pattern origin when the progress is 0.").defaultValue(true).build());

    public final Setting<Integer> originX = sgGeneral.add(new IntSetting.Builder()
        .name("origin-x").defaultValue(0).range(-30_000_000, 30_000_000).sliderRange(-100000, 100000)
        .visible(() -> pattern.get() != Pattern.Straight).build());

    public final Setting<Integer> originZ = sgGeneral.add(new IntSetting.Builder()
        .name("origin-z").defaultValue(0).range(-30_000_000, 30_000_000).sliderRange(-100000, 100000)
        .visible(() -> pattern.get() != Pattern.Straight).build());

    private final Setting<Integer> spacing = sgGeneral.add(new IntSetting.Builder()
        .name("spacing")
        .description("Blocks between passes. ~2x (server render distance x 16) gives full coverage with no overlap.")
        .defaultValue(192).min(16).sliderRange(32, 2048).build());

    private final Setting<Integer> laneLength = sgGeneral.add(new IntSetting.Builder()
        .name("lane-length").description("Grid lane length in blocks.").defaultValue(10000).min(64).sliderRange(500, 100000)
        .visible(() -> pattern.get() == Pattern.Grid).build());

    private final Setting<Double> heading = sgGeneral.add(new DoubleSetting.Builder()
        .name("heading").description("Yaw for Straight mode (0 = +Z/south, 90 = -X/west, 180 = -Z/north, -90 = +X/east).")
        .defaultValue(0).range(-180, 180).sliderRange(-180, 180)
        .visible(() -> pattern.get() == Pattern.Straight).build());

    public final Setting<Integer> progress = sgGeneral.add(new IntSetting.Builder()
        .name("progress").description("Current waypoint index. Saved, so you can resume later. Set to 0 to restart.")
        .defaultValue(0).min(0).sliderRange(0, 500).build());

    private final Setting<Integer> reach = sgGeneral.add(new IntSetting.Builder()
        .name("reach-distance").description("How close to a waypoint before moving to the next one.").defaultValue(24).min(2).sliderMax(128).build());

    private final Setting<Double> turnSpeed = sgControl.add(new DoubleSetting.Builder()
        .name("turn-speed").description("Max degrees per tick. 0 = snap instantly.").defaultValue(8).min(0).sliderMax(45).build());

    private final Setting<Boolean> lockPitch = sgControl.add(new BoolSetting.Builder()
        .name("lock-pitch").defaultValue(false).build());

    private final Setting<Double> pitch = sgControl.add(new DoubleSetting.Builder()
        .name("pitch").defaultValue(0).range(-90, 90).sliderRange(-90, 90).visible(lockPitch::get).build());

    private final Setting<Boolean> holdForward = sgControl.add(new BoolSetting.Builder()
        .name("hold-forward").description("Holds W for you (walking, boats, ElytraFly control modes).").defaultValue(true).build());

    private final Setting<Boolean> sprint = sgControl.add(new BoolSetting.Builder()
        .name("sprint").defaultValue(true).visible(holdForward::get).build());

    private final Setting<Boolean> pauseOnFind = sgControl.add(new BoolSetting.Builder()
        .name("pause-on-base").description("Stops when Base Finder reports something. Run '.bh resume' to continue.").defaultValue(true).build());

    private final Setting<Boolean> renderPath = sgRender.add(new BoolSetting.Builder()
        .name("render-target").defaultValue(true).build());

    private final Setting<SettingColor> color = sgRender.add(new ColorSetting.Builder()
        .name("color").defaultValue(new SettingColor(120, 80, 255, 255)).visible(renderPath::get).build());

    public boolean paused;
    private double targetX, targetZ;

    public SearchPilot() {
        super(Category.BaseHunting, "search-pilot", "Steers you through a spiral/grid/circle search pattern. Pair with ElytraFly.");
        FindStore.onFind(find -> {
            if (isActive() && pauseOnFind.get() && !paused) {
                paused = true;
                releaseKeys();
                info("Paused - base found at (highlight)%d, %d(default). Type (highlight).bh resume(default) to keep going.", find.x(), find.z());
            }
        });
    }

    @Override
    public void onActivate() {
        paused = false;
        if (mc.player != null && useCurrentPos.get() && progress.get() == 0 && pattern.get() != Pattern.Target) {
            originX.set((int) mc.player.getX());
            originZ.set((int) mc.player.getZ());
        }
        info("Pattern %s from %d, %d at waypoint %d.", pattern.get(), originX.get(), originZ.get(), progress.get());
    }

    @Override
    public void onDeactivate() {
        releaseKeys();
    }

    /** Fly straight to x, z and stop there. */
    public void goTo(int x, int z) {
        pattern.set(Pattern.Target);
        originX.set(x);
        originZ.set(z);
        if (!isActive()) toggle();
        paused = false;
    }

    public void resume() {
        paused = false;
    }

    private void releaseKeys() {
        if (mc.options == null) return;
        mc.options.keyUp.setDown(false);
        mc.options.keySprint.setDown(false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || paused) return;

        float targetYaw;
        if (pattern.get() == Pattern.Straight) {
            targetYaw = heading.get().floatValue();
            double rad = Math.toRadians(targetYaw);
            targetX = mc.player.getX() - Math.sin(rad) * 1000;
            targetZ = mc.player.getZ() + Math.cos(rad) * 1000;
        } else {
            double[] t = waypoint(progress.get());
            targetX = t[0];
            targetZ = t[1];
            double dx = targetX - mc.player.getX(), dz = targetZ - mc.player.getZ();
            if (Math.hypot(dx, dz) < reach.get()) {
                if (pattern.get() == Pattern.Target) {
                    info("Arrived at %d, %d.", originX.get(), originZ.get());
                    paused = true;
                    releaseKeys();
                    return;
                }
                progress.set(progress.get() + 1);
                double[] n = waypoint(progress.get());
                info("Waypoint %d reached, heading to %d, %d.", progress.get(), (int) n[0], (int) n[1]);
                return;
            }
            targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        }

        float current = mc.player.getYRot();
        float diff = Mth.wrapDegrees(targetYaw - current);
        double max = turnSpeed.get();
        if (max > 0) diff = (float) Mth.clamp(diff, -max, max);
        mc.player.setYRot(current + diff);
        if (lockPitch.get()) mc.player.setXRot(pitch.get().floatValue());

        if (holdForward.get()) {
            mc.options.keyUp.setDown(true);
            if (sprint.get()) mc.options.keySprint.setDown(true);
        }
    }

    /** Returns the [x, z] of waypoint i for the current pattern. */
    public double[] waypoint(int i) {
        int s = spacing.get();
        int ox = originX.get(), oz = originZ.get();
        switch (pattern.get()) {
            case Spiral -> {
                // Square spiral: legs of length 1,1,2,2,3,3... (in units of spacing), turning right each time.
                long x = 0, z = 0;
                int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
                int leg = 0;
                for (int n = 0; n < i; n++) {
                    int len = n / 2 + 1;
                    int[] d = dirs[leg % 4];
                    x += (long) d[0] * len;
                    z += (long) d[1] * len;
                    leg++;
                }
                return new double[]{ox + x * s, oz + z * s};
            }
            case Grid -> {
                int lane = i / 2;
                boolean atEnd = (i % 2 == 1) ^ (lane % 2 == 1);
                return new double[]{ox + (atEnd ? laneLength.get() : 0), oz + (long) lane * s};
            }
            case Circle -> {
                // Archimedean spiral: radius grows by `spacing` per revolution, waypoints every `spacing` blocks of arc.
                double theta = 0;
                for (int n = 0; n < i; n++) {
                    double r = Math.max(s, s * theta / (2 * Math.PI));
                    theta += s / r;
                }
                double r = s * theta / (2 * Math.PI);
                return new double[]{ox + Math.cos(theta) * r, oz + Math.sin(theta) * r};
            }
            case Target -> {
                return new double[]{ox, oz};
            }
            default -> {
                return new double[]{targetX, targetZ};
            }
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!renderPath.get() || mc.player == null) return;
        event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, targetX, mc.player.getEyeY(), targetZ, color.get());
    }

    @Override
    public String getInfoString() {
        if (paused) return "paused";
        if (mc.player == null || pattern.get() == Pattern.Straight) return pattern.get().name();
        return "#" + progress.get() + " " + (int) Math.hypot(targetX - mc.player.getX(), targetZ - mc.player.getZ()) + "m";
    }
}
