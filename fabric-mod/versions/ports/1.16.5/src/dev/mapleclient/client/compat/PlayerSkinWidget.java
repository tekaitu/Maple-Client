package dev.mapleclient.client.compat;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Vector3f;
// not on this release
import dev.mapleclient.client.compat.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
// not on this release
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.util.Mth;
import com.mojang.math.Matrix4f;

import java.util.function.Supplier;

/** The player as a figure that can be turned with the mouse. The game has a widget like this since 1.20.2. */
public final class PlayerSkinWidget extends AbstractWidget {
    /** Blocks from the feet to above the head, and what stays free below the feet. */
    private static final float TALL = 2.125f, FREE = 0.0625f, TURN = 2.5f, MAX_TILT = 50;
    private PlayerModel<AbstractClientPlayer> wide, slim;
    private final Supplier<PlayerSkin> skin;
    private float tilt = -5, turn = 30;

    public PlayerSkinWidget(int width, int height, Supplier<PlayerSkin> skin) {
        super(0, 0, width, height, new net.minecraft.network.chat.TextComponent(""));
        this.skin = skin;
    }

    /** The first page opens while Minecraft still loads, before there are any models: they are made when the figure is first drawn. */
    private PlayerModel<AbstractClientPlayer> model(boolean narrow) {
        if (wide == null) {
            wide = new PlayerModel<>(0, false);
            slim = new PlayerModel<>(0, true);
            wide.young = slim.young = false;
        }
        return narrow ? slim : wide;
    }

    @Override public void renderButton(com.mojang.blaze3d.vertex.PoseStack maplePose, int mouseX, int mouseY, float delta) { GuiGraphics g = GuiGraphics.of(maplePose); renderWidget(g, mouseX, mouseY, delta); g.flush(); } public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
        PlayerSkin worn = skin.get();
        var model = model(worn.model() == PlayerSkin.Model.SLIM);
        float size = getHeight() / TALL;
        var pose = g.pose();
        g.flush();
        // The light of blocks in the inventory comes from the front, as that on the figure does in newer releases.
        Lighting.setupFor3DItems();
        pose.pushPose();
        pose.translate(this.x + getWidth() / 2f, this.y + getHeight(), 100);
        pose.scale(size, size, size);
        pose.translate(0, -FREE - TALL / 2, 0);
        pose.mulPose(Vector3f.XP.rotationDegrees(tilt));
        pose.translate(0, TALL / 2, 0);
        pose.mulPose(Vector3f.YP.rotationDegrees(turn));
        // Models are built looking the other way, with their middle 1.5 blocks above the feet.
        pose.last().pose().multiply(Matrix4f.createScaleMatrix(1, 1, -1));
        pose.translate(0, -1.5f, 0);
        model.renderToBuffer(pose, g.bufferSource().getBuffer(model.renderType(worn.texture())), 15728880, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        pose.popPose();
        g.flush();
        Lighting.setupFor3DItems();
    }

    @Override protected void onDrag(double x, double y, double dx, double dy) {
        tilt = Mth.clamp(tilt - (float) dy * TURN, -MAX_TILT, MAX_TILT);
        turn += (float) dx * TURN;
    }

    public void setPosition(int left, int top) { x = left; y = top; }

    @Override public void playDownSound(SoundManager sounds) { }
    @Override public boolean changeFocus(boolean forward) { return false; }
}
