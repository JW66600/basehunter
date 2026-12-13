package dev.basehunter.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public final class MoveUtils {
    private MoveUtils() {}

    public static boolean moving() {
        var o = Minecraft.getInstance().options;
        return o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown();
    }

    /** Horizontal direction from WASD + yaw, length 1 (or zero when not moving). */
    public static Vec3 inputDir() {
        Minecraft mc = Minecraft.getInstance();
        var o = mc.options;
        double fwd = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
        double strafe = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
        if (fwd == 0 && strafe == 0) return Vec3.ZERO;
        double r = Math.toRadians(mc.player.getYRot());
        double x = -Math.sin(r) * fwd + Math.cos(r) * strafe;
        double z = Math.cos(r) * fwd + Math.sin(r) * strafe;
        double len = Math.sqrt(x * x + z * z);
        return new Vec3(x / len, 0, z / len);
    }

    /** True when walking a little further would leave the block you're standing on. */
    public static boolean nearEdge(double lookAhead) {
        Minecraft mc = Minecraft.getInstance();
        var p = mc.player;
        if (!p.onGround()) return false;
        Vec3 v = p.getDeltaMovement();
        double dx = v.x, dz = v.z;
        if (Math.abs(dx) < 1e-4 && Math.abs(dz) < 1e-4) { Vec3 d = inputDir(); dx = d.x * 0.1; dz = d.z * 0.1; }
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-4) return false;
        var box = p.getBoundingBox().move(dx / len * lookAhead, -0.6, dz / len * lookAhead).deflate(0.05, 0, 0.05);
        return mc.level.noCollision(p, box);
    }
}
