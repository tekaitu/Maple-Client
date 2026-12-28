package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.block.BlockState;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.particle.ParticleType;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particles: more or fewer of them on a hit, and no block pieces if the player does not want them. */
@Mixin(ParticleManager.class)
public abstract class ParticleManagerMixin {
    @Inject(method = "addEmitter", at = @At("HEAD"), cancellable = true)
    private void maple$hitParticles(Entity entity, ParticleType kind, CallbackInfo ci) {
        if (LegacyMods.replaceHitParticles((ParticleManager) (Object) this, entity, kind)) ci.cancel();
    }

    @Inject(method = "addBlockBreakParticles", at = @At("HEAD"), cancellable = true)
    private void maple$blockBroken(BlockPos at, BlockState block, CallbackInfo ci) { if (LegacyMods.hidesBlockPieces()) ci.cancel(); }

    @Inject(method = "addBlockBreakingParticles", at = @At("HEAD"), cancellable = true)
    private void maple$blockMined(BlockPos at, Direction side, CallbackInfo ci) { if (LegacyMods.hidesBlockPieces()) ci.cancel(); }
}
