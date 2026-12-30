package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.mapleclient.client.compat.RenderType;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes: the colour, opacity and width of the game's own boxes and lines. While the module is off everything passes unchanged. */
@Mixin(EntityRenderDispatcher.class)
public abstract class HitboxLinesMixin {
    @Inject(method = "renderHitbox", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;disableBlend()V", ordinal = 0, shift = At.Shift.AFTER), require = 0)
    private void maple$ownLines(Entity entity, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
        if (!PvpHooks.hitboxesStyled()) return;
        GlStateManager.lineWidth(PvpHooks.hitboxLineWidth());
        GlStateManager.enableBlend();
        RenderType.usualBlend();
    }

    @Inject(method = "renderHitbox", at = @At("TAIL"), require = 0)
    private void maple$usualLines(Entity entity, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
        if (PvpHooks.hitboxesStyled()) GlStateManager.lineWidth(1);
    }

    @Redirect(method = "renderHitbox", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLineBox(DDDDDDFFFF)V"), require = 0)
    private void maple$box(double x0, double y0, double z0, double x1, double y1, double z1, float red, float green, float blue, float alpha) {
        int argb = PvpHooks.hitboxBox((int) (alpha * 255) << 24 | (int) (red * 255) << 16 | (int) (green * 255) << 8 | (int) (blue * 255));
        if (argb != 0) LevelRenderer.renderLineBox(x0, y0, z0, x1, y1, z1, (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
    }

    /** The line of sight; its two ends are written here one by one. */
    @Redirect(method = "renderHitbox", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/BufferBuilder;color(IIII)Lcom/mojang/blaze3d/vertex/BufferBuilder;"), require = 0)
    private BufferBuilder maple$look(BufferBuilder out, int red, int green, int blue, int alpha) {
        int argb = PvpHooks.hitboxLine(alpha << 24 | red << 16 | green << 8 | blue);
        return out.color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24);
    }
}
