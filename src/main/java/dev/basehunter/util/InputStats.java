package dev.basehunter.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.ArrayDeque;
import java.util.Deque;

/** Click counters (CPS) and the distance of your last hit, fed by the mouse and attack mixins. */
public final class InputStats {
    private static final Deque<Long> left = new ArrayDeque<>(), right = new ArrayDeque<>();
    public static double lastHitDistance = -1;
    public static long lastHitTime;
    public static Entity lastAttacked;
    public static long lastAttackedTime;

    private InputStats() {}

    public static void click(int button) {
        long now = System.currentTimeMillis();
        if (button == 0) left.addLast(now);
        else if (button == 1) right.addLast(now);
    }

    public static synchronized int cps(int button) {
        Deque<Long> d = button == 0 ? left : right;
        long cutoff = System.currentTimeMillis() - 1000;
        while (!d.isEmpty() && d.peekFirst() < cutoff) d.pollFirst();
        return d.size();
    }

    public static void attacked(Entity target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || target == null) return;
        lastHitDistance = mc.player.getEyePosition().distanceTo(closest(target, mc));
        lastHitTime = System.currentTimeMillis();
        lastAttacked = target;
        lastAttackedTime = lastHitTime;
    }

    private static net.minecraft.world.phys.Vec3 closest(Entity t, Minecraft mc) {
        var eye = mc.player.getEyePosition();
        var b = t.getBoundingBox();
        return new net.minecraft.world.phys.Vec3(Math.max(b.minX, Math.min(eye.x, b.maxX)), Math.max(b.minY, Math.min(eye.y, b.maxY)), Math.max(b.minZ, Math.min(eye.z, b.maxZ)));
    }
}
