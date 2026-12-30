package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Hit Color: the first four numbers are the flash of a hit; the next four are the flash of a creeper. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    private static final String TINT = "setupOverlayColor(Lnet/minecraft/world/entity/LivingEntity;FZ)Z", PUT = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;";

    @ModifyArg(method = TINT, at = @At(value = "INVOKE", target = PUT, ordinal = 0, remap = false), require = 0)
    private float maple$red(float vanilla) { return PvpHooks.hitColor(0, vanilla); }

    @ModifyArg(method = TINT, at = @At(value = "INVOKE", target = PUT, ordinal = 1, remap = false), require = 0)
    private float maple$green(float vanilla) { return PvpHooks.hitColor(1, vanilla); }

    @ModifyArg(method = TINT, at = @At(value = "INVOKE", target = PUT, ordinal = 2, remap = false), require = 0)
    private float maple$blue(float vanilla) { return PvpHooks.hitColor(2, vanilla); }

    @ModifyArg(method = TINT, at = @At(value = "INVOKE", target = PUT, ordinal = 3, remap = false), require = 0)
    private float maple$strength(float vanilla) { return PvpHooks.hitColor(3, vanilla); }
}
