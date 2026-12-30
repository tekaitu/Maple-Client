package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Fullbright. The light map has a class of its own since this version. */
@Mixin(LightmapTextureManager.class)
public abstract class LightmapMixin {
    @Redirect(method = "update(F)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/option/GameOptions;gamma:D"))
    private double maple$brightness(GameOptions options) { return LegacyMods.brightness((float) options.gamma); }
}
