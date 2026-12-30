package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.opengl.GlProgram;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.mapleclient.client.render.LineWidth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Lines with a width of their own, see {@link LineWidth}. In 1.21.5 the width goes straight to the shader. */
@Mixin(GlProgram.class)
public abstract class LineWidthMixin {
    @Redirect(method = "setDefaultUniforms", require = 0, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;getShaderLineWidth()F"))
    private float maple$lineWidth() { return LineWidth.of(RenderSystem.getShaderLineWidth()); }
}
