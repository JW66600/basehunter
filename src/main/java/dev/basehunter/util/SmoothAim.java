package dev.basehunter.util;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Per-frame, framerate-independent aim smoothing. Turns go through Entity.turn so the previous-rotation
 * values move too (no render stutter), and every step is snapped to the mouse sensitivity grid so it
 * looks like real mouse input.
 */
public final class SmoothAim {
    private static final Minecraft mc = Minecraft.getInstance();
    private static double carryYaw, carryPitch;

    private SmoothAim() {}

    public static float[] anglesTo(Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return new float[]{yaw, pitch};
    }

    /** Degrees between where you look and the given angles. */
    public static float diff(float[] a) {
        float dy = Mth.wrapDegrees(a[0] - mc.player.getYRot());
        float dp = a[1] - mc.player.getXRot();
        return (float) Math.sqrt(dy * dy + dp * dp);
    }

    /** Mouse-step size for the current sensitivity, in degrees. */
    public static double gcd() {
        double f = mc.options.sensitivity().get() * 0.6 + 0.2;
        return f * f * f * 8.0 * 0.15;
    }

    /**
     * @param speed    smoothing strength (higher = snappier)
     * @param maxDeg   max degrees per second
     * @param vertical multiplier for pitch speed (0 = horizontal only)
     * @param dt       seconds since last frame
     */
    public static void step(float[] target, double speed, double maxDeg, double vertical, double dt, boolean snap) {
        double k = 1 - Math.exp(-speed * dt);
        double dy = Mth.wrapDegrees(target[0] - mc.player.getYRot()) * k;
        double dp = (target[1] - mc.player.getXRot()) * k * vertical;
        double cap = maxDeg * dt;
        double len = Math.sqrt(dy * dy + dp * dp);
        if (len > cap && len > 0) { dy *= cap / len; dp *= cap / len; }
        if (snap) {
            double g = gcd();
            dy += carryYaw; dp += carryPitch;
            double sy = Math.round(dy / g) * g, sp = Math.round(dp / g) * g;
            carryYaw = dy - sy; carryPitch = dp - sp;
            dy = sy; dp = sp;
        }
        if (dy == 0 && dp == 0) return;
        // Entity.turn multiplies by 0.15 and moves yRotO/xRotO with the rotation.
        mc.player.turn(dy / 0.15, dp / 0.15);
    }
}
