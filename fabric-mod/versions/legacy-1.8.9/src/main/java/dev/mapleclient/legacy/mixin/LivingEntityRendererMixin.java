package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.mod.LegacyMods;
import dev.mapleclient.legacy.mod.LegacyNametags;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hit colour: the first four values put into the buffer are the hurt flash; the next four are the creeper flash. Nametag: your own name. */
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

    /** Nick Hider: the player's name above their head. Then the mark of a player who is using Maple, also on a name that a server shows on an armor stand. */
    @Redirect(method = "method_10256(Lnet/minecraft/entity/LivingEntity;DDD)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/text/Text;asFormattedString()Ljava/lang/String;"))
    private String maple$hideName(Text name, LivingEntity entity) {
        return LegacyNametags.decorate(LegacyMods.hideName(name.asFormattedString()), entity);
    }

    @ModifyVariable(method = "method_10256(Lnet/minecraft/entity/LivingEntity;DDD)V", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private double maple$aboveServerName(double y, LivingEntity entity) { return y + LegacyNametags.lift(entity); }

    @Inject(method = "hasLabel(Lnet/minecraft/entity/LivingEntity;)Z", at = @At("RETURN"), cancellable = true)
    private void maple$ownName(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && LegacyMods.showsOwnName(entity)) cir.setReturnValue(true);
    }
}
