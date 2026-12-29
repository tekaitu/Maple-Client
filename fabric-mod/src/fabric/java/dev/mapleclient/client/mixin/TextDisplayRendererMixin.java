package dev.mapleclient.client.mixin;

import dev.mapleclient.client.glyph.Nametags;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.state.TextDisplayEntityRenderState;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts Maple's mark on a floating text that a server uses as the nametag of a Maple player. The server's text stays as it is. */
@Mixin(DisplayRenderer.TextDisplayRenderer.class)
public abstract class TextDisplayRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Display$TextDisplay;Lnet/minecraft/client/renderer/entity/state/TextDisplayEntityRenderState;F)V",
        at = @At("TAIL"), require = 0)
    private void maple$mark(Display.TextDisplay display, TextDisplayEntityRenderState state, float partialTick, CallbackInfo ci) {
        state.cachedInfo = Nametags.decorate(state.cachedInfo, display);
    }
}
