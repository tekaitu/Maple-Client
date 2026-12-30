package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particles: up to 1.21.8 every kind goes through the world renderer, not the level. */
@Mixin(LevelRenderer.class)
public abstract class LevelParticlesMixin {
    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$particle(ParticleOptions kind, boolean far, boolean always, double x, double y, double z, double vx, double vy, double vz, CallbackInfo ci) {
        if (PvpHooks.hidesParticle(kind, x, y, z)) ci.cancel();
    }
}
