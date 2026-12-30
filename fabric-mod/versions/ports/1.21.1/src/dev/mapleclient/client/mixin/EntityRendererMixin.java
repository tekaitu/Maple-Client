package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.glyph.Nametags;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Puts the mark of a Maple player before the name above their head, also where a server shows that name on an armor stand, and moves your own
 * nametag above the server's when both are shown. Nick Hider: hides the own name there.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;renderNameTag(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V"))
    private void maple$nametag(EntityRenderer<?> self, Entity entity, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partial, Operation<Void> original) {
        Component shown = Nametags.decorate(name, entity);
        if (entity instanceof Player) shown = PvpHooks.hideName(shown);
        if (entity != Minecraft.getInstance().player) {
            original.call(self, entity, shown, pose, buffers, light, partial);
            return;
        }
        double height = entity.getBbHeight();
        pose.pushPose();
        pose.translate(0, Nametags.place(new Vec3(0, height, 0), entity).y - height, 0);
        original.call(self, entity, shown, pose, buffers, light, partial);
        pose.popPose();
    }
}
