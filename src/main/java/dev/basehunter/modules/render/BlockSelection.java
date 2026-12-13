package dev.basehunter.modules.render;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.renderer.ShapeMode;
import dev.basehunter.settings.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Custom outline on the block you're looking at. */
public class BlockSelection extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<ShapeMode> shape = sg.add(new EnumSetting.Builder<ShapeMode>().name("shape").defaultValue(ShapeMode.Both).build());
    private final Setting<Boolean> fullBlock = sg.add(new BoolSetting.Builder().name("full-block").description("Always draw a full cube instead of the block's real shape.").defaultValue(false).build());
    private final Setting<SettingColor> side = sg.add(new ColorSetting.Builder().name("side-color").defaultValue(new SettingColor(255, 255, 255, 25)).build());
    private final Setting<SettingColor> line = sg.add(new ColorSetting.Builder().name("line-color").defaultValue(new SettingColor(255, 255, 255, 200)).build());

    public BlockSelection() {
        super(Category.Render, "block-selection", "Custom outline and fill on the block you're looking at.");
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        var state = mc.level.getBlockState(pos);
        if (state.isAir()) return;
        if (fullBlock.get()) { event.renderer.box(pos, side.get(), line.get(), shape.get(), 0); return; }
        VoxelShape vs = state.getShape(mc.level, pos);
        if (vs.isEmpty()) { event.renderer.box(pos, side.get(), line.get(), shape.get(), 0); return; }
        for (AABB b : vs.toAabbs()) event.renderer.box(b.move(pos), side.get(), line.get(), shape.get(), 0);
    }
}
