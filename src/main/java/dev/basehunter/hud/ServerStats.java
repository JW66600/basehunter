package dev.basehunter.hud;

import dev.basehunter.BaseHunter;
import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;

/** Server TPS (from the 1-second time packets) and time since the last packet (lag detector). Always on. */
public final class ServerStats {
    public static final ServerStats INSTANCE = new ServerStats();
    private static final float[] samples = new float[20];
    private static int sampleIdx, sampleCount;
    private static long lastTimePacket = -1;
    public static volatile long lastPacket = System.currentTimeMillis();

    private ServerStats() {}

    public static void init() { BaseHunter.EVENT_BUS.subscribe(INSTANCE); }

    @EventHandler
    private void onPacket(PacketEvent.Receive e) {
        long now = System.currentTimeMillis();
        lastPacket = now;
        if (!(e.packet instanceof ClientboundSetTimePacket)) return;
        if (lastTimePacket > 0) {
            float secs = (now - lastTimePacket) / 1000f;
            float tps = Math.max(0, Math.min(20, 20f / Math.max(secs, 0.05f)));
            synchronized (samples) {
                samples[sampleIdx] = tps;
                sampleIdx = (sampleIdx + 1) % samples.length;
                sampleCount = Math.min(samples.length, sampleCount + 1);
            }
        }
        lastTimePacket = now;
    }

    @EventHandler
    private void onLeave(GameLeftEvent e) {
        synchronized (samples) { sampleCount = 0; sampleIdx = 0; }
        lastTimePacket = -1;
    }

    public static float tps() {
        synchronized (samples) {
            if (sampleCount == 0) return 20f;
            float sum = 0;
            for (int i = 0; i < sampleCount; i++) sum += samples[i];
            return sum / sampleCount;
        }
    }

    /** Seconds since any packet arrived. */
    public static float sinceLastPacket() { return (System.currentTimeMillis() - lastPacket) / 1000f; }
}
