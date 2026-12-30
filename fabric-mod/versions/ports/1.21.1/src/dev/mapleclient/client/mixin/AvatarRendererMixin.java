package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.cosmetics.MapleCosmeticLayer;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.PlayerRenderState;
import dev.mapleclient.client.render.SkinLayers;
import dev.mapleclient.core.visual.SkinShape;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Attaches Maple's cosmetics to both player renderers. 3D Skin Layers: raises the outer layer of the skin. */
@Mixin(PlayerRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;Z)V", at = @At("RETURN"), require = 0)
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void maple$attachCosmeticLayer(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
        ((LivingEntityRendererAccessor) this).maple$addLayer(new MapleCosmeticLayer((RenderLayerParent) this));
        ((LivingEntityRendererAccessor) this).maple$addLayer(new SkinLayers((RenderLayerParent) this));
    }

    /** The game has just chosen which pieces of the outer layer it draws; those that are raised are taken out again. */
    @Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", require = 0,
        at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/renderer/entity/player/PlayerRenderer;setModelProperties(Lnet/minecraft/client/player/AbstractClientPlayer;)V"))
    private void maple$prepare(AbstractClientPlayer player, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        PlayerRenderState state = PlayerRenderState.fill(player, partial);
        MapleCosmeticLayer.prepare(state, MapleCosmeticManager.cosmeticsForPlayer(player.getUUID()));
        SkinLayers.prepare(state);
        if (state.maple$shape() == null) return;
        PlayerModel<?> model = ((PlayerRenderer) (Object) this).getModel();
        model.hat.visible = state.showHat;
        model.jacket.visible = state.showJacket;
        model.leftPants.visible = state.showLeftPants;
        model.rightPants.visible = state.showRightPants;
        model.leftSleeve.visible = state.showLeftSleeve;
        model.rightSleeve.visible = state.showRightSleeve;
    }

    @Unique private boolean maple$sleeveRaised;

    /** The own arm in first person: without the game's flat sleeve, and with the raised one. */
    @WrapMethod(method = "renderHand", require = 0)
    private void maple$raiseSleeve(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, ModelPart arm, ModelPart sleeve, Operation<Void> original) {
        PlayerModel<AbstractClientPlayer> model = ((PlayerRenderer) (Object) this).getModel();
        boolean worn = player.isModelPartShown(sleeve == model.leftSleeve ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE);
        ResourceLocation skin = player.getSkin().texture();
        SkinShape shape = worn && PvpHooks.raisesOwnSleeve() ? SkinLayers.shape(skin, ((PlayerModelAccessor) model).maple$slim()) : null;
        maple$sleeveRaised = shape != null;
        try { original.call(pose, buffers, light, player, arm, sleeve); }
        finally { maple$sleeveRaised = false; }
        if (shape != null) SkinLayers.submitSleeve(pose, buffers, skin, shape, model, arm, light);
    }

    @Redirect(method = "renderHand", require = 0, at = @At(value = "INVOKE", ordinal = 1,
        target = "Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private void maple$flatSleeve(ModelPart sleeve, PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer out, int light, int overlay) {
        if (!maple$sleeveRaised) sleeve.render(pose, out, light, overlay);
    }
}
