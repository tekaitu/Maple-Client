package dev.mapleclient.client.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.mapleclient.client.render.Corners;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.cosmetics.CosmeticModel;
import dev.mapleclient.core.cosmetics.CosmeticModel.Bone;
import dev.mapleclient.core.cosmetics.CosmeticModel.Motion;
import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;

import java.util.List;

/** Draws the cosmetics of a player: moves the parts that Maple-UI has prepared with the player's body. */
public final class MapleCosmeticLayer<M extends HumanoidModel<AvatarRenderState>> extends RenderLayer<AvatarRenderState, M> {
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final float[] WHOLE_PICTURE = {0, 0, 1, 1};

    public MapleCosmeticLayer(RenderLayerParent<AvatarRenderState, M> parent) { super(parent); }

    /**
     * Gives the player these cosmetics. A cape takes the place of the game's own one, and like that one it is not there when the player
     * has switched capes off or wears an elytra.
     */
    public static void prepare(AvatarRenderState state, List<MapleCosmeticManager.RenderableCosmetic> cosmetics) {
        MapleAvatarRenderStateAccess access = (MapleAvatarRenderStateAccess) state;
        access.maple$setCosmetics(cosmetics);
        boolean cape = false;
        for (var cosmetic : cosmetics) cape |= cosmetic.model().has(Motion.CAPE);
        cape &= state.showCape && !state.chestEquipment.has(DataComponents.GLIDER);
        access.maple$setCapeShown(cape);
        if (cape) state.showCape = false;
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yaw, float pitch) {
        // Spectators are only a head that others can see through.
        if (state.isInvisible || state.isSpectator) return;
        MapleAvatarRenderStateAccess access = (MapleAvatarRenderStateAccess) state;
        int overlay = LivingEntityRenderer.getOverlayCoords(state, 0);
        for (var cosmetic : access.maple$getCosmetics()) {
            CosmeticModel model = cosmetic.model();
            MapleUiNative.RuntimeAttachment attachment = cosmetic.attachment();
            if (attachment != null && !attachment.thirdPerson()) continue;
            String layer = attachment == null ? null : attachment.layer();
            RenderType type = "translucent".equals(layer) || "emissive".equals(layer)
                || (layer == null && model.seeThrough())
                ? RenderTypes.entityTranslucent(cosmetic.textureId())
                : RenderTypes.entityCutoutNoCull(cosmetic.textureId());
            int partLight = "emissive".equals(layer) ? FULL_BRIGHT : light;
            SpriteSheetSpec animation = cosmetic.animation();
            float[] area = animation != null && animation.isAnimated() ? animation.uvWindowAt((long) (state.ageInTicks * 50)) : WHOLE_PICTURE;
            for (CosmeticModel.Part part : model.parts()) {
                if (part.motion == Motion.CAPE && !access.maple$capeShown()) continue;
                if (attachment != null && "hide_when_armor".equals(attachment.armorPolicy()) && wearsChestplate(state)) continue;
                pose.pushPose();
                // The game moves its own cape out of the way of a chestplate like this.
                if (part.motion == Motion.CAPE && wearsChestplate(state)) pose.translate(0, -0.053125f, 0.06875f);
                (attachment == null ? bone(getParentModel(), part.bone) : anchor(getParentModel(), attachment.anchor())).translateAndRotate(pose);
                if (attachment == null) {
                    move(pose, part, state);
                } else {
                    applyAttachmentTransform(pose, attachment);
                    // Maple-UI retains the compiler's named wing and cape hinges in runtime packages.
                    // Apply those built-in motions in the package's anchor-local coordinate space too.
                    if (part.motion == Motion.CAPE || part.motion == Motion.LEFT_WING || part.motion == Motion.RIGHT_WING) {
                        move(pose, part, state);
                    }
                }
                float[] corners = part.corners();
                collector.submitCustomGeometry(pose, type, (at, out) -> Corners.draw(at, out, corners, area, partLight, overlay));
                pose.popPose();
            }
        }
    }

    private static void applyAttachmentTransform(PoseStack pose, MapleUiNative.RuntimeAttachment attachment) {
        float[] position = attachment.position();
        float[] pivot = attachment.pivot();
        float[] rotation = attachment.rotationDegrees();
        float[] scale = attachment.scale();
        pose.translate(position[0] / 16.0f, position[1] / 16.0f, position[2] / 16.0f);
        pose.translate(pivot[0] / 16.0f, pivot[1] / 16.0f, pivot[2] / 16.0f);
        pose.mulPose(Axis.XP.rotationDegrees(rotation[0]));
        pose.mulPose(Axis.YP.rotationDegrees(rotation[1]));
        pose.mulPose(Axis.ZP.rotationDegrees(rotation[2]));
        pose.scale(scale[0], scale[1], scale[2]);
        pose.translate(-pivot[0] / 16.0f, -pivot[1] / 16.0f, -pivot[2] / 16.0f);
    }

    private static ModelPart anchor(HumanoidModel<?> model, String anchor) {
        return switch (anchor) {
            case "head", "face", "head_top" -> model.head;
            case "left_shoulder", "left_arm", "left_wrist" -> model.leftArm;
            case "right_shoulder", "right_arm", "right_wrist" -> model.rightArm;
            case "left_leg", "left_foot" -> model.leftLeg;
            case "right_leg", "right_foot" -> model.rightLeg;
            case "body", "chest", "back", "waist", "root" -> model.body;
            default -> throw new IllegalArgumentException("Unsupported Maple runtime attachment anchor: " + anchor);
        };
    }

    private static boolean wearsChestplate(AvatarRenderState state) {
        var equippable = state.chestEquipment.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.assetId().isPresent();
    }

    private static ModelPart bone(HumanoidModel<?> model, Bone bone) {
        return switch (bone) {
            case HEAD -> model.head;
            case BODY -> model.body;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_LEG -> model.rightLeg;
            case LEFT_LEG -> model.leftLeg;
        };
    }

    private static void move(PoseStack pose, CosmeticModel.Part part, AvatarRenderState state) {
        if (part.motion == Motion.STILL) return;
        if (part.motion == Motion.PET) {
            pose.translate(0, Mth.sin(state.ageInTicks * 0.12f) * 0.65f / 16, 0);
            return;
        }
        pose.translate(part.hingeX, part.hingeY, part.hingeZ);
        if (part.motion == Motion.CAPE) {
            // As the game's own cape moves.
            pose.mulPose(Axis.XP.rotationDegrees(6 + state.capeLean / 2 + state.capeFlap));
            pose.mulPose(Axis.ZP.rotationDegrees(state.capeLean2 / 2));
            pose.mulPose(Axis.YP.rotationDegrees(-state.capeLean2 / 2));
        } else {
            // Backwards, and further when the player walks.
            float flap = Mth.sin(state.ageInTicks * 0.16f) * 4.5f + state.walkAnimationSpeed * 6;
            pose.mulPose(Axis.YP.rotationDegrees(part.motion == Motion.RIGHT_WING ? flap : -flap));
        }
        pose.translate(-part.hingeX, -part.hingeY, -part.hingeZ);
    }
}
