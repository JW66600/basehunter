package dev.basehunter.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.basehunter.BaseHunter;
import dev.basehunter.event.Render3DEvent;
import dev.basehunter.renderer.Pipelines;
import dev.basehunter.renderer.RenderUtils;
import dev.basehunter.renderer.Renderer3D;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.profiling.Profiler;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** World-space render hook, adapted from Meteor Client (GPL-3.0). */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private GameRenderState gameRenderState;

    @Unique private Renderer3D basehunter$renderer;
    @Unique private Renderer3D basehunter$depthRenderer;
    @Unique private final PoseStack basehunter$matrices = new PoseStack();

    @Shadow protected abstract void bobView(final CameraRenderState cameraState, final PoseStack poseStack);
    @Shadow protected abstract void bobHurt(final CameraRenderState cameraState, final PoseStack poseStack);

    @Inject(method = "renderLevel", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=hand"))
    private void basehunter$onRenderLevel(DeltaTracker deltaTracker, CallbackInfo ci, @Local(name = "projectionMatrix") Matrix4f projectionMatrix, @Local(name = "modelViewMatrix") Matrix4fc modelViewMatrix, @Local(name = "worldPartialTicks") float worldPartialTicks, @Local(name = "bobStack") PoseStack bobStack) {
        if (minecraft.player == null || minecraft.level == null) return;
        Profiler.get().push("basehunter_render");

        if (basehunter$renderer == null) basehunter$renderer = new Renderer3D(Pipelines.WORLD_COLORED_LINES, Pipelines.WORLD_COLORED);
        if (basehunter$depthRenderer == null) basehunter$depthRenderer = new Renderer3D(Pipelines.WORLD_COLORED_LINES_DEPTH, Pipelines.WORLD_COLORED_DEPTH);

        RenderSystem.getModelViewStack().pushMatrix().mul(modelViewMatrix);

        basehunter$matrices.pushPose();
        bobHurt(this.gameRenderState.levelRenderState.cameraRenderState, basehunter$matrices);
        if (minecraft.options.bobView().get()) bobView(this.gameRenderState.levelRenderState.cameraRenderState, basehunter$matrices);
        Matrix4f inverseBob = new Matrix4f(basehunter$matrices.last().pose()).invert();
        RenderSystem.getModelViewStack().mul(inverseBob);
        basehunter$matrices.popPose();

        RenderUtils.updateScreenCenter(projectionMatrix, modelViewMatrix);

        Render3DEvent event = Render3DEvent.INSTANCE;
        event.renderer = basehunter$renderer;
        event.depthRenderer = basehunter$depthRenderer;
        event.tickDelta = worldPartialTicks;

        basehunter$renderer.begin();
        basehunter$depthRenderer.begin();
        BaseHunter.EVENT_BUS.post(event);
        basehunter$renderer.render(bobStack);
        basehunter$depthRenderer.render(bobStack);

        RenderSystem.getModelViewStack().popMatrix();
        Profiler.get().pop();
    }

    /** No death roll or hurt shake while the death cam is flying. */
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void basehunter$noDeathRoll(CameraRenderState state, PoseStack pose, CallbackInfo ci) {
        if (dev.basehunter.modules.render.DeathScreens.cameraActive()) ci.cancel();
    }

    /** No hand in the Kill Effect cinematic shot. */
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void basehunter$hideHand(net.minecraft.client.renderer.state.level.CameraRenderState state, float pt, org.joml.Matrix4fc m, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (dev.basehunter.modules.render.KillEffect.hideVanillaHud() || dev.basehunter.modules.render.DeathScreens.cameraActive()) ci.cancel();
    }
}
