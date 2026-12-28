package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.CameraView;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.AbstractArrowEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hitboxes: the game's own F3+B display, switched on and drawn with the chosen look. Perspective: names face the camera.
 * Less Clutter: arrows that have landed are left out. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Shadow private boolean renderHitboxes;

    @Inject(method = "updateCamera(Lnet/minecraft/world/World;Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/Entity;Lnet/minecraft/client/option/GameOptions;F)V", at = @At("HEAD"))
    private void maple$beginCamera(World world, TextRenderer text, Entity camera, Entity target, GameOptions options, float tickDelta, CallbackInfo ci) { LegacyMods.beginCamera(); }

    @Inject(method = "updateCamera(Lnet/minecraft/world/World;Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/Entity;Lnet/minecraft/client/option/GameOptions;F)V", at = @At("RETURN"))
    private void maple$endCamera(World world, TextRenderer text, Entity camera, Entity target, GameOptions options, float tickDelta, CallbackInfo ci) { LegacyMods.endCamera(); }

    @Redirect(method = "method_6913(Lnet/minecraft/entity/Entity;DDDFFZ)Z", at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/entity/EntityRenderDispatcher;renderHitboxes:Z"))
    private boolean maple$show(EntityRenderDispatcher dispatcher) { return renderHitboxes || LegacyMods.hitboxesOn(); }

    @Inject(method = "shouldRender(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/CameraView;DDD)Z", at = @At("HEAD"), cancellable = true)
    private void maple$hideLandedArrows(Entity entity, CameraView view, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof AbstractArrowEntity && LegacyMods.hidesLandedArrows() && ((AbstractArrowEntityAccessor) entity).maple$landed()) cir.setReturnValue(false);
    }

    @Inject(method = "renderHitbox(Lnet/minecraft/entity/Entity;DDDFF)V", at = @At("HEAD"), cancellable = true)
    private void maple$draw(Entity entity, double x, double y, double z, float yaw, float tickDelta, CallbackInfo ci) {
        if (!LegacyMods.hitboxesOn()) return;
        LegacyMods.drawHitbox(entity, x, y, z, tickDelta);
        ci.cancel();
    }
}
