package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.theme.Brand;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.security.SecureRandom;
import java.util.UUID;

/**
 * The Maple leaf in front of the name of a player who is using Maple. Minecraft 1.8.9 has no fonts of our own, so the leaf is a
 * character that only the text renderer mixin understands: the tab list and the nametag then measure and place it like a letter.
 *
 * <p>The characters are chosen again at every start, and are removed from the names a server sends, so that a server can't put the leaf
 * in front of a name itself. Render thread only.
 */
public final class LegacyLeaf {
    private static final MapleRank[] RANKS = MapleRank.values();
    /** One character for each rank, then the one for yourself. */
    private static final int KINDS = RANKS.length + 1;
    private static final char FIRST = (char) (0xE000 + new SecureRandom().nextInt(0xF8FF - 0xE000 - KINDS));
    /** Size of the picture and the room it takes, as in Maple's font on newer versions. */
    private static final int SIZE = 9, ADVANCE = 10;
    private static final String[] PREFIX = new String[KINDS];
    static { for (int i = 0; i < KINDS; i++) PREFIX[i] = String.valueOf((char) (FIRST + i)); }

    /** 0: not loaded yet, -1: can't be loaded. */
    private static int texture;

    private LegacyLeaf() { }

    /** The name as the tab list and the nametag show it. */
    public static String decorate(String name, UUID player) {
        if (name == null || player == null) return name;
        String clean = clean(name);
        if (player.equals(MinecraftClient.getInstance().getSession().getProfile().getId())) return PREFIX[KINDS - 1] + clean;
        return MapleIdentity.isVerified(player) ? PREFIX[MaplePlatformState.rankFor(player).ordinal()] + clean : clean;
    }

    private static String clean(String name) {
        for (int i = 0; i < name.length(); i++) {
            if (!is(name.charAt(i))) continue;
            StringBuilder kept = new StringBuilder(name.length());
            for (int j = 0; j < name.length(); j++) if (!is(name.charAt(j))) kept.append(name.charAt(j));
            return kept.toString();
        }
        return name;
    }

    public static boolean is(char c) { return c >= FIRST && c < FIRST + KINDS; }

    public static int width() { return ADVANCE; }

    /** Draws the leaf where the text renderer would draw a letter. The caller sets its color again. */
    public static float draw(char c, float x, float y, float alpha) {
        if (texture == 0) texture = load();
        if (texture < 0) return ADVANCE;
        int color = c - FIRST < RANKS.length ? RANKS[c - FIRST].argb() : Brand.MAIN;
        GlStateManager.bindTexture(texture);
        GlStateManager.color((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, alpha);
        float top = y - 1;
        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        GL11.glTexCoord2f(0, 0);
        GL11.glVertex3f(x, top, 0);
        GL11.glTexCoord2f(0, 1);
        GL11.glVertex3f(x, top + SIZE, 0);
        GL11.glTexCoord2f(1, 0);
        GL11.glVertex3f(x + SIZE, top, 0);
        GL11.glTexCoord2f(1, 1);
        GL11.glVertex3f(x + SIZE, top + SIZE, 0);
        GL11.glEnd();
        return ADVANCE;
    }

    /** The white leaf with a smaller copy for every size, so that it stays smooth on a nametag far away. */
    private static int load() {
        BufferedImage image;
        try (InputStream in = LegacyLeaf.class.getResourceAsStream("/assets/maple_core/textures/font/maple_brand.png")) {
            image = in == null ? null : ImageIO.read(in);
        } catch (IOException e) {
            image = null;
        }
        if (image == null || image.getWidth() != image.getHeight() || Integer.bitCount(image.getWidth()) != 1) return -1;
        int size = image.getWidth();
        int[] alpha = new int[size * size];
        for (int i = 0; i < alpha.length; i++) alpha[i] = image.getRGB(i % size, i / size) >>> 24;
        int id = GL11.glGenTextures();
        GlStateManager.bindTexture(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, -0.5F);
        for (int level = 0; ; level++, size /= 2) {
            IntBuffer pixels = BufferUtils.createIntBuffer(size * size);
            for (int a : alpha) pixels.put(a << 24 | 0xFFFFFF);
            pixels.flip();
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, level, GL11.GL_RGBA8, size, size, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            if (size == 1) return id;
            int half = size / 2;
            int[] smaller = new int[half * half];
            for (int i = 0; i < smaller.length; i++) {
                int at = i / half * 2 * size + i % half * 2;
                smaller[i] = (alpha[at] + alpha[at + 1] + alpha[at + size] + alpha[at + size + 1] + 2) / 4;
            }
            alpha = smaller;
        }
    }
}
