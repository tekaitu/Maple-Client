package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.MeshData;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.GlintColor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enchantment Glint: every shine, on items, armour, in the world and in menus, is drawn here. */
@Mixin(RenderType.class)
public abstract class RenderTypeMixin {
    @Shadow public abstract RenderPipeline pipeline();

    @Inject(method = "draw", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$hideGlint(MeshData mesh, CallbackInfo ci) {
        if (pipeline() == RenderPipelines.GLINT && PvpHooks.glintHidden()) {
            mesh.close();
            ci.cancel();
        }
    }

    @ModifyArg(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DynamicUniforms;writeTransform(Lorg/joml/Matrix4fc;Lorg/joml/Vector4fc;Lorg/joml/Vector3fc;Lorg/joml/Matrix4fc;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"),
        index = 1, require = 0)
    private Vector4fc maple$tintGlint(Vector4fc color) { return pipeline() == RenderPipelines.GLINT ? GlintColor.tint(color) : color; }
}
