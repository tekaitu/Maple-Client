package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.BackgroundRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Fog, which has a class of its own since this version. */
@Mixin(BackgroundRenderer.class)
public abstract class FogMixin {
    // The game sets linear fog in five places: blindness for the sky and the world, the sky, the world, and thick fog as in the Nether.
    @ModifyArg(method = "method_3211(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogStart(F)V", ordinal = 3))
    private float maple$fogStart(float vanilla) { return LegacyMods.fogStart(vanilla, 0.75f, false); }

    @ModifyArg(method = "method_3211(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogEnd(F)V", ordinal = 3))
    private float maple$fogEnd(float vanilla) { return LegacyMods.fogEnd(vanilla, false); }

    @ModifyArg(method = "method_3211(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogStart(F)V", ordinal = 4))
    private float maple$thickFogStart(float vanilla) { return LegacyMods.fogStart(vanilla, 0.05f, true); }

    @ModifyArg(method = "method_3211(IF)V", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;fogEnd(F)V", ordinal = 4))
    private float maple$thickFogEnd(float vanilla) { return LegacyMods.fogEnd(vanilla, true); }
}
