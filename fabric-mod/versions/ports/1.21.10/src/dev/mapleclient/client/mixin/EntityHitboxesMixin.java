package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes: which kinds of entity get a box from the game. */
@Mixin(EntityRenderer.class)
public abstract class EntityHitboxesMixin {
    @Inject(method = "extractHitboxes(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$skipHiddenKinds(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        if (!PvpHooks.hitboxHidden(entity)) return;
        state.hitboxesRenderState = null;
        state.serverHitboxesRenderState = null;
        ci.cancel();
    }
}
