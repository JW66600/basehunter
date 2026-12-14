package dev.basehunter.modules.fun;

import dev.basehunter.mixin.AvatarAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.*;

/**
 * Lets Base Hunter players see each other's emotes on any server, with no server plugin.
 *
 * Every client tells the server which skin layers it shows (one byte), and the server copies that byte
 * to everyone nearby. Only 7 bits are used by the game; the top bit (0x80) does nothing in vanilla.
 * We flash that bit in a short pattern: on for (emote number + 1) frames, off for one frame, then on
 * for as long as the emote plays. Other Base Hunter clients read the pattern and animate the player.
 * Players without the mod see nothing different.
 */
public final class EmoteSync {
    private EmoteSync() {}

    public static final int BIT = 0x80;
    static final int FRAME = 3; // ticks per frame

    // ---- sending ----
    private static boolean bit;
    private static final ArrayDeque<int[]> plan = new ArrayDeque<>(); // {tick, bit}
    private static int clock;

    public static boolean bit() { return bit; }

    static void send(Emotes.Emote e) {
        plan.clear();
        int t = clock;
        if (bit) { plan.add(new int[]{t, 0}); t += FRAME * 2; } // finish a previous emote cleanly
        plan.add(new int[]{t, 1});
        t += FRAME * (e.ordinal() + 1);
        plan.add(new int[]{t, 0});
        t += FRAME;
        plan.add(new int[]{t, 1});
    }

    static void sendStop() {
        plan.clear();
        plan.add(new int[]{clock, 0});
    }

    // ---- receiving ----
    private enum Phase { IDLE, PULSE, GAP, PLAYING }
    private static final class Track { boolean last; Phase phase = Phase.IDLE; int since; Emotes.Emote pending; }
    private static final Map<Integer, Track> tracks = new HashMap<>();
    private static final Map<Integer, Emotes.Emote> remote = new HashMap<>();

    public static Emotes.Emote remote(int id) { return remote.get(id); }

    /** Test hook: also decode your own signal as the server echoes it back. */
    public static boolean includeSelf;

    /** Test hook: make another player look like they're emoting. */
    public static void forceRemote(int id, Emotes.Emote e) { if (e == null) remote.remove(id); else remote.put(id, e); }

    static void tick(Minecraft mc, boolean share, boolean receive) {
        clock++;
        // send
        while (!plan.isEmpty() && plan.peek()[0] <= clock) {
            boolean b = plan.poll()[1] == 1 && share;
            if (b != bit) { bit = b; if (mc.player != null) mc.options.broadcastOptions(); }
        }
        // receive
        if (mc.level == null || !receive) { tracks.clear(); remote.clear(); return; }
        Set<Integer> seen = new HashSet<>();
        for (Player p : mc.level.players()) {
            if (p == mc.player && !includeSelf) continue;
            int id = p.getId();
            seen.add(id);
            boolean on = (p.getEntityData().get(AvatarAccessor.basehunter$customisation()) & BIT) != 0;
            Track tr = tracks.computeIfAbsent(id, k -> { Track n = new Track(); n.last = on; n.since = clock; return n; });
            if (on != tr.last) {
                int len = clock - tr.since;
                if (on) {
                    if (tr.phase == Phase.GAP && tr.pending != null && len <= FRAME * 3) { tr.phase = Phase.PLAYING; remote.put(id, tr.pending); }
                    else tr.phase = Phase.PULSE;
                } else {
                    if (tr.phase == Phase.PULSE) {
                        int idx = Math.round(len / (float) FRAME) - 1;
                        Emotes.Emote[] all = Emotes.Emote.values();
                        tr.pending = idx >= 0 && idx < all.length ? all[idx] : null;
                        tr.phase = tr.pending != null ? Phase.GAP : Phase.IDLE;
                    } else {
                        tr.phase = Phase.IDLE;
                        remote.remove(id);
                    }
                }
                tr.last = on;
                tr.since = clock;
            } else if (tr.phase == Phase.GAP && clock - tr.since > FRAME * 3) {
                tr.phase = Phase.IDLE;
            }
        }
        tracks.keySet().retainAll(seen);
        remote.keySet().retainAll(seen);
    }

    static void reset() { plan.clear(); bit = false; tracks.clear(); remote.clear(); }
}
