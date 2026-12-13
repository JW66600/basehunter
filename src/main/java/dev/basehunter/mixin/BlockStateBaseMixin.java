package dev.basehunter.mixin;

import dev.basehunter.modules.render.Xray;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Xray: hidden blocks don't render and don't hide their neighbours' faces (vanilla and Sodium both check these). */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
    @Shadow public abstract Block getBlock();

    @Inject(method = "getRenderShape", at = @At("HEAD"), cancellable = true)
    private void basehunter$renderShape(CallbackInfoReturnable<RenderShape> cir) {
        if (Xray.enabled && Xray.hidden(getBlock())) cir.setReturnValue(RenderShape.INVISIBLE);
    }

    @Inject(method = "getFaceOcclusionShape", at = @At("HEAD"), cancellable = true)
    private void basehunter$faceOcclusion(Direction dir, CallbackInfoReturnable<VoxelShape> cir) {
        if (Xray.enabled && Xray.hidden(getBlock()) && Xray.occlusionSafe()) cir.setReturnValue(Shapes.empty());
    }

    @Inject(method = "canOcclude", at = @At("HEAD"), cancellable = true)
    private void basehunter$canOcclude(CallbackInfoReturnable<Boolean> cir) {
        if (Xray.enabled && Xray.hidden(getBlock()) && Xray.occlusionSafe()) cir.setReturnValue(false);
    }

    @Inject(method = "isSolidRender", at = @At("HEAD"), cancellable = true)
    private void basehunter$solidRender(CallbackInfoReturnable<Boolean> cir) {
        if (Xray.enabled && Xray.hidden(getBlock()) && Xray.occlusionSafe()) cir.setReturnValue(false);
    }

    @Inject(method = "getShadeBrightness", at = @At("HEAD"), cancellable = true)
    private void basehunter$shade(BlockGetter level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (Xray.enabled) cir.setReturnValue(1f);
    }
}
