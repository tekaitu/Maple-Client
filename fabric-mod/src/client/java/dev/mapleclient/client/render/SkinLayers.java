package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.core.visual.SkinLayersMod;
import dev.mapleclient.core.visual.SkinShape;
import dev.mapleclient.core.visual.SkinShape.Part;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** Draws the outer layer of player skins with depth, in place of the game's flat boxes. */
public final class SkinLayers extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final int KEPT = 64;

    /** The texture is a new one after a skin has loaded or the resource packs have changed. */
    private record Key(GpuTexture texture, boolean slim, float depth) { }

    /** The shapes of the skins seen last, also those that are still being built. */
    private static final Map<Key, CompletableFuture<SkinShape>> SHAPES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, CompletableFuture<SkinShape>> eldest) { return size() > KEPT; }
    };

    public SkinLayers(RenderLayerParent<AvatarRenderState, PlayerModel> parent) { super(parent); }

    /** Chooses what is raised for this player, and keeps the game from drawing those pieces flat. */
    public static void prepare(AvatarRenderState state) {
        RaisedSkin raised = (RaisedSkin) state;
        // The game draws a glowing outline and see-through players from its own model only.
        SkinShape shape = state.isInvisible || state.isSpectator || state.appearsGlowing() || !PvpHooks.raisesSkin(state.distanceToCameraSq) ? null
            : shape(state.skin.body().texturePath(), state.skin.model() == PlayerModelType.SLIM);
        int pieces = 0;
        if (shape != null) {
            boolean leggings = !state.legsEquipment.isEmpty(), mobHead = state.wornHeadType != null;
            for (Part part : Part.values()) if (shown(state, part) && SkinLayersMod.raised(part, leggings, mobHead)) {
                pieces |= 1 << part.ordinal();
                hide(state, part);
            }
        }
        raised.maple$raise(shape, pieces);
    }

    private static boolean shown(AvatarRenderState state, Part part) {
        return switch (part) {
            case HAT -> state.showHat;
            case JACKET -> state.showJacket;
            case RIGHT_SLEEVE -> state.showRightSleeve;
            case LEFT_SLEEVE -> state.showLeftSleeve;
            case RIGHT_PANTS -> state.showRightPants;
            case LEFT_PANTS -> state.showLeftPants;
        };
    }

    private static void hide(AvatarRenderState state, Part part) {
        switch (part) {
            case HAT -> state.showHat = false;
            case JACKET -> state.showJacket = false;
            case RIGHT_SLEEVE -> state.showRightSleeve = false;
            case LEFT_SLEEVE -> state.showLeftSleeve = false;
            case RIGHT_PANTS -> state.showRightPants = false;
            case LEFT_PANTS -> state.showLeftPants = false;
        }
    }

    /** The shape of a skin, or null while it is being built and when the game has no picture of it in the usual size. */
    public static SkinShape shape(Identifier skin, boolean slim) {
        var texture = Minecraft.getInstance().getTextureManager().getTexture(skin);
        Key key = new Key(texture.getTexture(), slim, PvpHooks.skinDepth());
        var known = SHAPES.get(key);
        if (known == null) SHAPES.put(key, known = SkinShape.later(pixels(texture), slim, key.depth));
        return known.getNow(null);
    }

    private static Supplier<int[]> pixels(AbstractTexture texture) {
        if (texture instanceof DynamicTexture loaded) {
            // The game can replace or close this picture at any time, so it is copied now.
            int[] copy = pixels(loaded.getPixels());
            return () -> copy;
        }
        if (!(texture instanceof SimpleTexture file)) return () -> null;
        return () -> {
            try (var in = Minecraft.getInstance().getResourceManager().open(file.resourceId()); NativeImage image = NativeImage.read(in)) {
                return pixels(image);
            } catch (IOException missing) {
                // The game shows its missing texture then, which stays flat.
                return null;
            }
        };
    }

    private static int[] pixels(NativeImage image) {
        return image == null || image.getWidth() != SkinShape.SIZE || image.getHeight() != SkinShape.SIZE ? null : image.getPixels();
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yaw, float pitch) {
        RaisedSkin raised = (RaisedSkin) state;
        SkinShape shape = raised.maple$shape();
        if (shape == null) return;
        PlayerModel model = getParentModel();
        int overlay = LivingEntityRenderer.getOverlayCoords(state, 0);
        for (Part part : Part.values()) if (raised.maple$raised(part))
            submit(pose, collector, state.skin.body().texturePath(), shape.corners(part), limb(model, part), light, overlay);
    }

    private static ModelPart limb(PlayerModel model, Part part) {
        return switch (part) {
            case HAT -> model.head;
            case JACKET -> model.body;
            case RIGHT_SLEEVE -> model.rightArm;
            case LEFT_SLEEVE -> model.leftArm;
            case RIGHT_PANTS -> model.rightLeg;
            case LEFT_PANTS -> model.leftLeg;
        };
    }

    /** Draws the raised sleeve on the arm the game has just drawn in first person. */
    public static void submitSleeve(PoseStack pose, SubmitNodeCollector collector, Identifier skin, SkinShape shape, PlayerModel model, ModelPart arm, int light) {
        submit(pose, collector, skin, shape.corners(arm == model.rightArm ? Part.RIGHT_SLEEVE : Part.LEFT_SLEEVE), arm, light, OverlayTexture.NO_OVERLAY);
    }

    private static void submit(PoseStack pose, SubmitNodeCollector collector, Identifier skin, float[] corners, ModelPart limb, int light, int overlay) {
        if (corners.length == 0) return;
        pose.pushPose();
        limb.translateAndRotate(pose);
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(skin), (at, out) -> Corners.draw(at, out, corners, light, overlay));
        pose.popPose();
    }
}
