package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.texture.NativeImageBackedTexture;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;

/** Maple's dark backdrop, behind its pages while no world is open, as on newer versions. A small copy: it is soft light without edges. */
final class LegacyBackdrop {
    private static final String IMAGE = "/assets/maple_legacy/backdrop.png";
    private static final int WIDTH = 320, HEIGHT = 180;
    private static int texture = -1;

    private LegacyBackdrop() { }

    /** Covers the screen and keeps the shape of the image. */
    static void draw(int width, int height) {
        if (texture < 0) texture = load();
        float w = Math.max(width, height * WIDTH / (float) HEIGHT), h = w * HEIGHT / WIDTH;
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.disableBlend();
        GlStateManager.bindTexture(texture);
        DrawableHelper.drawTexture(0, 0, (w - width) / 2f, (h - height) / 2f, width, height, w, h);
    }

    private static int load() {
        try (InputStream in = LegacyBackdrop.class.getResourceAsStream(IMAGE)) {
            int id = new NativeImageBackedTexture(ImageIO.read(in)).getGlId();
            GlStateManager.bindTexture(id);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            return id;
        } catch (IOException broken) {
            throw new IllegalStateException(IMAGE + " can't be read", broken);
        }
    }
}
