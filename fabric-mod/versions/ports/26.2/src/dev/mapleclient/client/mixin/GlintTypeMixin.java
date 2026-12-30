package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.GlintColor;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Enchantment Glint: every shine, on items, armour, in the world and in menus, gets its colour here. The game's shader skips a clear one. */
@Mixin(RenderType.class)
public abstract class GlintTypeMixin {
    @Shadow public abstract RenderPipeline pipeline();

    @Redirect(method = "writeDynamicTransforms", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/DynamicUniforms;writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
    private GpuBufferSlice maple$tintGlint(DynamicUniforms uniforms, Matrix4f view, Matrix4f texture) {
        if (pipeline() != RenderPipelines.GLINT) return uniforms.writeTransform(view, texture);
        Vector4f color = PvpHooks.glintHidden() ? new Vector4f(0, 0, 0, 0) : new Vector4f(GlintColor.tint(new Vector4f(1, 1, 1, 1)));
        return uniforms.writeTransform(view, color, new Vector3f(), texture);
    }
}
