package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Breaks blocks around you automatically. */
public class Nuker extends Module {
    public enum Mode { All, Flatten, Whitelist }
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Mode> mode = sg.add(new EnumSetting.Builder<Mode>().name("mode")
        .description("Flatten: only blocks at your feet or higher. Whitelist: only the blocks listed below.").defaultValue(Mode.Flatten).build());
    private final Setting<List<Block>> whitelist = sg.add(new BlockListSetting.Builder().name("whitelist").visible(() -> mode.get() == Mode.Whitelist).build());
    private final Setting<Double> range = sg.add(new DoubleSetting.Builder().name("range").defaultValue(4.5).range(1, 6).build());
    private final Setting<Boolean> instantOnly = sg.add(new BoolSetting.Builder().name("instant-only")
        .description("Only break blocks that break in one hit (grass, flowers, crops, or anything in creative). Lets it break several per tick.").defaultValue(false).build());
    private final Setting<Integer> perTick = sg.add(new IntSetting.Builder().name("instant-per-tick").defaultValue(4).range(1, 20).visible(instantOnly::get).build());
    private final Setting<Boolean> render = sg.add(new BoolSetting.Builder().name("render").defaultValue(true).build());
    private final Setting<SettingColor> color = sg.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(255, 255, 255, 160)).visible(render::get).build());

    private BlockPos target;

    public Nuker() {
        super(Category.Player, "nuker", "Breaks blocks around you.");
    }

    @Override
    public void onDeactivate() { target = null; }

    private boolean valid(BlockPos pos) {
        BlockState s = mc.level.getBlockState(pos);
        if (s.isAir() || !s.getFluidState().isEmpty() || s.getDestroySpeed(mc.level, pos) < 0) return false;
        if (mc.player.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) > range.get() * range.get()) return false;
        if (mode.get() == Mode.Flatten && pos.getY() < mc.player.getBlockY()) return false;
        if (mode.get() == Mode.Whitelist && !whitelist.get().contains(s.getBlock())) return false;
        if (instantOnly.get() && !mc.player.isCreative() && s.getDestroyProgress(mc.player, mc.level, pos) < 1f) return false;
        return true;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (instantOnly.get()) {
            int done = 0;
            for (BlockPos pos : nearby()) {
                if (!valid(pos)) continue;
                mc.gameMode.startDestroyBlock(pos, Direction.UP);
                mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                if (++done >= perTick.get()) break;
            }
            return;
        }
        if (target == null || !valid(target)) {
            target = null;
            for (BlockPos pos : nearby()) if (valid(pos)) { target = pos; break; }
        }
        if (target == null) return;
        mc.gameMode.continueDestroyBlock(target, Direction.UP);
        mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    /** Positions in range, nearest first. */
    private List<BlockPos> nearby() {
        int r = (int) Math.ceil(range.get());
        BlockPos c = mc.player.blockPosition();
        java.util.ArrayList<BlockPos> list = new java.util.ArrayList<>();
        for (int x = -r; x <= r; x++) for (int y = -r; y <= r + 1; y++) for (int z = -r; z <= r; z++) list.add(c.offset(x, y, z));
        var eye = mc.player.getEyePosition();
        list.sort(java.util.Comparator.comparingDouble(p -> eye.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(p))));
        return list;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || target == null) return;
        var c = color.get();
        event.renderer.box(target, new dev.basehunter.util.Color(c.r, c.g, c.b, Math.min(c.a, 40)), c, ShapeMode.Both, 0);
    }
}
