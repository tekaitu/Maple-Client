package dev.mapleclient.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.OptionalInt;

/** Mixes the last picture into the one on the screen: one pass over the screen and one copy back for each frame. */
public final class MotionBlur {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("maple_core", "pipeline/motion_blur"))
        .withVertexShader("core/screenquad")
        .withFragmentShader(Identifier.fromNamespaceAndPath("maple_core", "core/motion_blur"))
        .withSampler("NowSampler").withSampler("LastSampler")
        .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
        .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
        .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
        .build();

    private RenderTarget last, next;

    /** @param keep how much of the last picture stays; 0 starts anew */
    public void apply(RenderTarget screen, float keep) {
        var commands = RenderSystem.getDevice().createCommandEncoder();
        if (last == null || last.width != screen.width || last.height != screen.height) {
            close();
            last = new TextureTarget("Maple last picture", screen.width, screen.height, false);
            next = new TextureTarget("Maple motion blur", screen.width, screen.height, false);
            keep = 0;
        }
        if (keep <= 0) {
            commands.copyTextureToTexture(screen.getColorTexture(), last.getColorTexture(), 0, 0, 0, 0, 0, screen.width, screen.height);
            return;
        }
        var amount = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(), new Vector4f(1, 1, 1, keep), new Vector3f(), new Matrix4f());
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (var pass = commands.createRenderPass(() -> "Maple motion blur", next.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(PIPELINE);
            pass.setUniform("DynamicTransforms", amount);
            pass.bindTexture("NowSampler", screen.getColorTextureView(), sampler);
            pass.bindTexture("LastSampler", last.getColorTextureView(), sampler);
            pass.draw(0, 3);
        }
        commands.copyTextureToTexture(next.getColorTexture(), screen.getColorTexture(), 0, 0, 0, 0, 0, screen.width, screen.height);
        RenderTarget shown = next;
        next = last;
        last = shown;
    }

    /** Gives the memory back. */
    public void close() {
        if (last == null) return;
        last.destroyBuffers();
        next.destroyBuffers();
        last = next = null;
    }
}
