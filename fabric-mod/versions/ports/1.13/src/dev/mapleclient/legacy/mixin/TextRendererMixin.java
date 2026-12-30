package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.LeafLetter;
import dev.mapleclient.legacy.ui.LegacyCanvas;
import dev.mapleclient.legacy.ui.LegacyLeaf;
import net.minecraft.client.font.FontStorage;
import net.minecraft.client.font.Glyph;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells Maple that its copy of the font sheet may be out of date, and draws the leaf of {@link LegacyLeaf} like a letter. */
@Mixin(TextRenderer.class)
abstract class TextRendererMixin {
    @Shadow private void method_1710(Glyph glyph, boolean bold, boolean italic, float boldOffset, float x, float y, BufferBuilder out,
                                   float red, float green, float blue, float alpha) { throw new AssertionError(); }

    @Inject(method = "setFonts", at = @At("TAIL"))
    private void maple$fontChanged(CallbackInfo info) { LegacyCanvas.fontChanged(); }

    @Redirect(method = {"drawLayer", "getCharWidth"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/font/FontStorage;getGlyph(C)Lnet/minecraft/client/font/Glyph;"))
    private Glyph maple$leaf(FontStorage font, char c) { return LegacyLeaf.is(c) ? LeafLetter.of(c) : font.getGlyph(c); }

    /** The leaf has no shadow. */
    @Redirect(method = "drawLayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/font/TextRenderer;method_1710(Lnet/minecraft/client/font/Glyph;ZZFFFLnet/minecraft/client/render/BufferBuilder;FFFF)V"))
    private void maple$noShadow(TextRenderer self, Glyph glyph, boolean bold, boolean italic, float boldOffset, float x, float y, BufferBuilder out,
                                float red, float green, float blue, float alpha, String text, float startX, float startY, int color, boolean shadow) {
        if (!shadow || !(glyph instanceof LeafLetter)) method_1710(glyph, bold, italic, boldOffset, x, y, out, red, green, blue, alpha);
    }
}
