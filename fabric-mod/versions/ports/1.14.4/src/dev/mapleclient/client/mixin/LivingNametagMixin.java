package dev.mapleclient.client.mixin;

import dev.mapleclient.client.glyph.Nametags;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** The same as {@link EntityRendererMixin} for everything that is alive: the mark, the hidden name, and your own nametag above the server's. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingNametagMixin {
    @ModifyArgs(method = "renderName(Lnet/minecraft/world/entity/LivingEntity;DDD)V", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;renderNameTags(Lnet/minecraft/world/entity/Entity;DDDLjava/lang/String;D)V"))
    private void maple$nametag(Args args) {
        LivingEntity entity = args.get(0);
        Component shown = Nametags.decorate(entity.getDisplayName(), entity);
        if (entity instanceof Player) shown = PvpHooks.hideName(shown);
        args.set(4, shown.getColoredString());
        if (entity != Minecraft.getInstance().player) return;
        double height = entity.getBbHeight();
        args.set(2, args.<Double>get(2) + Nametags.place(new Vec3(0, height, 0), entity).y - height);
    }
}
