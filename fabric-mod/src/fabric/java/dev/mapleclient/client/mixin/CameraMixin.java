package dev.mapleclient.client.mixin;

import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Perspective: the camera can look another way than the player it follows. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Redirect(method = "setup", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float maple$yaw(Entity entity, float partialTick) { return PvpHooks.cameraYaw(entity, entity.getViewYRot(partialTick)); }

    @Redirect(method = "setup", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float maple$pitch(Entity entity, float partialTick) { return PvpHooks.cameraPitch(entity, entity.getViewXRot(partialTick)); }
}
