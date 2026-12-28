package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.LegacyCanvas;
import net.minecraft.client.font.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells Maple that its copy of the font sheet may be out of date. */
@Mixin(TextRenderer.class)
abstract class TextRendererMixin {
    @Inject(method = "reload", at = @At("TAIL"))
    private void maple$fontChanged(CallbackInfo info) { LegacyCanvas.fontChanged(); }
}
