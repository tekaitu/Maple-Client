package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.mapleclient.client.glyph.MapleGlyph;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** The Maple leaf has no shadow. A text says so itself since 1.21.4. */
@Mixin(targets = "net.minecraft.client.gui.Font$StringRenderOutput")
public abstract class GlyphShadowMixin {
    @Shadow @Final private boolean dropShadow;

    @WrapOperation(method = "accept", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Font;renderChar(Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;ZZFFFLorg/joml/Matrix4f;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFI)V"))
    private void maple$noShadow(Font font, BakedGlyph glyph, boolean bold, boolean italic, float boldOffset, float x, float y, Matrix4f pose, VertexConsumer out,
                                float red, float green, float blue, float alpha, int light, Operation<Void> draw, @Local(argsOnly = true) Style style) {
        if (!dropShadow || !MapleGlyph.isMaple(style)) draw.call(font, glyph, bold, italic, boldOffset, x, y, pose, out, red, green, blue, alpha, light);
    }
}
