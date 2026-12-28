package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sounds: each kind as loud as the player wants it. */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
    @Shadow private float calculateVolume(float volume, SoundSource source) { throw new AssertionError(); }

    /** While a sound goes on, and when a slider of the game moves. */
    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"), cancellable = true)
    private void maple$volume(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
        float volume = PvpHooks.soundVolume(sound, cir.getReturnValueF());
        if (volume != cir.getReturnValueF()) cir.setReturnValue(volume);
    }

    /** When a sound starts. How far it carries is worked out separately and stays as it is. */
    @Redirect(method = "play", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float maple$startVolume(SoundEngine engine, float volume, SoundSource source, SoundInstance sound) {
        return PvpHooks.soundVolume(sound, calculateVolume(volume, source));
    }
}
