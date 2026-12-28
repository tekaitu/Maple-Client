package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Particles: leaves out the kinds the player does not want to see. */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$particle(ParticleOptions kind, boolean far, boolean always, double x, double y, double z, double vx, double vy, double vz, CallbackInfo ci) {
        if (PvpHooks.hidesParticle(kind, x, y, z)) ci.cancel();
    }

    @Inject(method = "trackExplosionEffects", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$explosion(Vec3 center, float radius, int blocks, WeightedList<ExplosionParticleInfo> kinds, CallbackInfo ci) {
        if (PvpHooks.hidesExplosions()) ci.cancel();
    }

    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$blockBroken(BlockPos at, BlockState block, CallbackInfo ci) { if (PvpHooks.hidesBlockPieces()) ci.cancel(); }

    @Inject(method = "addBreakingBlockEffect", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$blockMined(BlockPos at, Direction side, CallbackInfo ci) { if (PvpHooks.hidesBlockPieces()) ci.cancel(); }
}
