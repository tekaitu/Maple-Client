package dev.mapleclient.legacy.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.legacy.ui.LegacyCanvas;
import dev.mapleclient.legacy.ui.LegacyLeaf;
import net.minecraft.client.font.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells Maple that its copy of the font sheet may be out of date, and draws the leaf of {@link LegacyLeaf} like a letter. */
@Mixin(TextRenderer.class)
abstract class TextRendererMixin {
    @Shadow private float x;
    @Shadow private float y;
    @Shadow private float red;
    @Shadow private float green;
    @Shadow private float blue;
    @Shadow private float alpha;

    @Shadow private float drawLayer(char c, boolean italic) { throw new AssertionError(); }

    @Inject(method = "reload", at = @At("TAIL"))
    private void maple$fontChanged(CallbackInfo info) { LegacyCanvas.fontChanged(); }

    @Redirect(method = "draw(Ljava/lang/String;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/font/TextRenderer;drawLayer(CZ)F"))
    private float maple$leaf(TextRenderer self, char c, boolean slanted, String text, boolean shadow) {
        if (!LegacyLeaf.is(c)) return drawLayer(c, slanted);
        if (shadow) return LegacyLeaf.width();
        float width = LegacyLeaf.draw(c, x, y, alpha);
        GlStateManager.color(red, green, blue, alpha);
        return width;
    }

    @Redirect(method = "getStringWidth", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/font/TextRenderer;getCharWidth(C)I"))
    private int maple$leafWidth(TextRenderer self, char c) { return LegacyLeaf.is(c) ? LegacyLeaf.width() : self.getCharWidth(c); }
}
