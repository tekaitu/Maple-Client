package dev.mapleclient.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;

/** Mixes the last picture into the one on the screen: one pass over the screen and one copy back for each frame. */
public final class MotionBlur {
    // The picture has 8 bits per colour. Without a smallest step, rounding would leave the end of every trail on the screen.
    private static final String MIX = """
        void main() {
            vec4 now = texture(first, at);
            vec3 left = texture(second, at).rgb - now.rgb;
            vec3 kept = min(abs(left) * values.x, max(abs(left) - 1.0 / 255.0, 0.0));
            color = vec4(now.rgb + sign(left) * kept, now.a);
        }
        """;
    private static ScreenPass pass;
    private ScreenPass.Picture last, next;

    /** @param keep how much of the last picture stays; 0 starts anew */
    public void apply(RenderTarget screen, float keep) {
        if (last == null || last.width != screen.width || last.height != screen.height) {
            close();
            last = new ScreenPass.Picture(screen.width, screen.height);
            next = new ScreenPass.Picture(screen.width, screen.height);
            keep = 0;
        }
        if (keep <= 0) {
            ScreenPass.copy(screen.frameBufferId, last.framebuffer, screen.width, screen.height);
            return;
        }
        if (pass == null) pass = new ScreenPass(MIX);
        pass.draw(next.framebuffer, screen.width, screen.height, screen.getColorTextureId(), last.texture, keep, 0, 0, 0);
        ScreenPass.copy(next.framebuffer, screen.frameBufferId, screen.width, screen.height);
        ScreenPass.Picture shown = next;
        next = last;
        last = shown;
    }

    /** Gives the memory back. */
    public void close() {
        if (last == null) return;
        last.close();
        next.close();
        last = next = null;
    }
}
