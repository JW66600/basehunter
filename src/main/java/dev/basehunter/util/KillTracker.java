package dev.basehunter.util;

import dev.basehunter.BaseHunter;
import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.*;
import java.util.function.Consumer;

/**
 * Counts your player kills and deaths for the kill streak HUD, whether or not Kill Effect is on.
 * A death counts as your kill if you hit that player in the last few seconds.
 */
public final class KillTracker {
    public static final KillTracker INSTANCE = new KillTracker();
    private KillTracker() {}

    public static int streak, best, kills, deaths;
    public static long lastKillAt;
    public static String lastVictim = "";
    private static final Map<Integer, Long> hits = new HashMap<>();
    private static final Set<Integer> counted = new HashSet<>();
    private static final List<Consumer<Player>> listeners = new ArrayList<>();
    private static boolean wasDead;

    public static void init() { BaseHunter.EVENT_BUS.subscribe(INSTANCE); }
    public static void onKill(Consumer<Player> l) { listeners.add(l); }

    /** Lets other modules (Auto Crystal, Kill Aura) credit a hit. */
    public static void credit(Entity e) { if (e instanceof Player) hits.put(e.getId(), System.currentTimeMillis()); }

    @EventHandler
    private void onSend(PacketEvent.Send e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.packet instanceof ServerboundAttackPacket p && mc.level != null) credit(mc.level.getEntity(p.entityId()));
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive e) {
        if (!(e.packet instanceof ClientboundEntityEventPacket p) || p.getEventId() != 3) return;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.level == null || mc.player == null) return;
            if (!(p.getEntity(mc.level) instanceof Player v)) return;
            if (v == mc.player) { died(); return; }
            if (FakeEntities.is(v) || !counted.add(v.getId())) return;
            Long t = hits.get(v.getId());
            if (t == null || System.currentTimeMillis() - t > 8000) return;
            kills++;
            streak++;
            best = Math.max(best, streak);
            lastKillAt = System.currentTimeMillis();
            lastVictim = v.getName().getString();
            for (Consumer<Player> l : listeners) l.accept(v);
        });
    }

    private static void died() {
        if (wasDead) return;
        wasDead = true;
        deaths++;
        streak = 0;
    }

    /** Called every tick by the HUD so a respawn re-arms death counting. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.isAlive()) wasDead = false;
        if (counted.size() > 500) counted.clear();
        hits.values().removeIf(t -> System.currentTimeMillis() - t > 60_000);
    }

    @EventHandler
    private void onLeave(GameLeftEvent e) { hits.clear(); counted.clear(); streak = 0; }

    /** "Double kill" etc. for a streak, or null. */
    public static String streakName(int n) {
        return switch (n) {
            case 2 -> "Double Kill";
            case 3 -> "Triple Kill";
            case 4 -> "Quad Kill";
            case 5 -> "Rampage";
            case 7 -> "Unstoppable";
            case 10 -> "Godlike";
            case 15 -> "Legendary";
            default -> n > 15 && n % 5 == 0 ? "Beyond Legendary" : null;
        };
    }
}
