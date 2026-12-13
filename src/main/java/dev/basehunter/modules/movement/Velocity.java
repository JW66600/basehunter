package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public class Velocity extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Boolean> hits = sgGeneral.add(new BoolSetting.Builder().name("hits").description("Knockback from attacks, arrows, etc.").defaultValue(true).build());
    private final Setting<Boolean> explosions = sgGeneral.add(new BoolSetting.Builder().name("explosions").defaultValue(true).build());
    private final Setting<Integer> horizontal = sgGeneral.add(new IntSetting.Builder().name("horizontal-percent").description("How much sideways knockback you still take. 0 = none. Small non-zero values look more legit.").defaultValue(0).range(0, 100).build());
    private final Setting<Integer> vertical = sgGeneral.add(new IntSetting.Builder().name("vertical-percent").defaultValue(0).range(0, 100).build());
    private final Setting<Integer> chance = sgGeneral.add(new IntSetting.Builder().name("chance").description("Percent of hits that get reduced. Under 100 makes it look less consistent.").defaultValue(100).range(1, 100).build());
    private final Setting<Boolean> onlyGround = sgGeneral.add(new BoolSetting.Builder().name("only-on-ground").description("Only reduce knockback while standing on the ground.").defaultValue(false).build());
    private final Setting<Boolean> pauseInLiquid = sgGeneral.add(new BoolSetting.Builder().name("pause-in-water-lava").defaultValue(true).build());

    public Velocity() {
        super(Category.Movement, "velocity", "Reduces or cancels knockback from hits and explosions.");
    }

    private boolean shouldApply() {
        var p = mc.player;
        if (onlyGround.get() && !p.onGround()) return false;
        if (pauseInLiquid.get() && (p.isInWater() || p.isInLava())) return false;
        return Math.random() * 100 < chance.get();
    }

    private Vec3 scale(Vec3 v) {
        double h = horizontal.get() / 100.0, y = vertical.get() / 100.0;
        return new Vec3(v.x * h, v.y * y, v.z * h);
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (mc.player == null) return;
        if (hits.get() && event.packet instanceof ClientboundSetEntityMotionPacket p && p.id() == mc.player.getId()) {
            if (!shouldApply()) return;
            event.cancel();
            if (horizontal.get() > 0 || vertical.get() > 0) {
                Vec3 v = scale(p.movement());
                mc.execute(() -> { if (mc.player != null) mc.player.setDeltaMovement(v); });
            }
        } else if (explosions.get() && event.packet instanceof ClientboundExplodePacket p && p.playerKnockback().isPresent()) {
            if (!shouldApply()) return;
            event.cancel();
            Optional<Vec3> kb = (horizontal.get() > 0 || vertical.get() > 0) ? Optional.of(scale(p.playerKnockback().get())) : Optional.empty();
            ClientboundExplodePacket reduced = new ClientboundExplodePacket(p.center(), p.radius(), p.blockCount(), kb,
                p.explosionParticle(), p.explosionSound(), p.blockParticles());
            var conn = mc.getConnection();
            if (conn != null) mc.execute(() -> reduced.handle(conn));
        }
    }

    @Override
    public String getInfoString() { return "H" + horizontal.get() + "% V" + vertical.get() + "%"; }
}
