package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.GameLeftEvent;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/** Holds your movement packets: to the server you stand still, then you "teleport" when it turns off. */
public class Blink extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> maxPackets = sgGeneral.add(new IntSetting.Builder().name("auto-release-after").description("Turn off automatically after holding this many packets (0 = never).").defaultValue(200).range(0, 2000).build());
    private final Setting<Boolean> showStart = sgGeneral.add(new BoolSetting.Builder().name("show-start-position").defaultValue(true).build());
    private final Setting<SettingColor> color = sgGeneral.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 200)).build());

    private final List<Packet<?>> held = new ArrayList<>();
    private AABB start;

    public Blink() {
        super(Category.Movement, "blink", "Freezes you on the server, then moves you all at once when turned off.");
    }

    @Override
    public void onActivate() {
        held.clear();
        start = mc.player != null ? mc.player.getBoundingBox() : null;
    }

    @Override
    public void onDeactivate() {
        var conn = mc.getConnection();
        if (conn != null) {
            PacketEvent.bypass = true;
            try { for (Packet<?> p : held) conn.send(p); } finally { PacketEvent.bypass = false; }
        }
        held.clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) { held.clear(); if (isActive()) toggle(); }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (event.packet instanceof ServerboundMovePlayerPacket) {
            held.add(event.packet);
            event.cancel();
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (maxPackets.get() > 0 && held.size() >= maxPackets.get()) toggle();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (showStart.get() && start != null) event.renderer.boxLines(start.minX, start.minY, start.minZ, start.maxX, start.maxY, start.maxZ, color.get(), 0);
    }

    @Override
    public String getInfoString() { return String.valueOf(held.size()); }
}
