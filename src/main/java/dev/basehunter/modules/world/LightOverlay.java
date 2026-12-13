package dev.basehunter.modules.world;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Marks blocks where hostile mobs can spawn: red = block light 0 (spawns any time),
 * yellow = only dark at night (sky light reaches it). Great for lighting up a base.
 */
public class LightOverlay extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Integer> radius = sg.add(new IntSetting.Builder().name("radius").defaultValue(16).range(4, 48).build());
    private final Setting<Integer> height = sg.add(new IntSetting.Builder().name("height").description("Blocks up and down to check.").defaultValue(6).range(2, 24).build());
    private final Setting<Boolean> nightOnly = sg.add(new BoolSetting.Builder().name("show-night-only").description("Also mark spots that are only dark at night (yellow).").defaultValue(true).build());
    private final Setting<SettingColor> danger = sg.add(new ColorSetting.Builder().name("always-color").defaultValue(new SettingColor(255, 60, 60, 220)).build());
    private final Setting<SettingColor> night = sg.add(new ColorSetting.Builder().name("night-color").defaultValue(new SettingColor(255, 210, 60, 200)).visible(nightOnly::get).build());

    private record Spot(BlockPos pos, boolean always) {}
    private List<Spot> spots = new ArrayList<>();
    private int timer;

    public LightOverlay() { super(Category.World, "light-overlay", "Marks where mobs can spawn (red always, yellow at night)."); }

    @Override public void onActivate() { timer = 0; }

    @EventHandler
    private void onTick(TickEvent.Post e) {
        if (timer-- > 0) return;
        timer = 10;
        List<Spot> out = new ArrayList<>();
        BlockPos c = mc.player.blockPosition();
        int r = radius.get(), hh = height.get();
        var blockLight = mc.level.getLightEngine().getLayerListener(LightLayer.BLOCK);
        var skyLight = mc.level.getLightEngine().getLayerListener(LightLayer.SKY);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (x * x + z * z > r * r) continue;
            for (int y = -hh; y <= hh; y++) {
                p.set(c.getX() + x, c.getY() + y, c.getZ() + z);
                BlockState st = mc.level.getBlockState(p);
                if (!st.getCollisionShape(mc.level, p).isEmpty() || !st.getFluidState().isEmpty()) continue;
                BlockPos below = p.below();
                BlockState b = mc.level.getBlockState(below);
                if (!b.isFaceSturdy(mc.level, below, Direction.UP) || b.is(net.minecraft.world.level.block.Blocks.BEDROCK) || b.is(net.minecraft.world.level.block.Blocks.GLASS)) continue;
                if (!mc.level.getBlockState(p.above()).getCollisionShape(mc.level, p.above()).isEmpty()) continue;
                if (blockLight.getLightValue(p) > 0) continue;
                boolean always = skyLight.getLightValue(p) == 0 || !mc.level.dimensionType().hasSkyLight();
                if (!always && !nightOnly.get()) continue;
                out.add(new Spot(p.immutable(), always));
            }
        }
        spots = out;
    }

    @EventHandler
    private void onRender(Render3DEvent e) {
        for (Spot s : spots) {
            var col = s.always ? danger.get() : night.get();
            double x = s.pos.getX(), y = s.pos.getY() + 0.02, z = s.pos.getZ();
            e.renderer.line(x + 0.15, y, z + 0.15, x + 0.85, y, z + 0.85, col);
            e.renderer.line(x + 0.85, y, z + 0.15, x + 0.15, y, z + 0.85, col);
        }
    }
}
