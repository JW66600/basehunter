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
 * <ul>
 *   <li>The torso turns around the hips (not the neck like vanilla), and the head and arms are moved to where the neck
 *   and shoulders end up, so the body never comes apart. When the hips shift, the legs tilt so the feet stay put.</li>
 *   <li>Moves are keyframes with easing on a 120 BPM beat (10 ticks), the same beat as the dance sounds, plus a
 *   "groove" layer: knee bounce, head nod and weight shifts, so nothing moves like a metronome.</li>
 *   <li>Every frame the pose is smoothed (critically damped), each emote fades in, and when it ends it fades back
 *   out to standing instead of snapping.</li>
 * </ul>
 *
 * Model space: -x is the player's right, +y is down, -z is forward. Angles are radians.
 * Arms: xRot -PI = straight up, -PI/2 = forward; right arm zRot + = out to the side (left arm -).
 */
final class EmoteAnimator {
    private EmoteAnimator() {}

    static final float PI = (float) Math.PI;
    static final float BEAT = 10f; // ticks per beat (120 BPM)

    /** One frame of a pose. Anything not set stays at the rest pose. */
    static final class Pose {
        float bx, by, bz;              // torso rotation, around the hips
        float hx, hy, hz;              // hip shift (px)
        float headX, headY, headZ;     // head rotation (world, not relative to the torso)
        float headFwd;                 // push the head forward (px), e.g. pecking
        float rax, ray, raz, lax, lay, laz; // arm rotations
        float armsFollow = 1;          // 1 = arms rotate with the torso, 0 = they keep world angles
        float rlx, rlz, llx, llz;      // extra leg rotation
        float plant = 1;               // 1 = tilt legs so the feet stay put when the hips move
        float lift;                    // whole body up (px), e.g. jumping

        float[] arr() { return new float[]{bx, by, bz, hx, hy, hz, headX, headY, headZ, headFwd, rax, ray, raz, lax, lay, laz, armsFollow, rlx, rlz, llx, llz, plant, lift}; }
        void from(float[] a) {
            bx = a[0]; by = a[1]; bz = a[2]; hx = a[3]; hy = a[4]; hz = a[5]; headX = a[6]; headY = a[7]; headZ = a[8]; headFwd = a[9];
            rax = a[10]; ray = a[11]; raz = a[12]; lax = a[13]; lay = a[14]; laz = a[15]; armsFollow = a[16];
            rlx = a[17]; rlz = a[18]; llx = a[19]; llz = a[20]; plant = a[21]; lift = a[22];
        }
    }

    /** Per player: what's playing, when it started (shared clock), the smoothed pose, and fade state. */
    private static final class State {
        int emote; float start, blendStart, lastSeen, stopAt = -1;
        float[] cur;   // smoothed pose
    }
    private static final Map<Integer, State> states = new HashMap<>();
    private static final long T0 = System.nanoTime();

    /** Shared clock in ticks (20 per second), the same for every player drawn. */
    static float now() { return (System.nanoTime() - T0) / 5e7f; }

    /** Test hook: animation time of a player's current emote, or -1. */
    public static float timeOf(int id) { State st = states.get(id); return st == null || st.stopAt >= 0 ? -1 : now() - st.start; }

    private static final float FADE_IN = 6f, FADE_OUT = 7f;

