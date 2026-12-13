package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.FindStore;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Marks where players logged out. People often log out at or near their base. */
public class LogoutSpots extends Module {
    private record Spot(String name, AABB box, long time) {}

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> chat = sgGeneral.add(new BoolSetting.Builder().name("chat-alert").defaultValue(true).build());
    private final Setting<Boolean> log = sgGeneral.add(new BoolSetting.Builder().name("log-to-file").description("Appends to logouts.csv in the server's Base Hunter folder.").defaultValue(true).build());
    private final Setting<Integer> keepMinutes = sgGeneral.add(new IntSetting.Builder().name("keep-minutes").defaultValue(30).range(1, 600).build());
    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 220)).build());

    private final Map<UUID, Spot> lastSeen = new ConcurrentHashMap<>();
    private final List<Spot> spots = new ArrayList<>();

    public LogoutSpots() {
        super(Category.Render, "logout-spots", "Shows where players disconnected.");
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) { lastSeen.clear(); spots.clear(); }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        lastSeen.clear();
        for (Player p : mc.level.players()) if (p != mc.player && !dev.basehunter.util.FakeEntities.is(p)) lastSeen.put(p.getUUID(), new Spot(p.getName().getString(), p.getBoundingBox(), 0));
        long cutoff = System.currentTimeMillis() - keepMinutes.get() * 60_000L;
        synchronized (spots) { spots.removeIf(s -> s.time() < cutoff); }
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundPlayerInfoRemovePacket pkt)) return;
        for (UUID id : pkt.profileIds()) {
            Spot s = lastSeen.get(id);
            if (s == null) continue;
            Spot spot = new Spot(s.name(), s.box(), System.currentTimeMillis());
            synchronized (spots) { spots.add(spot); }
            int x = (int) s.box().getCenter().x, y = (int) s.box().minY, z = (int) s.box().getCenter().z;
            if (chat.get()) warning("(highlight)%s(default) logged out at (highlight)%d, %d, %d", s.name(), x, y, z);
            if (log.get()) FindStore.appendLine("logouts.csv", "time,name,x,y,z", FindStore.now() + "," + FindStore.csv(s.name()) + "," + x + "," + y + "," + z);
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        synchronized (spots) {
            for (Spot s : spots) {
                AABB b = s.box();
                event.renderer.boxLines(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, color.get(), 0);
            }
        }
    }

    @Override
    public String getInfoString() { synchronized (spots) { return String.valueOf(spots.size()); } }
}
