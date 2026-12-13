package dev.basehunter.event;

import net.minecraft.network.protocol.Packet;

public final class PacketEvent {
    private PacketEvent() {}

    /** When true, outgoing packets skip the Send event (used to flush packets held by Blink). */
    public static boolean bypass;

    public abstract static class Base {
        public Packet<?> packet;
        private boolean cancelled;

        Base(Packet<?> packet) { this.packet = packet; }

        public void cancel() { cancelled = true; }
        public void setCancelled(boolean c) { cancelled = c; }
        public boolean isCancelled() { return cancelled; }
    }

    /** Fired on the network thread. */
    public static final class Receive extends Base {
        public Receive(Packet<?> packet) { super(packet); }
    }

    public static final class Send extends Base {
        public Send(Packet<?> packet) { super(packet); }
    }
}
