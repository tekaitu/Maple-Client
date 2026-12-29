package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.cosmetics.MapleAvatarRenderStateAccess;
import dev.mapleclient.client.cosmetics.MapleCosmeticLayer;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.glyph.Nametags;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.SkinLayers;
import dev.mapleclient.core.visual.SkinShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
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
 * 3D Skin Layers: raises the outer layer of the skin.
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
        ((LivingEntityRendererAccessor) this).maple$addLayer(
            new SkinLayers((RenderLayerParent) this)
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
                MapleCosmeticLayer.prepare(state, MapleCosmeticManager.cosmeticsForPlayer(uuid));
            }
            if (state != null && state.nameTag != null && avatar instanceof net.minecraft.world.entity.player.Player) {
                state.nameTag = PvpHooks.hideName(Nametags.decorate(state.nameTag, avatar));
                state.nameTagAttachment = Nametags.place(state.nameTagAttachment, avatar);
            }
        }
    }

    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL"),
        require = 0
    )
    private void maple$raiseSkin(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        SkinLayers.prepare(state);
    }

    /** The own arm in first person: without the game's flat sleeve, and with the raised one. */
    @WrapMethod(method = "renderHand", require = 0)
    private void maple$raiseSleeve(PoseStack pose, SubmitNodeCollector collector, int light, Identifier skin, ModelPart arm, boolean sleeve, Operation<Void> original) {
        PlayerModel model = ((AvatarRenderer<?>) (Object) this).getModel();
        SkinShape shape = sleeve && PvpHooks.raisesOwnSleeve() ? SkinLayers.shape(skin, ((PlayerModelAccessor) model).maple$slim()) : null;
        original.call(pose, collector, light, skin, arm, sleeve && shape == null);
        if (shape != null) SkinLayers.submitSleeve(pose, collector, skin, shape, model, arm, light);
    }

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z", at = @At("RETURN"), cancellable = true, require = 0)
    private void maple$ownNametag(Avatar avatar, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        Minecraft mc = Minecraft.getInstance();
        if (avatar != mc.player || mc.options.hideGui || mc.options.getCameraType().isFirstPerson()) return;
        if (Nametags.showsOwn(mc.player)) cir.setReturnValue(true);
    }
}
