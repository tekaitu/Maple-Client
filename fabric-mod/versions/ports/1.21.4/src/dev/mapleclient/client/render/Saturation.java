package dev.mapleclient.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;

/** Colour Saturation: moves every colour away from its gray, or towards it. Render thread only. */
public final class Saturation {
    private static final String COLORS = """
        void main() {
            vec4 now = texture(first, at);
            color = vec4(mix(vec3(dot(now.rgb, vec3(0.3, 0.59, 0.11))), now.rgb, values.x), 1.0);
        }
        """;
    private static ScreenPass pass;
    private static ScreenPass.Picture copy;

    private Saturation() { }

    public static void apply(RenderTarget screen, int percent) {
        if (pass == null) pass = new ScreenPass(COLORS);
        if (copy == null || copy.width != screen.width || copy.height != screen.height) {
            if (copy != null) copy.close();
            copy = new ScreenPass.Picture(screen.width, screen.height);
        }
        ScreenPass.copy(screen.frameBufferId, copy.framebuffer, screen.width, screen.height);
        pass.draw(screen.frameBufferId, screen.width, screen.height, copy.texture, 0, percent / 100f, 0, 0, 0);
    }
}
