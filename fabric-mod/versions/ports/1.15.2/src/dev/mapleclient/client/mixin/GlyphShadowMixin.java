package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Matrix4f;
import dev.mapleclient.client.compat.MarkLetters;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The Maple leaf has no shadow. A text says so itself since 1.21.4. */
@Mixin(Font.class)
public abstract class GlyphShadowMixin {
    @WrapOperation(method = "renderText", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Font;renderChar(Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;ZZFFFLcom/mojang/math/Matrix4f;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFI)V"))
    private void maple$noShadow(Font font, BakedGlyph glyph, boolean bold, boolean italic, float boldOffset, float x, float y, Matrix4f pose, VertexConsumer out,
                                float red, float green, float blue, float alpha, int light, Operation<Void> draw,
                                @Local(argsOnly = true, ordinal = 0) boolean shadow, @Local char letter) {
        if (!shadow || !MarkLetters.isMark(letter)) draw.call(font, glyph, bold, italic, boldOffset, x, y, pose, out, red, green, blue, alpha, light);
    }
}
