package sceptre.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.resource.RenderTargetDescriptor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;

public final class FocusBlur {
    // Keep the first frame clear even when the use tick has a fractional part.
    private static final double CLEAR_FRACTION = 0.05;
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("sceptre", "pipeline/focus_blur"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("sceptre", "post/focus_blur"))
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withBindGroupLayout(BindGroupLayout.builder().withUniform("Focus", UniformType.UNIFORM_BUFFER).build())
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();

    private FocusBlur() {}

    public static void render(LevelRenderState level, RenderTarget main, GraphicsResourceAllocator pool) {
        var frame = level.getData(FocusHud.FRAME);
        if (frame == null || !level.cameraRenderState.isFirstPerson || level.cameraRenderState.isPanoramicMode) return;
        var skill = frame.skill();
        double progress = (skill.maximum() - frame.radius()) / (skill.maximum() - skill.minimum());
        if (progress <= CLEAR_FRACTION) return;
        double t = (progress - CLEAR_FRACTION) / (1 - CLEAR_FRACTION);
        float strength = (float) (t * t * (3 - 2 * t));

        var pipeline = RenderSystem.getCompiledPipelineNullable(PIPELINE);
        if (pipeline == null) return;
        var descriptor = new RenderTargetDescriptor(main.width, main.height,
                new RenderTargetDescriptor.TextureProperties(null, GpuFormat.RGBA8_UNORM), null);
        var swap = pool.acquire(descriptor);
        try {
            blur(pipeline, main, swap, frame, strength, 1, 0);
            blur(pipeline, swap, main, frame, strength, 0, 1);
        } finally {
            pool.release(descriptor, swap);
        }
    }

    private static void blur(CompiledRenderPipeline pipeline, RenderTarget source, RenderTarget target,
                             FocusHud.Frame frame, float strength, float dx, float dy) {
        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        try (var stack = MemoryStack.stackPush()) {
            var data = stack.malloc(32);
            // The HUD counts down from the top. Render target UVs count up from the bottom.
            var axis = frame.axis();
            data.putFloat((float) axis.x).putFloat((float) -axis.y).putFloat((float) axis.z)
                    .putFloat((float) Math.toRadians(frame.radius()));
            data.putFloat((float) frame.focalPerHeight()).putFloat(strength).putFloat(dx).putFloat(dy).flip();
            var uniform = encoder.transientMemory().uploadGpu(data,
                    device.getDeviceInfo().limits().minUniformOffsetAlignment(), GpuBuffer.USAGE_UNIFORM);
            try (var pass = encoder.createRenderPass(() -> "Sceptre focus blur", target.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(pipeline);
                pass.setUniform("Focus", uniform);
                pass.setUniform("InSampler", source.getColorTextureView(),
                        RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.draw(3, 1, 0, 0);
            }
        }
    }
}
