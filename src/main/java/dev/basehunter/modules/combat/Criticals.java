package dev.basehunter.modules.combat;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.LivingEntity;

public class Criticals extends Module {
    public enum Mode { Packet, MiniJump }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>().name("mode").description("Packet: tiny fake hop sent right before the hit. MiniJump: a real small jump (more legit).").defaultValue(Mode.Packet).build());
    private final Setting<Boolean> onlyLiving = sgGeneral.add(new BoolSetting.Builder().name("only-living").description("Skip crystals, boats, item frames...").defaultValue(true).build());

    public Criticals() {
        super(Category.Combat, "criticals", "Makes your hits critical hits.");
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (!(event.packet instanceof ServerboundAttackPacket atk) || mc.player == null) return;
        var p = mc.player;
        if (!p.onGround() || p.isInWater() || p.isInLava() || p.onClimbable()) return;
        if (onlyLiving.get() && !(mc.level.getEntity(atk.entityId()) instanceof LivingEntity)) return;
        if (mode.get() == Mode.MiniJump) {
            p.jumpFromGround();
            var v = p.getDeltaMovement();
            p.setDeltaMovement(v.x, 0.25, v.z);
            return;
        }
        var conn = mc.getConnection();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        conn.send(new ServerboundMovePlayerPacket.Pos(x, y + 0.0625, z, false, p.horizontalCollision));
        conn.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, p.horizontalCollision));
    }
}
