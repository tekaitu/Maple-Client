package dev.mapleclient.client.mixin;

import dev.mapleclient.client.cosmetics.MapleAvatarRenderStateAccess;
import dev.mapleclient.client.cosmetics.MapleCosmeticLayer;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.mod.PvpHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Draws the local player's own nametag in third person and attaches Maple's 3D {@code .bbmodel} cosmetic render layer
 * to both classic and slim player renderers while extracting verified player cosmetics onto {@link AvatarRenderState}.
 */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(
        method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;Z)V",
        at = @At("RETURN"),
        require = 0
    )
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void maple$attachCosmeticLayer(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
        ((LivingEntityRendererAccessor) this).maple$addLayer(
            new MapleCosmeticLayer((RenderLayerParent) this)
        );
    }

    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL"),
        require = 0
    )
    private void maple$extractCosmeticState(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        if (avatar != null) {
            UUID uuid = avatar.getUUID();
            if (state instanceof MapleAvatarRenderStateAccess access) {
                access.maple$setPlayerUuid(uuid);
                access.maple$setCosmetics(MapleCosmeticManager.cosmeticsForPlayer(uuid));
            }
            if (state != null && state.nameTag != null && avatar instanceof net.minecraft.world.entity.player.Player) {
                state.nameTag = PvpHooks.hideName(dev.mapleclient.client.glyph.MapleGlyph.decorate(state.nameTag, uuid));
            }
        }
    }

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$ownNametag(Avatar avatar, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        Minecraft mc = Minecraft.getInstance();
        if (avatar != mc.player || mc.options.hideGui || mc.options.getCameraType().isFirstPerson()) return;
        if (PvpHooks.showOwnNametag()) cir.setReturnValue(true);
    }
}
