package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particles: the pieces that fly off while mining come from the particle engine up to 1.21.8. */
@Mixin(ParticleEngine.class)
public abstract class BlockCrackMixin {
    @Inject(method = "crack", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$blockMined(BlockPos at, Direction side, CallbackInfo ci) { if (PvpHooks.hidesBlockPieces()) ci.cancel(); }
}
