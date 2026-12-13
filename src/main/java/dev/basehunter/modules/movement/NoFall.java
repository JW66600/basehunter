package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.mixin.ServerboundMovePlayerPacketAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

public class NoFall extends Module {
    public enum Mode { Always, BeforeLanding }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>().name("mode")
        .description("Always: claim on-ground on every packet while falling. BeforeLanding: only on the last packets before you hit the ground (fewer flags).").defaultValue(Mode.Always).build());
    private final Setting<Double> minFall = sgGeneral.add(new DoubleSetting.Builder().name("min-fall-distance").description("Only kicks in after falling this far.").defaultValue(2.5).min(1).sliderMax(10).build());
    private final Setting<Boolean> pauseElytra = sgGeneral.add(new BoolSetting.Builder().name("pause-while-flying").defaultValue(true).build());

    public NoFall() {
        super(Category.Movement, "no-fall", "Tells the server you're on the ground so you don't take fall damage.");
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        var p = mc.player;
        if (p == null || (pauseElytra.get() && p.isFallFlying()) || p.getAbilities().flying) return;
        if (!(event.packet instanceof ServerboundMovePlayerPacket) || p.fallDistance <= minFall.get()) return;
        if (mode.get() == Mode.BeforeLanding) {
            var below = p.getBoundingBox().move(0, Math.min(-1.5, p.getDeltaMovement().y * 2), 0);
            if (mc.level.noCollision(p, below)) return;
        }
        ((ServerboundMovePlayerPacketAccessor) event.packet).basehunter$setOnGround(true);
    }
}
