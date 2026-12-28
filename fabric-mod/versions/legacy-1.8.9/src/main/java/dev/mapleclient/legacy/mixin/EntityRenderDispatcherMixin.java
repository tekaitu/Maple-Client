package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes: the game's own F3+B display, switched on and drawn with the chosen look. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Shadow private boolean renderHitboxes;

    @Redirect(method = "method_6913(Lnet/minecraft/entity/Entity;DDDFFZ)Z", at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/entity/EntityRenderDispatcher;renderHitboxes:Z"))
    private boolean maple$show(EntityRenderDispatcher dispatcher) { return renderHitboxes || LegacyMods.hitboxesOn(); }

    @Inject(method = "renderHitbox(Lnet/minecraft/entity/Entity;DDDFF)V", at = @At("HEAD"), cancellable = true)
    private void maple$draw(Entity entity, double x, double y, double z, float yaw, float tickDelta, CallbackInfo ci) {
        if (!LegacyMods.hitboxesOn()) return;
        LegacyMods.drawHitbox(entity, x, y, z, tickDelta);
        ci.cancel();
    }
}
