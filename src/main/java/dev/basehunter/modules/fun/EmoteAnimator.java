package dev.basehunter.modules.fun;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;

/**
 * Poses the player model for emotes.
 *
 * The vanilla torso turns around the neck, which tears it away from the legs when it bends. Here the
 * torso turns around the hips instead: we work out where the neck and shoulders end up and move the
 * head and arms there, so the body always stays in one piece. When the hips shift, the legs tilt so
 * the feet stay where they were. Every emote fades in over a few frames.
 *
 * Model space: -x is the player's right, +y is down, -z is forward. Angles are radians.
 */
final class EmoteAnimator {
    private EmoteAnimator() {}

    /** One frame of a pose. Anything not set stays at the rest pose. */
    static final class Pose {
        float bx, by, bz;              // torso rotation, around the hips
        float hx, hy, hz;              // hip shift (px)
        float headX, headY, headZ;     // head rotation (world, not relative to the torso)
        float headFwd;                 // push the head forward (px), e.g. pecking
        float rax, ray, raz, lax, lay, laz; // arm rotations
        boolean armsFollow = true;     // arms rotate with the torso (else they keep world angles)
        float rlx, rlz, llx, llz;      // extra leg rotation
        boolean plant = true;          // tilt legs so the feet stay put when the hips move
        float lift;                    // whole body up (px), e.g. jumping
    }

    // id -> {emote ordinal, animation start, blend-in start, last drawn} on one shared clock, so players can be synced
    private static final Map<Integer, float[]> started = new HashMap<>();
    private static final long T0 = System.nanoTime();

    /** Shared clock in ticks (20 per second), the same for every player drawn. */
    static float now() { return (System.nanoTime() - T0) / 5e7f; }

    /** Test hook: animation time of a player's current emote, or -1. */
    public static float timeOf(int id) { float[] st = started.get(id); return st == null ? -1 : now() - st[1]; }

    static void apply(PlayerModel m, AvatarRenderState s, Emotes.Emote e) {
        if (e == null) { started.remove(s.id); return; }
        float n = now();
        float[] st = started.get(s.id);
        if (st == null || st[0] != e.ordinal()) {
            float start = n;
            // sync: line up with anyone already doing this emote
            if (Emotes.syncOn())
                for (float[] o : started.values()) if (o[0] == e.ordinal() && n - o[3] < 20) start = Math.min(start, o[1]);
            started.put(s.id, st = new float[]{e.ordinal(), start, n, n});
        }
        st[3] = n;
        float t = n - st[1];
        if (Boolean.getBoolean("basehunter.emoteDebug") && n - st[2] < 0.5f) System.out.println("[emote] " + s.id + " " + e + " yaw " + s.bodyRot);
        float w = smooth(Math.min(1f, (n - st[2]) / 5f));
        Pose p = new Pose();
        pose(e, t, p);
        put(m, p, w);
    }

    private static float smooth(float x) { return x * x * (3 - 2 * x); }
    private static float sin(float a) { return Mth.sin(a); }
    private static float cos(float a) { return Mth.cos(a); }
    /** Smooth 0..1 wave. */
    private static float wave(float a) { return (sin(a) + 1) / 2; }

