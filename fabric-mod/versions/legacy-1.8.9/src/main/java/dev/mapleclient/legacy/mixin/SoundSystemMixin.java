package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sounds: each kind as loud as the player wants it. */
@Mixin(SoundSystem.class)
public abstract class SoundSystemMixin {
    /** Every volume the game works out for a sound comes from here, also while a sound goes on. */
    @Inject(method = "method_7100", at = @At("RETURN"), cancellable = true)
    private void maple$volume(SoundInstance sound, Sound file, SoundCategory category, CallbackInfoReturnable<Float> cir) {
        float volume = LegacyMods.soundVolume(sound, cir.getReturnValueF());
        if (volume != cir.getReturnValueF()) cir.setReturnValue(volume);
    }
}
