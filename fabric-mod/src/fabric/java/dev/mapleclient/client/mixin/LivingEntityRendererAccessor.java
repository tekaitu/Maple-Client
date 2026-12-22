package dev.mapleclient.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes {@code LivingEntityRenderer.addLayer} cleanly so Maple's cosmetic layer attaches to both slim and classic player renderers. */
@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererAccessor {
    @Invoker("addLayer")
    boolean maple$addLayer(RenderLayer<?, ?> layer);
}
