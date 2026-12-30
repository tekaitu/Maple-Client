package dev.mapleclient.client.mixin;

import dev.mapleclient.client.glyph.Nametags;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * Puts the mark of a Maple player before the name above their head, also where a server shows that name on an armor stand, and moves your own
 * nametag above the server's when both are shown. Nick Hider: hides the own name there.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    /** Everything that is alive has a method of its own for this, see {@link LivingNametagMixin}. */
    @ModifyArgs(method = "renderName", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;renderNameTag(Lnet/minecraft/world/entity/Entity;Ljava/lang/String;DDDI)V"))
    private void maple$nametag(Args args) {
        Entity entity = args.get(0);
        args.set(1, Nametags.decorate(entity.getDisplayName(), entity).getColoredString());
    }
}
