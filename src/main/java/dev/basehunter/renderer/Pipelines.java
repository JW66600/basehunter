package dev.basehunter.renderer;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.basehunter.BaseHunter;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import org.apache.commons.io.IOUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Render pipelines for world-space lines and quads. Adapted from Meteor Client (GPL-3.0). */
public final class Pipelines {
    private static final List<RenderPipeline> PIPELINES = new ArrayList<>();

    private static final BindGroupLayout MESH_BIND_GROUP = BindGroupLayout.builder()
        .withUniform("MeshData", UniformType.UNIFORM_BUFFER)
        .build();

    private static final RenderPipeline.Snippet MESH_UNIFORMS = RenderPipeline.builder()
        .withBindGroupLayout(MESH_BIND_GROUP)
        .buildSnippet();

    public static final RenderPipeline WORLD_COLORED = add(false, PrimitiveTopology.TRIANGLES, "world_colored");
    public static final RenderPipeline WORLD_COLORED_LINES = add(false, PrimitiveTopology.DEBUG_LINES, "world_colored_lines");
    public static final RenderPipeline WORLD_COLORED_DEPTH = add(true, PrimitiveTopology.TRIANGLES, "world_colored_depth");
    public static final RenderPipeline WORLD_COLORED_LINES_DEPTH = add(true, PrimitiveTopology.DEBUG_LINES, "world_colored_lines_depth");

    private static RenderPipeline add(boolean depth, PrimitiveTopology topology, String name) {
        RenderPipeline pipeline = RenderPipeline.builder(MESH_UNIFORMS)
            .withLocation(BaseHunter.id("pipeline/" + name))
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR).withPrimitiveTopology(topology)
            .withVertexShader(BaseHunter.id("shaders/pos_color.vert"))
            .withFragmentShader(BaseHunter.id("shaders/pos_color.frag"))
            .withDepthStencilState(depth ? new DepthStencilState(DepthStencilState.DEFAULT.depthTest(), false) : new DepthStencilState(CompareOp.ALWAYS_PASS, false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withCull(false)
            .build();
        PIPELINES.add(pipeline);
        return pipeline;
    }

    public static void precompile() {
        GpuDevice device = RenderSystem.getDevice();
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        for (RenderPipeline pipeline : PIPELINES) {
            device.precompilePipeline(pipeline, (identifier, _) -> {
                var resource = resources.getResource(identifier).get();
                try (var in = resource.open()) {
                    return IOUtils.toString(in, StandardCharsets.UTF_8);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    private Pipelines() {}
}
