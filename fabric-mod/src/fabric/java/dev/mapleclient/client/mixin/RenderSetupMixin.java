package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.mapleclient.client.render.GlintColor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/** Enchantment Glint: gives the shine Maple's gray picture, which {@link RenderTypeMixin} then tints. */
@Mixin(RenderSetup.class)
public abstract class RenderSetupMixin {
    @Shadow @Final RenderPipeline pipeline;

    @Inject(method = "getTextures", at = @At("RETURN"), require = 0)
    private void maple$grayGlint(CallbackInfoReturnable<Map<String, RenderSetup.TextureAndSampler>> cir) {
        if (pipeline != RenderPipelines.GLINT) return;
        cir.getReturnValue().replaceAll((name, texture) -> new RenderSetup.TextureAndSampler(GlintColor.picture(texture.textureView()), texture.sampler()));
    }
}