    static void apply(PlayerModel m, AvatarRenderState s, Emotes.Emote e) {
        float n = now();
        State st = states.get(s.id);
        if (e == null) {
            // fade out from the last pose
            if (st == null || st.cur == null) { states.remove(s.id); return; }
            if (st.stopAt < 0) st.stopAt = n;
            float w = 1 - smooth(Math.min(1f, (n - st.stopAt) / FADE_OUT));
            if (w <= 0) { states.remove(s.id); return; }
            Pose p = new Pose();
            p.from(st.cur);
            put(m, p, w);
            return;
        }
        if (st == null || st.emote != e.ordinal() || st.stopAt >= 0) {
            State nst = new State();
            nst.emote = e.ordinal();
            nst.start = n;
            // sync: line up with anyone already doing this emote
            if (Emotes.syncOn())
                for (State o : states.values()) if (o.emote == e.ordinal() && o.stopAt < 0 && n - o.lastSeen < 20) nst.start = Math.min(nst.start, o.start);
            nst.blendStart = n;
            nst.lastSeen = n;
            if (st != null && st.cur != null) {
                // blend straight across from wherever the last emote (or its fade-out) was
                float wOld = st.stopAt < 0 ? 1 : 1 - smooth(Math.min(1f, (n - st.stopAt) / FADE_OUT));
                nst.cur = st.cur.clone();
                for (int i = 0; i < nst.cur.length; i++) if (i != 16 && i != 21) nst.cur[i] *= wOld;
                nst.blendStart = n - FADE_IN; // already "in": the smoothing does the blend
            }
            states.put(s.id, nst);
            st = nst;
        }
        float dt = Math.max(0f, Math.min(5f, n - st.lastSeen));
        st.lastSeen = n;
        float t = n - st.start;
        if (Boolean.getBoolean("basehunter.emoteDebug") && n - st.blendStart < 0.5f) System.out.println("[emote] " + s.id + " " + e + " yaw " + s.bodyRot);

        Pose target = new Pose();
        pose(e, t, target);
        float[] tgt = target.arr();
        if (st.cur == null) st.cur = tgt.clone(); // from rest: the fade-in does the blend
        // critically damped follow: softens hard keyframe edges without lag you can see
        float k = 1 - (float) Math.exp(-dt * snappiness(e));
        for (int i = 0; i < tgt.length; i++) st.cur[i] += (tgt[i] - st.cur[i]) * k;
        float w = smooth(Math.min(1f, (n - st.blendStart) / FADE_IN));
        Pose p = new Pose();
        p.from(st.cur);
        put(m, p, w);
    }

    /** How hard each emote follows its keyframes (per tick). Snappy moves get a higher value. */
    private static float snappiness(Emotes.Emote e) {
        return switch (e) {
            case Robot, CrouchSpam, Twerk, Clap, HeadBang -> 6f;
            case TPose, Salute, Sit -> 2.5f;
            default -> 4f;
        };
    }

    // ---- motion helpers ----

    static float sin(float a) { return Mth.sin(a); }
    static float cos(float a) { return Mth.cos(a); }
    static float smooth(float x) { return x * x * (3 - 2 * x); }
    /** Ease in-out (cubic). */
    static float ease(float x) { return x < 0.5f ? 4 * x * x * x : 1 - (float) Math.pow(-2 * x + 2, 3) / 2; }
    /** Ease out with a little overshoot (snappy hits). */
    static float backOut(float x) { float c = 1.6f, c3 = c + 1; float y = x - 1; return 1 + c3 * y * y * y + c * y * y; }

    /** Loops through the keys, evenly spaced over period ticks, easing between them. */
    static float kf(float t, float period, float... k) {
        float x = (((t % period) + period) % period) / period * k.length;
        int i = Math.min((int) x, k.length - 1);
        float f = x - i;
        float a = k[i], b = k[(i + 1) % k.length];
        return a + (b - a) * ease(f);
    }

    /** Like kf but each move snaps in (back-out) then holds, for hitting poses on the beat. */
    static float hit(float t, float period, float... k) {
        float x = (((t % period) + period) % period) / period * k.length;
        int i = Math.min((int) x, k.length - 1);
        float f = Math.min(1f, (x - i) * 2.5f); // move in the first 40% of the step, hold the rest
        float a = k[(i + k.length - 1) % k.length], b = k[i];
        return a + (b - a) * backOut(f);
    }

    /** 0..1 pulse on every beat: quick dip and back (for knee bounces). */
    static float pulse(float t, float period) {
        float f = (((t % period) + period) % period) / period;
        return f < 0.25f ? ease(f / 0.25f) : 1 - ease((f - 0.25f) / 0.75f);
    }

