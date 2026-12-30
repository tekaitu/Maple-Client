package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.LineWidth;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HitboxesRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes: the colour, opacity and width of the game's own boxes and lines. While the module is off everything passes unchanged. */
@Mixin(EntityRenderDispatcher.class)
public abstract class HitboxLinesMixin {
    @Inject(method = "renderHitboxes", at = @At("HEAD"), require = 0)
    private void maple$ownLines(PoseStack pose, EntityRenderState state, HitboxesRenderState boxes, MultiBufferSource buffers, CallbackInfo ci) {
        if (PvpHooks.hitboxesStyled() && buffers instanceof MultiBufferSource.BufferSource source) LineWidth.begin(source);
    }

    @Inject(method = "renderHitboxes", at = @At("TAIL"), require = 0)
    private void maple$drawLines(PoseStack pose, EntityRenderState state, HitboxesRenderState boxes, MultiBufferSource buffers, CallbackInfo ci) {
        if (PvpHooks.hitboxesStyled() && buffers instanceof MultiBufferSource.BufferSource source) LineWidth.end(source, PvpHooks.hitboxLineWidth());
    }

    @Redirect(method = "renderHitbox", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ShapeRenderer;renderLineBox(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;DDDDDDFFFF)V"), require = 0)
    private static void maple$box(PoseStack pose, VertexConsumer out, double x0, double y0, double z0, double x1, double y1, double z1,
                                  float red, float green, float blue, float alpha) {
        int argb = PvpHooks.hitboxBox(net.minecraft.util.ARGB.colorFromFloat(alpha, red, green, blue));
        if (argb != 0) ShapeRenderer.renderLineBox(pose, out, x0, y0, z0, x1, y1, z1, (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
    }

    @Redirect(method = "renderHitboxesAndViewVector", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ShapeRenderer;renderVector(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Vector3f;Lnet/minecraft/world/phys/Vec3;I)V"), require = 0)
    private static void maple$look(PoseStack pose, VertexConsumer out, Vector3f from, Vec3 way, int color) {
        int argb = PvpHooks.hitboxLine(color);
        if (argb != 0) ShapeRenderer.renderVector(pose, out, from, way, argb);
    }
}
