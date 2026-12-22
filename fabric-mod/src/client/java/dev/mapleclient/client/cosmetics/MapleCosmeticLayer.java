package dev.mapleclient.client.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.mapleclient.core.cosmetics.BbModel;
import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Locale;

/**
 * Renders verified Blockbench {@code .bbmodel} cosmetics attached to the corresponding {@link HumanoidModel} bones
 * on local and remote verified Maple player entities.
 */
public final class MapleCosmeticLayer<M extends HumanoidModel<AvatarRenderState>>
    extends RenderLayer<AvatarRenderState, M> {

    public MapleCosmeticLayer(RenderLayerParent<AvatarRenderState, M> parent) {
        super(parent);
    }

    @Override
    public void submit(
        PoseStack poseStack,
        SubmitNodeCollector collector,
        int packedLight,
        AvatarRenderState state,
        float yRot,
        float xRot
    ) {
        if (state == null || state.isInvisible) {
            return;
        }
        if (!(state instanceof MapleAvatarRenderStateAccess access)) {
            return;
        }
        List<MapleCosmeticManager.RenderableCosmetic> cosmetics = access.maple$getCosmetics();
        if (cosmetics == null || cosmetics.isEmpty()) {
            return;
        }

        int packedOverlay = LivingEntityRenderer.getOverlayCoords(state, 0.0f);
        M parentModel = getParentModel();

        for (MapleCosmeticManager.RenderableCosmetic cosmetic : cosmetics) {
            if (cosmetic == null || cosmetic.model() == null || cosmetic.textureId() == null) {
                continue;
            }
            RenderType renderType = RenderTypes.entityTranslucent(cosmetic.textureId());
            SpriteSheetSpec anim = cosmetic.animation();
            float[] uvWindow = (anim != null && anim.isAnimated())
                ? anim.uvWindowAt((long) (state.ageInTicks * 50.0f))
                : null;
            for (BbModel.Group rootGroup : cosmetic.model().rootGroups()) {
                submitRootEntry(
                    poseStack,
                    collector,
                    renderType,
                    packedLight,
                    packedOverlay,
                    state,
                    parentModel,
                    cosmetic,
                    rootGroup,
                    uvWindow
                );
            }
        }
    }

    private void submitRootEntry(
        PoseStack poseStack,
        SubmitNodeCollector collector,
        RenderType renderType,
        int packedLight,
        int packedOverlay,
        AvatarRenderState state,
        M parentModel,
        MapleCosmeticManager.RenderableCosmetic cosmetic,
        BbModel.Group group,
        float[] uvWindow
    ) {
        if (!group.visible()) {
            return;
        }
        // Unwrap container root groups so nested head/body/arm bones bind independently to their own ModelPart.
        if (!group.explicitAnchor()
            && group.cubes().isEmpty()
            && !group.children().isEmpty()
            && group.rotXDeg() == 0f && group.rotYDeg() == 0f && group.rotZDeg() == 0f) {
            for (BbModel.Group child : group.children()) {
                submitRootEntry(poseStack, collector, renderType, packedLight, packedOverlay, state, parentModel, cosmetic, child, uvWindow);
            }
            return;
        }

        BbModel.BoneAnchor anchor = group.anchor();
        poseStack.pushPose();
        applyBoneAttachment(poseStack, parentModel, anchor, group.name(), cosmetic.kind(), state);
        submitGroup(
            poseStack,
            collector,
            renderType,
            packedLight,
            packedOverlay,
            group,
            anchor.pivotX(),
            anchor.pivotY(),
            anchor.pivotZ(),
            uvWindow
        );
        poseStack.popPose();
    }

    private void applyBoneAttachment(
        PoseStack poseStack,
        M parentModel,
        BbModel.BoneAnchor anchor,
        String groupName,
        String cosmeticKind,
        AvatarRenderState state
    ) {
        switch (anchor) {
            case HEAD -> parentModel.head.translateAndRotate(poseStack);
            case RIGHT_ARM -> parentModel.rightArm.translateAndRotate(poseStack);
            case LEFT_ARM -> parentModel.leftArm.translateAndRotate(poseStack);
            case RIGHT_LEG -> parentModel.rightLeg.translateAndRotate(poseStack);
            case LEFT_LEG -> parentModel.leftLeg.translateAndRotate(poseStack);
            case CAPE -> {
                parentModel.body.translateAndRotate(poseStack);
                poseStack.translate(0f, 0f, 2f / 16f);
                float swayDeg = 6.0f
                    + Math.min(45.0f, state.walkAnimationSpeed * 32.0f)
                    + (float) Math.sin(state.ageInTicks * 0.08f) * 2.5f;
                poseStack.mulPose(Axis.XP.rotationDegrees(swayDeg));
            }
            case PET -> {
                parentModel.body.translateAndRotate(poseStack);
                float bob = (float) Math.sin(state.ageInTicks * 0.12f) * (0.65f / 16f);
                poseStack.translate(0f, bob, 0f);
            }
            case BODY, ROOT -> {
                parentModel.body.translateAndRotate(poseStack);
                applyWingSubMotionIfNeeded(poseStack, groupName, cosmeticKind, state);
            }
        }
    }

    private static void applyWingSubMotionIfNeeded(
        PoseStack poseStack,
        String groupName,
        String cosmeticKind,
        AvatarRenderState state
    ) {
        String lowerGroup = groupName == null ? "" : groupName.toLowerCase(Locale.ROOT);
        String lowerKind = cosmeticKind == null ? "" : cosmeticKind.toLowerCase(Locale.ROOT);
        boolean isWing = lowerGroup.contains("wing") || lowerKind.contains("wing");
        if (!isWing) {
            return;
        }
        float flap = (float) Math.sin(state.ageInTicks * 0.16f) * 4.5f + state.walkAnimationSpeed * 6.0f;
        if (lowerGroup.contains("left")) {
            poseStack.mulPose(Axis.YP.rotationDegrees(flap));
        } else if (lowerGroup.contains("right")) {
            poseStack.mulPose(Axis.YP.rotationDegrees(-flap));
        }
    }

    private static void submitGroup(
        PoseStack poseStack,
        SubmitNodeCollector collector,
        RenderType renderType,
        int packedLight,
        int packedOverlay,
        BbModel.Group group,
        float parentBbOriginX,
        float parentBbOriginY,
        float parentBbOriginZ,
        float[] uvWindow
    ) {
        if (!group.visible()) {
            return;
        }
        poseStack.pushPose();

        float dx = (group.originX() - parentBbOriginX) / 16f;
        float dy = -(group.originY() - parentBbOriginY) / 16f;
        float dz = (group.originZ() - parentBbOriginZ) / 16f;
        if (dx != 0f || dy != 0f || dz != 0f) {
            poseStack.translate(dx, dy, dz);
        }
        applyBbRotation(poseStack, group.rotXDeg(), group.rotYDeg(), group.rotZDeg());

        // Batch unrotated cubes of this group in one submission while rotating rotated cubes cleanly.
        for (BbModel.Cube cube : group.cubes()) {
            if (!cube.visible() || cube.quads().isEmpty()) {
                continue;
            }
            poseStack.pushPose();
            float cx = (cube.originX() - group.originX()) / 16f;
            float cy = -(cube.originY() - group.originY()) / 16f;
            float cz = (cube.originZ() - group.originZ()) / 16f;
            if (cx != 0f || cy != 0f || cz != 0f) {
                poseStack.translate(cx, cy, cz);
            }
            applyBbRotation(poseStack, cube.rotXDeg(), cube.rotYDeg(), cube.rotZDeg());

            final List<BbModel.CubeQuad> quads = cube.quads();
            collector.submitCustomGeometry(poseStack, renderType, (pose, consumer) ->
                emitQuads(pose, consumer, quads, packedLight, packedOverlay, uvWindow)
            );
            poseStack.popPose();
        }

        for (BbModel.Group child : group.children()) {
            submitGroup(
                poseStack,
                collector,
                renderType,
                packedLight,
                packedOverlay,
                child,
                group.originX(),
                group.originY(),
                group.originZ(),
                uvWindow
            );
        }

        poseStack.popPose();
    }

    private static void applyBbRotation(PoseStack poseStack, float rotXDeg, float rotYDeg, float rotZDeg) {
        if (rotXDeg == 0f && rotYDeg == 0f && rotZDeg == 0f) {
            return;
        }
        // Y-down reflection negates X and Z rotations while preserving Y rotation and ZYX Euler order.
        float rx = (float) Math.toRadians(-rotXDeg);
        float ry = (float) Math.toRadians(rotYDeg);
        float rz = (float) Math.toRadians(-rotZDeg);
        poseStack.mulPose(new Quaternionf().rotationZYX(rz, ry, rx));
    }

    private static void emitQuads(
        PoseStack.Pose pose,
        VertexConsumer consumer,
        List<BbModel.CubeQuad> quads,
        int packedLight,
        int packedOverlay,
        float[] uvWindow
    ) {
        float uOff = uvWindow != null ? uvWindow[0] : 0f;
        float vOff = uvWindow != null ? uvWindow[1] : 0f;
        float uScale = uvWindow != null ? uvWindow[2] : 1f;
        float vScale = uvWindow != null ? uvWindow[3] : 1f;
        for (BbModel.CubeQuad quad : quads) {
            float nx = quad.normalX();
            float ny = quad.normalY();
            float nz = quad.normalZ();
            for (int i = 0; i < 4; i++) {
                float u = uOff + quad.u(i) * uScale;
                float v = vOff + quad.v(i) * vScale;
                consumer.addVertex(pose, quad.x(i), quad.y(i), quad.z(i))
                    .setColor(255, 255, 255, 255)
                    .setUv(u, v)
                    .setOverlay(packedOverlay)
                    .setLight(packedLight)
                    .setNormal(pose, nx, ny, nz);
            }
        }
    }
}
