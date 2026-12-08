package dev.cirrus.client.mixin;

import dev.cirrus.client.mod.PvpHooks;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the Hitboxes module style the game's own hitbox display: which entities get a box, the colour, opacity and line width of the
 * boxes and lines, and the eye height and look direction lines. Only drawing is touched: the boxes come from the game's own entity
 * bounds and the module changes nothing about the game itself. While the module is off, everything passes through unchanged.
 */
@Mixin(EntityHitboxDebugRenderer.class)
public abstract class EntityHitboxDebugRendererMixin {
    private static final String SHOW = "showHitboxes(Lnet/minecraft/world/entity/Entity;FZ)V";

    @Inject(method = SHOW, at = @At("HEAD"), cancellable = true, require = 0, expect = 1)
    private void maple$skipHiddenKinds(Entity entity, float partialTick, boolean server, CallbackInfo ci) {
        if (PvpHooks.hitboxHidden(entity)) ci.cancel();
    }

    @Redirect(method = SHOW, at = @At(value = "INVOKE", target = "Lnet/minecraft/gizmos/Gizmos;cuboid(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/gizmos/GizmoStyle;)Lnet/minecraft/gizmos/GizmoProperties;"), require = 0, expect = 1)
    private GizmoProperties maple$cuboid(AABB box, GizmoStyle style) {
        return PvpHooks.hitboxCuboid(box, style);
    }

    @Redirect(method = SHOW, at = @At(value = "INVOKE", target = "Lnet/minecraft/gizmos/Gizmos;line(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;I)Lnet/minecraft/gizmos/GizmoProperties;"), require = 0)
    private GizmoProperties maple$line(Vec3 from, Vec3 to, int color) {
        return PvpHooks.hitboxLine(from, to, color);
    }

    @Redirect(method = SHOW, at = @At(value = "INVOKE", target = "Lnet/minecraft/gizmos/Gizmos;arrow(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;I)Lnet/minecraft/gizmos/GizmoProperties;"), require = 0)
    private GizmoProperties maple$arrow(Vec3 from, Vec3 to, int color) {
        return PvpHooks.hitboxArrow(from, to, color);
    }
}
