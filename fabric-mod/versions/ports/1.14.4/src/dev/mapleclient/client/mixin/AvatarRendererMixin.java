package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.mapleclient.client.compat.MultiBufferSource;
import dev.mapleclient.client.compat.PoseStack;
import dev.mapleclient.client.cosmetics.MapleCosmeticLayer;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.PlayerRenderState;
import dev.mapleclient.client.render.SkinLayers;
import dev.mapleclient.core.visual.SkinShape;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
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
    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;Z)V", at = @At("RETURN"), require = 0)
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void maple$attachCosmeticLayer(net.minecraft.client.renderer.entity.EntityRenderDispatcher context, boolean slim, CallbackInfo ci) {
        ((LivingEntityRendererAccessor) this).maple$addLayer(new MapleCosmeticLayer((RenderLayerParent) this));
        ((LivingEntityRendererAccessor) this).maple$addLayer(new SkinLayers((RenderLayerParent) this));
    }

    /** The game has just chosen which pieces of the outer layer it draws; those that are raised are taken out again. */
    @Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;DDDFF)V", require = 0,
        at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/renderer/entity/player/PlayerRenderer;setModelProperties(Lnet/minecraft/client/player/AbstractClientPlayer;)V"))
    private void maple$prepare(AbstractClientPlayer player, double x, double y, double z, float yaw, float partial, CallbackInfo ci) {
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
    @WrapMethod(method = "renderRightHand", require = 0)
    private void maple$raiseRightSleeve(AbstractClientPlayer player, Operation<Void> original) { maple$raiseSleeve(player, true, original); }

    @WrapMethod(method = "renderLeftHand", require = 0)
    private void maple$raiseLeftSleeve(AbstractClientPlayer player, Operation<Void> original) { maple$raiseSleeve(player, false, original); }

    @Unique private void maple$raiseSleeve(AbstractClientPlayer player, boolean right, Operation<Void> original) {
        PlayerModel<AbstractClientPlayer> model = ((PlayerRenderer) (Object) this).getModel();
        boolean worn = player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);
        ResourceLocation skin = player.getSkinTextureLocation();
        SkinShape shape = worn && PvpHooks.raisesOwnSleeve() ? SkinLayers.shape(skin, ((PlayerModelAccessor) model).maple$slim()) : null;
        maple$sleeveRaised = shape != null;
        try { original.call(player); }
        finally { maple$sleeveRaised = false; }
        if (shape == null) return;
        SkinLayers.submitSleeve(new PoseStack(), MultiBufferSource.shared(), skin, shape, model, right ? model.rightArm : model.leftArm, 0);
        MultiBufferSource.shared().endBatch();
    }

    @Redirect(method = {"renderRightHand", "renderLeftHand"}, require = 0,
        at = @At(value = "INVOKE", ordinal = 1, target = "Lnet/minecraft/client/model/geom/ModelPart;render(F)V"))
    private void maple$flatSleeve(ModelPart sleeve, float scale) {
        if (!maple$sleeveRaised) sleeve.render(scale);
    }
}