    private static void pose(Emotes.Emote e, float t, Pose p) {
        float PI = (float) Math.PI;
        switch (e) {
            case Twerk -> {
                float b = t * 0.62f;                       // about 4 pops a second
                float pop = (float) Math.pow(Math.abs(sin(b)), 0.6);  // snappy: quick out, quick back
                p.bx = 1.2f + 0.08f * pop;                 // bent right over
                p.hz = 0.8f + 1.8f * pop;                  // hips push back
                p.hy = 1.4f * pop;                         // and bounce
                p.hx = 1.5f * sin(b * 0.5f);               // side to side every other beat
                p.bz = -0.12f * sin(b * 0.5f);             // shoulders stay put while the hips shake
                p.by = 0.1f * sin(b * 0.5f);
                p.headX = -0.35f; p.headY = -0.12f * sin(b * 0.5f);  // looking forward / back over the shoulder
                // hands on knees
                p.armsFollow = false;
                p.rax = -0.55f; p.raz = -0.18f;
                p.lax = -0.55f; p.laz = 0.18f;
                // wide stance
                p.rlz = 0.16f; p.llz = -0.16f;
            }
            case Floss -> {
                float a = t * 0.33f;
                float side = sin(a);                       // arms to one side, hips to the other
                p.armsFollow = false;
                p.raz = 0.65f * side + 0.1f; p.laz = 0.65f * side - 0.1f;
                // the arm on the far side goes behind, the other crosses in front; they swap as they pass the middle
                p.rax = 0.45f * side; p.lax = -0.45f * side;
                p.hx = 1.6f * side;
                p.bz = -0.15f * side;                      // shoulders stay over the middle while the hips swing
                p.by = 0.1f * side;
                p.headZ = -0.06f * side; p.headX = 0.05f;
            }
            case Disco -> {
                float a = t * 0.3f;
                float up = smooth(wave(a));                // 1 = pointing up, 0 = across the body
                p.rax = Mth.lerp(up, -0.25f, -2.75f);
                p.raz = Mth.lerp(up, 0.65f, -0.35f);
                p.lax = 0.15f; p.laz = -0.55f;              // hand on hip
                p.hx = 1.0f * sin(a);
                p.bz = -0.08f * sin(a);
                p.headX = Mth.lerp(up, 0.35f, -0.45f);
                p.headY = Mth.lerp(up, 0.25f, -0.35f);
            }
            case Wave -> {
                p.rax = -2.9f; p.raz = -0.25f + 0.45f * sin(t * 0.75f);
                p.bz = 0.05f * sin(t * 0.375f);
                p.headZ = 0.08f * sin(t * 0.375f); p.headX = -0.05f;
                p.lax = 0.05f; p.laz = -0.08f;
            }
            case Dab -> {
                float bob = 0.04f * sin(t * 0.2f);
                p.bx = 0.18f; p.by = -0.25f; p.bz = 0.05f;
                p.headX = 0.75f + bob; p.headY = -0.55f; p.headZ = 0.15f;
                p.armsFollow = false;
                p.lax = -1.75f; p.lay = 0.95f; p.laz = -0.35f;  // bent arm across the face
                p.rax = -2.3f; p.raz = 1.75f;                   // other arm straight out and up
            }
            case Cheer -> {
                float pump = Math.abs(sin(t * 0.55f));
                p.rax = -2.95f + 0.35f * pump; p.raz = -0.35f;
                p.lax = -2.95f + 0.35f * pump; p.laz = 0.35f;
                p.headX = -0.4f;
                p.lift = 1.2f * pump;
                p.plant = false;
            }
            case Clap -> {
                float c = Math.abs(sin(t * 0.8f));
                p.rax = -1.25f; p.lax = -1.25f;
                p.ray = -0.1f - 0.45f * c; p.lay = 0.1f + 0.45f * c;
                p.headX = 0.1f * c;
                p.bx = 0.04f * c;
            }
            case HeadBang -> {
                float a = t * 1.0f;
                p.bx = 0.22f + 0.18f * sin(a);
                p.headX = 0.25f + 0.55f * sin(a);
                p.rax = -2.7f; p.raz = -0.35f;             // horns up
                p.lax = -0.7f; p.lay = 0.35f; p.laz = 0.1f;
                p.hz = 0.4f * sin(a);
            }
            case Chicken -> {
                float a = t * 0.9f;
                float flap = Math.abs(sin(a));
                float peck = Math.max(0, sin(a * 0.5f));
                // hands tucked behind, elbows flapping like little wings
                p.armsFollow = true;
                p.rax = 0.55f; p.ray = 0.35f; p.raz = 0.25f + 0.4f * flap;
                p.lax = 0.55f; p.lay = -0.35f; p.laz = -0.25f - 0.4f * flap;
                p.bx = 0.3f;
                p.headFwd = 2.5f * peck;
                p.headX = -0.15f + 0.25f * peck;
                p.hz = 0.5f * flap;
            }
            case JumpingJacks -> {
                float j = smooth(wave(t * 0.42f - PI / 2));
                p.raz = 2.9f * j; p.laz = -2.9f * j;
                p.rlz = 0.32f * j; p.llz = -0.32f * j;
                p.lift = 2.5f * (float) Math.sin(Math.PI * j);
                p.plant = false;
            }
            case TPose -> {
                p.raz = PI / 2; p.laz = -PI / 2;
            }
            case Zombie -> {
                float a = t * 0.15f;
                p.rax = -1.55f + 0.06f * sin(a * 2); p.lax = -1.55f - 0.06f * sin(a * 2);
                p.bz = 0.06f * sin(a); p.hx = 0.6f * sin(a);
                p.headZ = 0.22f; p.headX = 0.15f;
            }
            case Salute -> {
                p.rax = -2.3f; p.ray = -0.5f; p.raz = 0.6f;
                p.headX = -0.05f;
            }
            case Facepalm -> {
                p.bx = 0.12f;
                p.headX = 0.5f + 0.06f * sin(t * 0.25f);
                p.headY = 0.12f * sin(t * 0.5f);
                p.rax = -2.3f; p.ray = -0.55f; p.raz = 0.15f;
                p.lax = -0.2f; p.laz = -0.1f;
            }
            case Shrug -> {
                float u = smooth(wave(t * 0.25f));
                p.rax = -0.55f; p.raz = 0.55f + 0.25f * u; p.ray = -0.2f;
                p.lax = -0.55f; p.laz = -0.55f - 0.25f * u; p.lay = 0.2f;
                p.headZ = 0.12f * u; p.headX = -0.05f;
            }
            case Bow -> {
                // bow down from the hips, hold, come back up
                float u = smooth(Math.min(1f, Math.max(0f, 1.6f * wave(t * 0.12f - 1.57f) - 0.3f)));
                p.bx = 0.9f * u;
                p.headX = 0.75f * u;
                p.rax = 0.15f * u; p.lax = 0.15f * u;
                p.hz = -1.2f * u;               // hips go back a little to balance
            }
            case Flex -> {
                float u = smooth(wave(t * 0.3f));
                p.raz = 1.35f + 0.2f * u; p.rax = -0.35f - 0.25f * u;
                p.laz = -1.35f - 0.2f * u; p.lax = -0.35f - 0.25f * u;
                p.bx = -0.06f; p.by = 0.12f * sin(t * 0.15f);
                p.headY = 0.25f * sin(t * 0.15f); p.headX = -0.15f;
                p.hx = 0.4f * sin(t * 0.15f);
            }
            case Robot -> {
                // snap between stiff poses every 6 ticks
                int step = (int) (t / 6f) % 4;
                switch (step) {
                    case 0 -> { p.rax = -1.57f; p.lax = 0f; p.headY = 0.5f; }
                    case 1 -> { p.rax = -1.57f; p.lax = -1.57f; p.headY = 0f; p.by = 0.2f; }
                    case 2 -> { p.rax = 0f; p.lax = -1.57f; p.headY = -0.5f; p.by = -0.2f; }
                    default -> { p.rax = -0.8f; p.raz = 0.6f; p.lax = -0.8f; p.laz = -0.6f; p.headX = 0.3f; }
                }
                p.lift = step % 2 == 0 ? 0 : -0.6f;
            }
            case Point -> {
                p.rax = -1.55f; p.ray = -0.08f;
                p.lax = 0.1f; p.laz = -0.12f;
                p.headX = -0.05f;
                p.bx = -0.04f + 0.03f * sin(t * 0.5f);
                p.lift = -0.2f + 0.2f * sin(t * 0.5f);
            }
            case Laugh -> {
                float s = sin(t * 1.5f);
                p.bx = -0.18f + 0.07f * s;     // leaning back, shaking
                p.headX = -0.45f + 0.1f * s;
                p.headZ = 0.06f * sin(t * 0.7f);
                p.rax = -0.55f; p.raz = -0.35f; // holding the belly
                p.lax = -0.55f; p.laz = 0.35f;
                p.hz = 0.3f * s;
            }
            case FistPump -> {
                float a = Math.abs(sin(t * 0.45f));
                p.rax = -2.75f + 0.55f * a; p.raz = -0.15f;
                p.lax = 0.15f; p.laz = -0.5f;    // hand on the hip
                p.headX = -0.25f;
                p.lift = 1.2f * a;
                p.bx = -0.05f;
            }
            case Kick -> {
                float a = t * 0.55f, s = sin(a);
                p.rlx = -1.1f * Math.max(0f, s);
                p.llx = -1.1f * Math.max(0f, -s);
                p.plant = false;
                p.rax = 0.9f * s - 0.2f; p.lax = -0.9f * s - 0.2f;
                p.raz = 0.2f; p.laz = -0.2f;
                p.lift = 0.8f * Math.abs(s);
                p.bx = -0.08f;
            }
            case Rain -> {
                float f = sin(t * 1.1f);
                p.rax = -1.25f + 0.45f * f; p.ray = -0.35f; p.raz = 0.15f; // flicking bills off the stack
                p.lax = -1.0f; p.lay = 0.35f;                                // holding the stack
                p.headX = 0.15f; p.headY = 0.1f;
                p.by = 0.05f * f;
            }
            case CrouchSpam -> {
                // fast crouch-uncrouch
                float u = smooth(Mth.clamp(wave(t * 1.4f) * 1.6f - 0.3f, 0f, 1f));
                p.bx = 0.5f * u;
                p.hz = 2.6f * u;
                p.lift = -2.2f * u;
                p.headX = -0.3f * u;
                p.rax = 0.25f * u; p.lax = 0.25f * u;
            }
            case LTaunt -> {
                // "L" on the forehead, swaying
                p.rax = -2.55f; p.ray = -0.35f; p.raz = 0.3f;
                p.lax = 0.1f; p.laz = -0.35f;
                p.bz = 0.07f * sin(t * 0.3f); p.hx = 0.5f * sin(t * 0.3f);
                p.headZ = -0.12f * sin(t * 0.3f); p.headX = -0.1f;
            }
            case GG -> {
                // quick nod with both thumbs out front
                float n = Math.max(0f, sin(t * 0.35f));
                p.rax = -1.25f; p.ray = 0.1f; p.lax = -1.25f; p.lay = -0.1f;
                p.bx = 0.25f * n; p.headX = 0.35f * n;
                p.hz = -0.8f * n;
            }
            case Sit -> {
                // sit on the ground, hands on the knees
                p.plant = false;
                p.rlx = -1.45f; p.llx = -1.45f; p.rlz = 0.12f; p.llz = -0.12f;
                p.lift = -10f;
                p.bx = -0.08f;
                p.rax = -0.75f; p.lax = -0.75f; p.raz = 0.12f; p.laz = -0.12f;
                p.headX = 0.05f * sin(t * 0.08f); p.headY = 0.25f * sin(t * 0.05f);
            }
            case Cry -> {
                // hands on the face, shaking
                float s = sin(t * 1.9f);
                p.bx = 0.15f + 0.03f * s;
                p.headX = 0.4f + 0.05f * s;
                p.rax = -2.15f; p.ray = -0.45f; p.raz = 0.2f;
                p.lax = -2.15f; p.lay = 0.45f; p.laz = -0.2f;
                p.lift = 0.15f * s;
            }
            case BringIt -> {
                // "come here" with both hands
                p.rax = -1.35f + 0.4f * wave(t * 0.6f); p.raz = 0.25f;
                p.lax = -1.35f + 0.4f * wave(t * 0.6f + 1.2f); p.laz = -0.25f;
                p.bx = -0.06f; p.headX = -0.12f;
                p.headY = 0.1f * sin(t * 0.2f);
            }
            case Victory -> {
                // arms up in a V, bouncing
                float b = Math.abs(sin(t * 0.3f));
                p.raz = 2.55f; p.laz = -2.55f; p.rax = -0.25f; p.lax = -0.25f;
                p.bz = 0.08f * sin(t * 0.15f); p.hx = 0.6f * sin(t * 0.15f);
                p.headX = -0.3f;
                p.lift = 0.9f * b;
            }
            case Watch -> {
                // look at the wrist, tap a foot
                p.lax = -1.35f; p.lay = 0.6f; p.laz = 0.1f;
                p.rax = 0.15f; p.raz = 0.5f;            // other hand on the hip
                p.headX = 0.45f; p.headY = 0.2f;
                p.rlx = -0.18f * Math.max(0f, sin(t * 0.8f));
            }
            case Swim -> {
                float a = t * 0.4f;
                p.bx = 0.25f;
                p.rax = -2.8f + 1.3f * sin(a); p.lax = -2.8f - 1.3f * sin(a);
                p.raz = -0.25f; p.laz = 0.25f;
                p.rlx = 0.45f * sin(a * 2); p.llx = -0.45f * sin(a * 2);
                p.headX = -0.35f;
            }
        }
    }

