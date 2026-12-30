package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.mapleclient.client.glyph.Nametags;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Puts Maple's mark on a floating text that a server uses as the nametag of a Maple player. The server's text stays as it is. */
@Mixin(DisplayRenderer.TextDisplayRenderer.class)
public abstract class TextDisplayRendererMixin {
    @ModifyExpressionValue(method = "renderInner(Lnet/minecraft/world/entity/Display$TextDisplay;Lnet/minecraft/world/entity/Display$TextDisplay$TextRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Display$TextDisplay;cacheDisplay(Lnet/minecraft/world/entity/Display$TextDisplay$LineSplitter;)Lnet/minecraft/world/entity/Display$TextDisplay$CachedInfo;"))
    private Display.TextDisplay.CachedInfo maple$mark(Display.TextDisplay.CachedInfo text, @Local(argsOnly = true) Display.TextDisplay display) {
        return Nametags.decorate(text, display);
    }
}
