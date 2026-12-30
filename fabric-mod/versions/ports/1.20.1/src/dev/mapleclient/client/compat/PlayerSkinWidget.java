package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.function.Supplier;

/** The player as a figure that can be turned with the mouse. The game has a widget like this since 1.20.2. */
public final class PlayerSkinWidget extends AbstractWidget {
    /** Blocks from the feet to above the head, and what stays free below the feet. */
    private static final float TALL = 2.125f, FREE = 0.0625f, TURN = 2.5f, MAX_TILT = 50;
    private final EntityModelSet models;
    private PlayerModel<AbstractClientPlayer> wide, slim;
    private final Supplier<PlayerSkin> skin;
    private float tilt = -5, turn = 30;

    public PlayerSkinWidget(int width, int height, EntityModelSet models, Supplier<PlayerSkin> skin) {
        super(0, 0, width, height, CommonComponents.EMPTY);
        this.skin = skin;
        this.models = models;
    }

    /** The first page opens while Minecraft still loads, before there are any models: they are made when the figure is first drawn. */
    private PlayerModel<AbstractClientPlayer> model(boolean narrow) {
        if (wide == null) {
            wide = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
            wide.young = slim.young = false;
        }
        return narrow ? slim : wide;
    }

    @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
        PlayerSkin worn = skin.get();
        var model = model(worn.model() == PlayerSkin.Model.SLIM);
        float size = getHeight() / TALL;
        var pose = g.pose();
        g.flush();
        Lighting.setupForEntityInInventory();
        pose.pushPose();
        pose.translate(getX() + getWidth() / 2f, getY() + getHeight(), 100);
        pose.scale(size, size, size);
        pose.translate(0, -FREE - TALL / 2, 0);
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.translate(0, TALL / 2, 0);
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        // Models are built looking the other way, with their middle 1.5 blocks above the feet.
        pose.mulPoseMatrix(new Matrix4f().scaling(1, 1, -1));
        pose.translate(0, -1.5f, 0);
        model.renderToBuffer(pose, g.bufferSource().getBuffer(model.renderType(worn.texture())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        pose.popPose();
        g.flush();
        Lighting.setupFor3DItems();
    }

    @Override protected void onDrag(double x, double y, double dx, double dy) {
        tilt = Mth.clamp(tilt - (float) dy * TURN, -MAX_TILT, MAX_TILT);
        turn += (float) dx * TURN;
    }

    @Override public void playDownSound(SoundManager sounds) { }
    @Override protected void updateWidgetNarration(NarrationElementOutput out) { }
    @Override public boolean isActive() { return false; }
    @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }
}