    // ---- turning a pose into model part positions ----

    private static final float[] tmp = new float[3];

    /** Rotates (x, y, z) the same way a ModelPart does (X, then Y, then Z) into tmp. */
    private static void rot(float x, float y, float z, float rx, float ry, float rz) {
        float c = cos(rx), s = sin(rx);
        float y1 = y * c - z * s, z1 = y * s + z * c;
        c = cos(ry); s = sin(ry);
        float x2 = x * c + z1 * s, z2 = -x * s + z1 * c;
        c = cos(rz); s = sin(rz);
        tmp[0] = x2 * c - y1 * s; tmp[1] = x2 * s + y1 * c; tmp[2] = z2;
    }

    private static void put(PlayerModel m, Pose p, float w) {
        float lift = -p.lift;
        // hips
        float hx = p.hx, hy = 12 + p.hy + lift, hz = p.hz;
        // torso pivot (neck) = hips + rotated (0, -12, 0)
        rot(0, -12, 0, p.bx, p.by, p.bz);
        float nx = hx + tmp[0], ny = hy + tmp[1], nz = hz + tmp[2];
        set(m.body, nx, ny, nz, p.bx, p.by, p.bz, w);
        set(m.head, nx, ny, nz - p.headFwd, p.headX, p.headY, p.headZ, w);

        float fx = p.armsFollow ? p.bx : 0, fy = p.armsFollow ? p.by : 0, fz = p.armsFollow ? p.bz : 0;
        // shoulders sit 2px below the neck and 5px to each side, turned with the torso
        rot(-5, 2, 0, p.bx, p.by, p.bz);
        float rsx = nx + tmp[0], rsy = ny + tmp[1], rsz = nz + tmp[2];
        set(m.rightArm, rsx, rsy, rsz, p.rax + fx, p.ray + fy, p.raz + fz, w);
        rot(5, 2, 0, p.bx, p.by, p.bz);
        set(m.leftArm, nx + tmp[0], ny + tmp[1], nz + tmp[2], p.lax + fx, p.lay + fy, p.laz + fz, w);

        // legs hang from the hips; with plant on they tilt so the feet stay where they were
        float plx = 0, plz = 0;
        if (p.plant) {
            plz = (float) Math.asin(Mth.clamp(hx / 12f, -0.9f, 0.9f));
            plx = (float) Math.asin(Mth.clamp(-hz / 12f, -0.9f, 0.9f));
        }
        set(m.rightLeg, -1.9f + hx, hy, hz, plx + p.rlx, 0, plz + p.rlz, w);
        set(m.leftLeg, 1.9f + hx, hy, hz, plx + p.llx, 0, plz + p.llz, w);
    }

    /** Blends a part from where vanilla put it toward the target by w. */
    private static void set(ModelPart part, float x, float y, float z, float rx, float ry, float rz, float w) {
        if (w <= 0) return;
        part.x = Mth.lerp(w, part.x, x);
        part.y = Mth.lerp(w, part.y, y);
        part.z = Mth.lerp(w, part.z, z);
        part.xRot = Mth.lerp(w, part.xRot, rx);
        part.yRot = Mth.lerp(w, part.yRot, ry);
        part.zRot = Mth.lerp(w, part.zRot, rz);
    }
}
