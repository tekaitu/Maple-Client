package dev.mapleclient.client.mixin;

import dev.mapleclient.client.glyph.Nametags;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Puts the mark of a Maple player before the name above their head, also where a server shows that name on an armor stand. The name tag
 * text comes from this method and the renderer lays it out as usual. Only the returned text changes.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "getNameTag", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$prefixVerified(Entity entity, CallbackInfoReturnable<Component> cir) {
        cir.setReturnValue(Nametags.decorate(cir.getReturnValue(), entity));
    }
}
