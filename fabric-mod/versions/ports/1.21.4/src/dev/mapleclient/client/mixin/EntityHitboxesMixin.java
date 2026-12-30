package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes: which kinds of entity get a box from the game. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityHitboxesMixin {
    @Inject(method = "renderHitbox", at = @At("HEAD"), cancellable = true, require = 0)
    private static void maple$skipHiddenKinds(PoseStack pose, VertexConsumer out, Entity entity, float partialTick, float red, float green, float blue, CallbackInfo ci) {
        if (PvpHooks.hitboxHidden(entity)) ci.cancel();
    }
}