    /** Groove: knee bounce on the beat, slight head nod, gentle body sway. amount 0..1. */
    static void groove(Pose p, float t, float amount) {
        float b = pulse(t, BEAT);
        p.lift -= 0.7f * b * amount;          // dip on the beat
        p.hz += 0.35f * b * amount;           // hips sit back a touch
        p.bx += 0.05f * b * amount;
        p.headX += 0.09f * b * amount;        // nod
        p.hx += 0.4f * sin(t * PI / (2 * BEAT)) * amount; // weight shift every 2 beats
        p.bz -= 0.03f * sin(t * PI / (2 * BEAT)) * amount;
    }

    /** Idle breathing so held poses aren't frozen. */
    static void breathe(Pose p, float t) {
        float b = sin(t * 0.12f);
        p.bx += 0.012f * b;
        p.headX += 0.02f * b;
        p.raz += 0.02f * b; p.laz -= 0.02f * b;
    }

    // ---- the emotes ----

    private static void pose(Emotes.Emote e, float t, Pose p) {
        switch (e) {
            case Twerk -> {
                // bent over, hands on knees, hips pop back on every half beat, side shake every other beat
                float pop = pulse(t, BEAT / 2);
                float side = kf(t, BEAT * 2, 1, -1);
                p.bx = 1.15f + 0.06f * pop;
                p.hz = 1.0f + 1.9f * pop;
                p.hy = 1.2f * pop;
                p.hx = 1.4f * side;
                p.bz = -0.1f * side;
                p.by = 0.08f * side;
                p.headX = -0.4f; p.headY = -0.15f * side;
                p.armsFollow = 0;
                p.rax = -0.6f; p.raz = -0.2f;
                p.lax = -0.6f; p.laz = 0.2f;
                p.rlz = 0.18f; p.llz = -0.18f;
            }
            case Wave -> {
                // big friendly wave from the shoulder, body leans into it
                float sway = sin(t * PI / BEAT);
                p.rax = -2.75f; p.ray = -0.15f;
                p.raz = -0.15f + 0.5f * kf(t, BEAT, 1, -1);
                p.bz = 0.06f * sway; p.hx = -0.5f * sway;
                p.headZ = 0.12f * sway; p.headX = -0.08f; p.headY = 0.1f;
                p.lax = 0.08f; p.laz = -0.1f;
                breathe(p, t);
            }
            case Dab -> {
                // wind up, snap into the dab on the beat, hold, swap sides every 4 beats
                float s = hit(t, BEAT * 8, 0, 1, 1, 1, 0, -1, -1, -1);
                float a = Math.abs(s), d = Math.signum(s);
                p.bx = 0.2f * a; p.by = -0.25f * s; p.bz = 0.05f * s;
                p.headX = 0.7f * a; p.headY = -0.55f * s; p.headZ = 0.15f * s;
                p.armsFollow = 0;
                if (d >= 0) {
                    p.lax = -1.8f * a; p.lay = 0.95f * a; p.laz = -0.35f * a;   // bent arm across the face
                    p.rax = -2.3f * a; p.raz = 1.75f * a;                      // other arm straight out and up
                } else {
                    p.rax = -1.8f * a; p.ray = -0.95f * a; p.raz = 0.35f * a;
                    p.lax = -2.3f * a; p.laz = -1.75f * a;
                }
                p.lift = -0.4f * a;
            }
            case Floss -> {
                // arms swing side to side (one in front, one behind), hips go the other way; 2 swings per beat pair
                float side = kf(t, BEAT, 1, -1);
                float fb = kf(t, BEAT * 2, 1, 1, -1, -1); // which arm is in front swaps each swing
                p.armsFollow = 0;
                p.raz = 0.6f * side + 0.12f; p.laz = 0.6f * side - 0.12f;
                p.rax = 0.5f * fb; p.lax = -0.5f * fb;
                p.hx = -1.8f * side;
                p.bz = 0.16f * side;
                p.by = -0.08f * side;
                p.headZ = 0.08f * side; p.headX = 0.05f;
                p.lift = -0.3f * Math.abs(side);
            }
            case Disco -> {
                // classic point up across / down to the hip, on the beat, hips swinging
                float up = hit(t, BEAT * 2, 1, 0);
                p.rax = Mth.lerp(up, -0.2f, -2.8f);
                p.raz = Mth.lerp(up, 0.75f, -0.4f);
                p.ray = Mth.lerp(up, -0.3f, 0f);
                p.lax = 0.2f; p.laz = -0.6f;              // hand on hip
                p.headX = Mth.lerp(up, 0.35f, -0.5f);
                p.headY = Mth.lerp(up, 0.3f, -0.35f);
                p.hx = 1.2f * kf(t, BEAT * 2, -1, 1);
                p.bz = -0.08f * kf(t, BEAT * 2, -1, 1);
                groove(p, t, 1f);
            }
            case Cheer -> {
                // both arms pump up on the beat with a little hop
                float pump = pulse(t, BEAT);
                p.rax = -2.6f - 0.4f * pump; p.raz = -0.35f - 0.1f * pump;
                p.lax = -2.6f - 0.4f * pump; p.laz = 0.35f + 0.1f * pump;
                p.headX = -0.45f; p.headZ = 0.08f * sin(t * PI / BEAT);
                p.lift = 1.4f * pump;
                p.plant = 0;
                p.rlx = 0.1f * pump; p.llx = 0.1f * pump;
                p.bx = -0.08f;
            }
            case Clap -> {
                // hands come together every half beat, body bobs on the beat
                float c = pulse(t, BEAT / 2);
                p.rax = -1.3f; p.lax = -1.3f;
                p.ray = -0.05f - 0.5f * (1 - c); p.lay = 0.05f + 0.5f * (1 - c);
                p.raz = 0.1f * (1 - c); p.laz = -0.1f * (1 - c);
                groove(p, t, 0.8f);
                p.headY = 0.15f * sin(t * PI / (2 * BEAT));
            }
            case HeadBang -> {
                // full body bang on the beat, horns up
                float b = pulse(t, BEAT);
                p.bx = 0.15f + 0.35f * b;
                p.headX = 0.1f + 0.85f * b;
                p.hz = 0.8f * b;
                p.rax = -2.75f; p.raz = -0.3f;
                p.lax = -0.9f + 0.3f * b; p.lay = 0.35f; p.laz = 0.15f;
                p.rlz = 0.15f; p.llz = -0.15f;
                p.lift = -0.5f * b;
            }
            case Chicken -> {
                // elbows flap, head pecks forward on the beat, knees bob
                float flap = pulse(t, BEAT / 2);
                float peck = pulse(t, BEAT);
                p.rax = 0.45f; p.ray = 0.4f; p.raz = 0.25f + 0.55f * flap;
                p.lax = 0.45f; p.lay = -0.4f; p.laz = -0.25f - 0.55f * flap;
                p.headFwd = 2.6f * peck; p.headX = 0.25f * peck;
                p.bx = 0.22f;
                p.hz = 0.6f;
                p.lift = -0.6f * flap;
                p.hx = 0.6f * kf(t, BEAT * 2, 1, -1);
            }
            case JumpingJacks -> {
                float j = kf(t, BEAT * 2, 0, 1);
                float air = (float) Math.sin(Math.PI * ((t % BEAT) / BEAT));
                p.raz = 2.85f * j; p.laz = -2.85f * j;
                p.rlz = 0.32f * j; p.llz = -0.32f * j;
                p.lift = 2.6f * air;
                p.plant = 0;
                p.headX = -0.1f * j;
            }
            case TPose -> {
                // snap into the T, then just stand there menacingly
                float a = backOut(Math.min(1f, t / 6f));
                p.raz = PI / 2 * a; p.laz = -PI / 2 * a;
                p.headX = -0.05f;
                p.lift = 0.05f * sin(t * 0.1f);
            }
            case Zombie -> {
                // arms out, shuffling sway, head lolling
                float a = t * 0.15f;
                p.rax = -1.55f + 0.08f * sin(a * 2); p.lax = -1.55f - 0.08f * sin(a * 2);
                p.raz = 0.05f; p.laz = -0.05f;
                p.bz = 0.08f * sin(a); p.hx = 0.8f * sin(a);
                p.headZ = 0.3f * sin(a + 0.6f); p.headX = 0.2f + 0.08f * sin(a * 2);
                p.bx = 0.08f;
                p.rlx = 0.12f * sin(a); p.llx = -0.12f * sin(a);
            }
            case Salute -> {
                float a = backOut(Math.min(1f, t / 8f));
                p.rax = -2.3f * a; p.ray = -0.5f * a; p.raz = 0.6f * a;
                p.headX = -0.1f;
                p.bx = -0.04f;
                breathe(p, t);
            }
            case Facepalm -> {
                // hand comes up to the face, head shakes slowly in disbelief
                float a = ease(Math.min(1f, t / 10f));
                p.bx = 0.12f * a;
                p.headX = 0.5f * a + 0.05f * sin(t * 0.25f);
                p.headY = 0.18f * sin(t * 0.35f) * a;
                p.rax = -2.3f * a; p.ray = -0.55f * a; p.raz = 0.15f * a;
                p.lax = 0.1f; p.laz = -0.15f;
                p.hz = -0.3f * a;
            }
            case Shrug -> {
                // shoulders up with open palms, hold, drop, every 2 beats
                float u = hit(t, BEAT * 4, 0, 1, 1, 0);
                p.rax = -0.6f; p.raz = 0.5f + 0.3f * u; p.ray = -0.25f;
                p.lax = -0.6f; p.laz = -0.5f - 0.3f * u; p.lay = 0.25f;
                p.lift = 0.4f * u;
                p.headZ = 0.15f * u; p.headX = -0.08f * u;
                p.bx = -0.04f * u;
            }
            case Swim -> {
                // front crawl in the air
                float a = t * 0.4f;
                p.bx = 0.3f;
                p.rax = -2.8f + 1.4f * sin(a); p.lax = -2.8f - 1.4f * sin(a);
                p.raz = -0.25f; p.laz = 0.25f;
                p.rlx = 0.5f * sin(a * 2); p.llx = -0.5f * sin(a * 2);
                p.headX = -0.35f; p.headY = 0.25f * sin(a);
                p.by = 0.12f * sin(a);
            }
            case Bow -> {
                // right hand to the chest, deep bow from the hips, hold, come back up
                float u = kf(t, BEAT * 6, 0, 1, 1, 1, 0, 0);
                p.bx = 0.95f * u;
                p.headX = 0.6f * u;
                p.rax = -1.1f * u; p.ray = -0.7f * u;  // hand on the chest
                p.lax = 0.5f * u; p.laz = -0.1f;        // other arm sweeps back
                p.hz = -1.3f * u;
                p.rlx = 0.1f * u; p.llx = -0.2f * u;
            }
            case Flex -> {
                // double biceps, then turn to a side chest, on the beat
                float pose2 = hit(t, BEAT * 8, 0, 0, 1, 1);
                float pump = pulse(t, BEAT);
                p.raz = 1.4f + 0.12f * pump - 0.5f * pose2; p.rax = -0.45f - 0.3f * pump - 0.6f * pose2;
                p.laz = -1.4f - 0.12f * pump + 0.9f * pose2; p.lax = -0.45f - 0.3f * pump - 0.2f * pose2; p.lay = 0.6f * pose2;
                p.by = 0.45f * pose2;
                p.bx = -0.08f;
                p.headY = 0.6f * pose2; p.headX = -0.18f;
                p.lift = 0.3f * pump;
                p.rlz = 0.1f; p.llz = -0.1f;
            }
            case Robot -> {
                // stiff poses that snap on the beat
                int step = (int) (t / BEAT) % 4;
                switch (step) {
                    case 0 -> { p.rax = -1.57f; p.lax = 0f; p.headY = 0.5f; }
                    case 1 -> { p.rax = -1.57f; p.lax = -1.57f; p.headY = 0f; p.by = 0.25f; }
                    case 2 -> { p.rax = 0f; p.lax = -1.57f; p.headY = -0.5f; p.by = -0.25f; }
                    default -> { p.rax = -0.8f; p.raz = 0.7f; p.lax = -0.8f; p.laz = -0.7f; p.headX = 0.3f; }
                }
                float settle = (t % BEAT) / BEAT;
                p.lift = settle < 0.15f ? -0.6f : 0f; // little drop on each hit
            }
            case Point -> {
                // "you" - point and lean, finger jabs on the beat
                float jab = pulse(t, BEAT);
                p.rax = -1.55f - 0.08f * jab; p.ray = -0.06f;
                p.lax = 0.15f; p.laz = -0.5f; // hand on hip
                p.headX = -0.08f; p.headZ = 0.06f;
                p.bx = 0.08f * jab; p.by = 0.12f;
                p.hz = -0.4f * jab;
            }
            case Laugh -> {
                // lean back, shake, then fold forward holding the stomach
                float fold = kf(t, BEAT * 6, 0, 0, 1, 1, 0, 0);
                float s = sin(t * 1.5f);
                p.bx = -0.2f + 0.6f * fold + 0.05f * s;
                p.headX = -0.5f + 0.75f * fold + 0.1f * s;
                p.headZ = 0.08f * sin(t * 0.7f);
                p.rax = -0.6f; p.raz = -0.35f;
                p.lax = -0.6f; p.laz = 0.35f;
                p.hz = 0.3f * s - 0.8f * fold;
                p.lift = 0.15f * Math.abs(s);
            }
            case FistPump -> {
                // fist punches the sky on the beat, other hand on the hip, hop
                float a = pulse(t, BEAT);
                p.rax = -2.6f - 0.4f * a; p.raz = -0.15f;
                p.lax = 0.15f; p.laz = -0.55f;
                p.headX = -0.3f - 0.1f * a;
                p.lift = 1.3f * a;
                p.plant = 0;
                p.bx = -0.06f;
            }
            case Kick -> {
                // alternating kicks on the beat, arms swinging opposite
                float s = kf(t, BEAT * 2, 1, 0, -1, 0);
                float r = Math.max(0f, s), l = Math.max(0f, -s);
                p.rlx = -1.1f * r; p.llx = -1.1f * l;
                p.plant = 0;
                p.rax = 0.8f * r - 0.8f * l; p.lax = -0.8f * r + 0.8f * l;
                p.raz = 0.2f; p.laz = -0.2f;
                p.bx = -0.1f * (r + l);
                p.lift = 0.6f * (r + l);
                p.headX = -0.1f;
            }
            case Rain -> {
                // flicking bills off the stack on every half beat
                float f = pulse(t, BEAT / 2);
                p.rax = -1.1f - 0.5f * f; p.ray = -0.35f; p.raz = 0.15f + 0.2f * f;
                p.lax = -1.0f; p.lay = 0.4f;
                p.headX = 0.15f; p.headY = 0.12f;
                groove(p, t, 0.6f);
            }
            case CrouchSpam -> {
                // fast crouch-uncrouch, 4 a second
                float u = pulse(t, BEAT / 2);
                p.bx = 0.5f * u;
                p.hz = 2.6f * u;
                p.lift = -2.0f * u;
                p.headX = -0.25f * u;
                p.rax = 0.3f * u; p.lax = 0.3f * u;
            }
            case LTaunt -> {
                // "L" on the forehead, leaning and swaying to the beat
                float sway = kf(t, BEAT * 2, 1, -1);
                p.rax = -2.6f; p.ray = -0.35f; p.raz = 0.3f;
                p.lax = 0.15f; p.laz = -0.45f;
                p.bz = 0.08f * sway; p.hx = -0.8f * sway;
                p.headZ = -0.15f * sway; p.headX = -0.15f;
                p.bx = -0.08f;
                groove(p, t, 0.5f);
            }
            case GG -> {
                // two thumbs out, nod, then a little bow
                float bow = kf(t, BEAT * 6, 0, 0, 0, 1, 1, 0);
                float nod = pulse(t, BEAT);
                p.rax = -1.25f + 0.5f * bow; p.ray = 0.1f; p.lax = -1.25f + 0.5f * bow; p.lay = -0.1f;
                p.bx = 0.55f * bow;
                p.headX = 0.25f * nod + 0.4f * bow;
                p.hz = -0.9f * bow;
            }
            case Sit -> {
                // sit on the ground, lean back on one hand, foot tapping
                p.plant = 0;
                p.rlx = -1.45f; p.llx = -1.3f; p.rlz = 0.12f; p.llz = -0.18f;
                p.lift = -10f;
                p.bx = -0.2f;
                p.rax = 0.65f; p.raz = 0.3f;          // leaning back on the right hand
                p.lax = -0.8f; p.laz = -0.1f;         // left hand on the knee
                p.llx += 0.12f * Math.max(0f, sin(t * PI / (BEAT / 2)));
                p.headX = 0.05f * sin(t * 0.08f); p.headY = 0.3f * sin(t * 0.05f);
            }
            case Cry -> {
                // hands on the face, shoulders shaking with sobs
                float sob = pulse(t, BEAT * 0.8f);
                p.bx = 0.2f + 0.06f * sob;
                p.headX = 0.45f + 0.08f * sob;
                p.rax = -2.15f; p.ray = -0.45f; p.raz = 0.2f;
                p.lax = -2.15f; p.lay = 0.45f; p.laz = -0.2f;
                p.lift = 0.3f * sob;
                p.hz = -0.4f;
            }
            case BringIt -> {
                // "come here" with both hands, alternating, bouncing on the toes
                p.rax = -1.4f + 0.55f * kf(t, BEAT, 0, 1); p.raz = 0.25f; p.ray = -0.1f;
                p.lax = -1.4f + 0.55f * kf(t + BEAT / 2, BEAT, 0, 1); p.laz = -0.25f; p.lay = 0.1f;
                p.bx = -0.08f; p.headX = -0.15f;
                p.headY = 0.12f * sin(t * PI / (2 * BEAT));
                p.lift = 0.5f * pulse(t, BEAT);
                p.rlz = 0.12f; p.llz = -0.12f;
            }
            case Victory -> {
                // arms up in a V, bouncing, looking at the sky
                float b = pulse(t, BEAT);
                p.raz = 2.5f + 0.1f * b; p.laz = -2.5f - 0.1f * b; p.rax = -0.25f; p.lax = -0.25f;
                p.bz = 0.08f * sin(t * PI / (2 * BEAT)); p.hx = -0.7f * sin(t * PI / (2 * BEAT));
                p.headX = -0.35f;
                p.lift = 1.0f * b;
                p.plant = 0;
            }
            case Watch -> {
                // look at the wrist, sigh, tap a foot on the beat
                float look = kf(t, BEAT * 8, 0, 1, 1, 1, 1, 1, 1, 0);
                p.lax = -1.35f * look; p.lay = 0.65f * look; p.laz = 0.1f;
                p.rax = 0.15f; p.raz = 0.55f;
                p.headX = 0.45f * look - 0.1f * (1 - look); p.headY = 0.25f * look;
                p.rlx = -0.2f * pulse(t, BEAT);
                breathe(p, t);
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

        float af = Mth.clamp(p.armsFollow, 0, 1);
        float fx = p.bx * af, fy = p.by * af, fz = p.bz * af;
        // shoulders sit 2px below the neck and 5px to each side, turned with the torso
        rot(-5, 2, 0, p.bx, p.by, p.bz);
        set(m.rightArm, nx + tmp[0], ny + tmp[1], nz + tmp[2], p.rax + fx, p.ray + fy, p.raz + fz, w);
        rot(5, 2, 0, p.bx, p.by, p.bz);
        set(m.leftArm, nx + tmp[0], ny + tmp[1], nz + tmp[2], p.lax + fx, p.lay + fy, p.laz + fz, w);

        // legs hang from the hips; with plant on they tilt so the feet stay where they were
        float pl = Mth.clamp(p.plant, 0, 1);
        float plz = pl * (float) Math.asin(Mth.clamp(hx / 12f, -0.9f, 0.9f));
        float plx = pl * (float) Math.asin(Mth.clamp(-hz / 12f, -0.9f, 0.9f));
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
