package dev.basehunter.renderer;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

import static dev.basehunter.BaseHunter.mc;

/** Adapted from Meteor Client (GPL-3.0). */
public final class RenderUtils {
    public static boolean rendering3D = true;
    public static Vec3 center = Vec3.ZERO;
    public static final Matrix4f projection = new Matrix4f();
    private static final Matrix4f viewProj = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;

    private RenderUtils() {}

    public static void updateScreenCenter(Matrix4fc projection, Matrix4fc view) {
        RenderUtils.projection.set(projection);
        Matrix4f invProjection = new Matrix4f(projection).invert();
        Matrix4f invView = new Matrix4f(view).invert();
        Vector4f center4 = new Vector4f(0, 0, 0, 1).mul(invProjection).mul(invView);
        center4.div(center4.w);
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        center = new Vec3(camera.x + center4.x, camera.y + center4.y, camera.z + center4.z);
        RenderUtils.camera = camera;
        viewProj.set(projection).mul(view);
    }

    /**
     * Projects a world position to GUI coordinates using the matrices from the last rendered frame.
     * Returns {x, y} or null when the point is behind the camera.
     */
    public static double[] toScreen(Vec3 pos, int guiWidth, int guiHeight) {
        Vector4f v = new Vector4f((float) (pos.x - camera.x), (float) (pos.y - camera.y), (float) (pos.z - camera.z), 1f).mul(viewProj);
        if (v.w <= 0.05f) return null;
        double nx = v.x / v.w, ny = v.y / v.w;
        return new double[]{(nx + 1) / 2 * guiWidth, (1 - ny) / 2 * guiHeight};
    }
}
