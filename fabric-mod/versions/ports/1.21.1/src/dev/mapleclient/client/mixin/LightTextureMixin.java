package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fullbright: the game mixes in a brighter light by this much. Up to 1.21.1 it works the light map out itself, without a shader. */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin {
    @ModifyExpressionValue(method = "updateLightTexture", require = 0, at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F", ordinal = 2))
    private float maple$brightness(float vanilla) { return PvpHooks.brightness(vanilla); }
}
