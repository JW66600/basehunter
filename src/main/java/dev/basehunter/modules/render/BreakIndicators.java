package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.mixin.MultiPlayerGameModeAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import dev.basehunter.util.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Shows how far along blocks being mined are, yours and other players' (handy for spotting someone breaking your surround). */
public class BreakIndicators extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> own = sg.add(new BoolSetting.Builder().name("own").description("Also show the block you're mining.").defaultValue(true).build());
    private final Setting<ShapeMode> shape = sg.add(new EnumSetting.Builder<ShapeMode>().name("shape").defaultValue(ShapeMode.Both).build());
    private final Setting<SettingColor> start = sg.add(new ColorSetting.Builder().name("start-color").defaultValue(new SettingColor(60, 255, 90, 255)).build());
    private final Setting<SettingColor> end = sg.add(new ColorSetting.Builder().name("end-color").defaultValue(new SettingColor(255, 50, 50, 255)).build());

    private record Break(BlockPos pos, int stage, long at) {}
    private final Map<Integer, Break> breaks = new ConcurrentHashMap<>();

    public BreakIndicators() {
        super(Category.Render, "break-indicators", "Shows mining progress on blocks other players (and you) are breaking.");
    }

    @Override
    public void onDeactivate() { breaks.clear(); }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundBlockDestructionPacket p)) return;
        if (p.getProgress() < 0 || p.getProgress() > 9) breaks.remove(p.getId());
        else breaks.put(p.getId(), new Break(p.getPos(), p.getProgress(), System.currentTimeMillis()));
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null) return;
        long now = System.currentTimeMillis();
        breaks.values().removeIf(b -> now - b.at() > 20_000 || mc.level.getBlockState(b.pos()).isAir());
        for (Break b : breaks.values()) draw(event, b.pos(), (b.stage() + 1) / 10.0);
        if (own.get() && mc.gameMode != null && mc.gameMode.isDestroying()) {
            MultiPlayerGameModeAccessor a = (MultiPlayerGameModeAccessor) mc.gameMode;
            if (a.basehunter$getDestroyBlockPos() != null) draw(event, a.basehunter$getDestroyBlockPos(), Math.min(1, a.basehunter$getDestroyProgress()));
        }
    }

    private void draw(Render3DEvent event, BlockPos pos, double progress) {
        double s = 0.5 * progress;
        AABB box = new AABB(pos.getX() + 0.5 - s, pos.getY() + 0.5 - s, pos.getZ() + 0.5 - s, pos.getX() + 0.5 + s, pos.getY() + 0.5 + s, pos.getZ() + 0.5 + s);
        SettingColor a = start.get(), b = end.get();
        Color line = new Color(lerp(a.r, b.r, progress), lerp(a.g, b.g, progress), lerp(a.b, b.b, progress), lerp(a.a, b.a, progress));
        Color side = new Color(line.r, line.g, line.b, Math.min(line.a, 50));
        event.renderer.box(box, side, line, shape.get(), 0);
    }

    private static int lerp(int a, int b, double t) { return (int) Math.round(a + (b - a) * t); }
}
