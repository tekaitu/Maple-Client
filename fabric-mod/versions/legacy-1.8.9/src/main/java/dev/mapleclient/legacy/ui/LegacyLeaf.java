package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.identity.NameMarks;
import dev.mapleclient.core.render.ImageScaler;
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
 * The Maple leaf, in the colour of the rank, in front of the name of a player who is using Maple. Minecraft 1.8.9 has no fonts of our own, so it is a
 * character that only the text renderer mixin understands: the tab list and the nametag then measure and place it like a letter.
 *
 * <p>The characters are chosen again at every start, and are removed from the names a server sends, so that a server can't put the leaf
 * in front of a name itself. Render thread only.
 */
public final class LegacyLeaf {
    /** One character for each mark. */
    private static final int KINDS = NameMarks.COUNT;
    private static final char FIRST = (char) (0xE000 + new SecureRandom().nextInt(0xF8FF - 0xE000 - KINDS));
    /** Size of the picture and the room it takes, as in Maple's font on newer versions. */
    private static final int SIZE = 9, ADVANCE = 10;
    private static final String[] PREFIX = new String[KINDS];
    static { for (int i = 0; i < KINDS; i++) PREFIX[i] = String.valueOf((char) (FIRST + i)); }

    /** Height of the picture the marks are taken from. It gets a smaller copy for every size. */
    private static final int PIXELS = 64;
    /** One texture for each mark, 0 while it hasn't been needed. */
    private static final int[] TEXTURES = new int[KINDS];
    private static BufferedImage sheet;
    private static boolean broken;

    private LegacyLeaf() { }

    /** The name as the tab list and the nametag show it. */
    public static String decorate(String name, UUID player) {
        if (name == null || player == null) return name;
        String clean = clean(name);
        boolean local = isLocalPlayer(player);
        if (!local && !MapleIdentity.isVerified(player)) return clean;
        return PREFIX[(local ? MaplePlatformState.rankForLocal() : MaplePlatformState.rankFor(player)).ordinal()] + clean;
    }

    /** Whether this player's name carries a mark: yourself, and players who are using Maple now. */
    public static boolean isMarked(UUID player) { return isLocalPlayer(player) || MapleIdentity.isVerified(player); }

    /** On a server without online mode your id is another one there than in your account. */
    private static boolean isLocalPlayer(UUID player) {
        MinecraftClient game = MinecraftClient.getInstance();
        return player.equals(game.getSession().getProfile().getId()) || game.player != null && player.equals(game.player.getUuid());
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
        int mark = c - FIRST;
        if (TEXTURES[mark] == 0 && !broken) TEXTURES[mark] = load(mark);
        if (TEXTURES[mark] == 0) return ADVANCE;
        GlStateManager.bindTexture(TEXTURES[mark]);
        GlStateManager.color(1, 1, 1, alpha);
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

    /** One mark with a smaller copy for every size, so that it stays smooth on a nametag far away. */
    private static int load(int mark) {
        if (sheet == null) {
            try (InputStream in = LegacyLeaf.class.getResourceAsStream("/assets/maple_core/textures/font/marks_" + PIXELS + ".png")) {
                sheet = in == null ? null : ImageIO.read(in);
            } catch (IOException e) {
                sheet = null;
            }
            broken = sheet == null || sheet.getWidth() != KINDS * PIXELS || sheet.getHeight() != PIXELS;
            if (broken) return 0;
        }
        int size = PIXELS;
        int[] argb = sheet.getRGB(mark * size, 0, size, size, null, 0, size);
        int id = GL11.glGenTextures();
        GlStateManager.bindTexture(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, -0.5F);
        for (int level = 0; ; level++, size /= 2) {
            IntBuffer pixels = BufferUtils.createIntBuffer(size * size);
            pixels.put(argb).flip();
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, level, GL11.GL_RGBA8, size, size, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            if (size == 1) return id;
            argb = ImageScaler.resize(argb, size, size, size / 2, size / 2);
        }
    }
}
