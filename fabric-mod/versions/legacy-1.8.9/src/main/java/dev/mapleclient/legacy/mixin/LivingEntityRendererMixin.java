package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Hit colour: the first four values put into the buffer are the hurt flash; the next four are the creeper flash. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @ModifyArg(method = "method_10252(Lnet/minecraft/entity/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 0, remap = false))
    private float maple$red(float vanilla) { return LegacyMods.hitColor(0, vanilla); }

    @ModifyArg(method = "method_10252(Lnet/minecraft/entity/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 1, remap = false))
    private float maple$green(float vanilla) { return LegacyMods.hitColor(1, vanilla); }

    @ModifyArg(method = "method_10252(Lnet/minecraft/entity/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 2, remap = false))
    private float maple$blue(float vanilla) { return LegacyMods.hitColor(2, vanilla); }

    @ModifyArg(method = "method_10252(Lnet/minecraft/entity/LivingEntity;FZ)Z", at = @At(value = "INVOKE", target = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;", ordinal = 3, remap = false))
    private float maple$strength(float vanilla) { return LegacyMods.hitColor(3, vanilla); }
}
