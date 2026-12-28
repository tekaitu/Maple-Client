package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Particles: the smoke that comes out of every block an explosion breaks. */
@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow @Final private World world;

    @ModifyVariable(method = "affectWorld", at = @At("HEAD"), argsOnly = true)
    private boolean maple$smoke(boolean smoke) { return smoke && !(world.isClient && LegacyMods.hidesExplosions()); }
}
