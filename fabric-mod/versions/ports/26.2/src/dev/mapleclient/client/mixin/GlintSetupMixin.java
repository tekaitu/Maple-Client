package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.mapleclient.client.render.GlintColor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Enchantment Glint: gives the shine Maple's gray picture, which {@link GlintTypeMixin} then tints. */
@Mixin(RenderSetup.class)
public abstract class GlintSetupMixin {
    @Shadow @Final RenderPipeline pipeline;

    @Inject(method = "prepareTextures", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$grayGlint(CallbackInfoReturnable<List<PreparedRenderType.Texture>> cir) {
        if (pipeline != RenderPipelines.GLINT || !GlintColor.active()) return;
        cir.setReturnValue(cir.getReturnValue().stream()
            .map(texture -> new PreparedRenderType.Texture(texture.name(), GlintColor.picture(texture.textureView()), texture.sampler())).toList());
    }
}
