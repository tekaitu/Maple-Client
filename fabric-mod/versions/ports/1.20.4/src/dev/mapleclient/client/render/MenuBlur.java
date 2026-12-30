package dev.mapleclient.client.render;

import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

/** Blurs what is on the screen, as the game itself does behind menus since 1.20.5. Works in half the width and height. Render thread only. */
public final class MenuBlur {
    private static final String BLUR = """
        void main() {
            vec4 blurred = vec4(0.0);
            float radius = values.z;
            for (float a = -radius + 0.5; a <= radius; a += 2.0) blurred += texture(first, at + values.xy * a);
            blurred += texture(first, at + values.xy * radius) / 2.0;
            color = blurred / (radius + 0.5);
        }
        """;
    private static final String SHOW = "void main() { color = vec4(texture(first, at).rgb, 1.0); }";
    private static ScreenPass blur, show;
    private static ScreenPass.Picture rows, result;

    private MenuBlur() { }

    public static void draw() {
        var screen = Minecraft.getInstance().getMainRenderTarget();
        int width = Math.max(1, screen.width / 2), height = Math.max(1, screen.height / 2);
        if (blur == null) {
            blur = new ScreenPass(BLUR);
            show = new ScreenPass(SHOW);
        }
        if (result == null || result.width != width || result.height != height) {
            if (result != null) {
                rows.close();
                result.close();
            }
            rows = new ScreenPass.Picture(width, height);
            result = new ScreenPass.Picture(width, height);
        }
        screen.setFilterMode(GL11.GL_LINEAR);
        blur.draw(rows.framebuffer, width, height, screen.getColorTextureId(), 0, 1f / screen.width, 0, 6, 0);
        screen.setFilterMode(GL11.GL_NEAREST);
        blur.draw(result.framebuffer, width, height, rows.texture, 0, 0, 1f / height, 3, 0);
        blur.draw(rows.framebuffer, width, height, result.texture, 0, 1f / width, 0, 2, 0);
        blur.draw(result.framebuffer, width, height, rows.texture, 0, 0, 1f / height, 2, 0);
        show.draw(screen.frameBufferId, screen.width, screen.height, result.texture, 0, 0, 0, 0, 0);
    }
}
