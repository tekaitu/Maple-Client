package dev.mapleclient.legacy.ui;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.entity.PlayerModelPart;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.texture.PlayerSkinProvider;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;

import java.util.Set;
import java.util.UUID;

/** The player with their own skin where there is no world, and so no player entity: on the title screen. */
final class LegacyPlayerPreview {
    private static final float PIXEL = 0.0625f;
    /** From the top of the head to the feet, in blocks, and how far down the feet are from the model's origin. */
    private static final float TALL = 2f, FEET = 1.5f;

    private Identifier skin;
    private boolean slim;
    private PlayerEntityModel model;

    LegacyPlayerPreview() {
        MinecraftClient game = MinecraftClient.getInstance();
        GameProfile profile = game.getSession().getProfile();
        UUID id = PlayerEntity.getUuidFromProfile(profile);
        skin = DefaultSkinHelper.getTexture(id);
        slim = "slim".equals(DefaultSkinHelper.getModel(id));
        // The game looks the skin up in the background and answers on its own thread; until then the default skin shows.
        game.getSkinProvider().loadProfileSkin(profile, new PlayerSkinProvider.class_1890() {
            @Override public void method_7047(MinecraftProfileTexture.Type type, Identifier texture, MinecraftProfileTexture source) {
                if (type != MinecraftProfileTexture.Type.SKIN) return;
                skin = texture;
                slim = "slim".equals(source.getMetadata("model"));
                model = null;
            }
        }, true);
    }

    /** Standing in the rectangle and looking at the pointer. */
    void draw(Rect place, int mouseX, int mouseY) {
        if (model == null) model = new PlayerEntityModel(0f, slim);
        float size = place.h() * 0.92f / TALL, headY = place.y() + place.h() * 0.04f + size * 0.25f;
        float yaw = (float) Math.toDegrees(Math.atan((place.centerX() - mouseX) / 90.0)), pitch = (float) Math.toDegrees(Math.atan((mouseY - headY) / 120.0));
        pose(yaw * 0.4f, pitch * 0.2f);

        GlStateManager.enableDepthTest();
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableColorMaterial();
        GlStateManager.enableTexture();
        GlStateManager.enableAlphaTest();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.pushMatrix();
        GlStateManager.translate(place.centerX(), place.y() + place.h() * 0.96f - FEET * size, 100f);
        // Minecraft's light for the world, from the front. The inventory turns it to the side, which leaves the face dark.
        GlStateManager.pushMatrix();
        GlStateManager.scale(-size, size, size);
        GlStateManager.rotate(180f, 0f, 0f, 1f);
        DiffuseLighting.enableNormally();
        GlStateManager.popMatrix();
        GlStateManager.scale(size, size, -size);
        GlStateManager.rotate(yaw * 0.3f, 0f, 1f, 0f);
        MinecraftClient.getInstance().getTextureManager().bindTexture(skin);
        for (ModelPart part : new ModelPart[] {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg}) part.render(PIXEL);
        GlStateManager.enableBlend();
        Set<PlayerModelPart> worn = MinecraftClient.getInstance().options.getEnabledPlayerModelParts();
        layer(worn, PlayerModelPart.HAT, model.hat);
        layer(worn, PlayerModelPart.JACKET, model.jacket);
        layer(worn, PlayerModelPart.RIGHT_SLEEVE, model.rightSleeve);
        layer(worn, PlayerModelPart.LEFT_SLEEVE, model.leftSleeve);
        layer(worn, PlayerModelPart.RIGHT_PANTS_LEG, model.rightPants);
        layer(worn, PlayerModelPart.LEFT_PANTS_LEG, model.leftPants);
        GlStateManager.popMatrix();
        DiffuseLighting.disable();
        GlStateManager.disableColorMaterial();
        GlStateManager.disableRescaleNormal();
    }

    private static void layer(Set<PlayerModelPart> worn, PlayerModelPart which, ModelPart part) { if (worn.contains(which)) part.render(PIXEL); }

    private void pose(float yaw, float pitch) {
        turn(model.head, yaw, pitch);
        turn(model.hat, yaw, pitch);
        // Arms slightly off the body, as when standing still in the game.
        model.rightArm.posZ = model.rightSleeve.posZ = 0.06f;
        model.leftArm.posZ = model.leftSleeve.posZ = -0.06f;
    }

    private static void turn(ModelPart part, float yaw, float pitch) {
        part.posY = (float) Math.toRadians(yaw);
        part.posX = (float) Math.toRadians(pitch);
    }

    /** The face, {@code size} by {@code size}. */
    void face(int x, int y, int size) {
        MinecraftClient game = MinecraftClient.getInstance();
        game.getTextureManager().bindTexture(skin);
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
        DrawableHelper.drawTexture(x, y, 8f, 8f, 8, 8, size, size, 64f, 64f);
        if (game.options.getEnabledPlayerModelParts().contains(PlayerModelPart.HAT)) DrawableHelper.drawTexture(x, y, 40f, 8f, 8, 8, size, size, 64f, 64f);
    }
}
