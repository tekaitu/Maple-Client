package dev.mapleclient.legacy.mod;

import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/** Mixes the last picture into the one on the screen: one pass over the screen and one copy back for each frame. */
final class LegacyMotionBlur {
    private static final String VERTEX = "#version 110\n"
        + "varying vec2 at;\n"
        + "void main() { gl_Position = vec4(gl_Vertex.xy, 0.0, 1.0); at = gl_Vertex.xy * 0.5 + 0.5; }\n";
    private static final String FRAGMENT = "#version 110\n"
        + "uniform sampler2D now, last;\n"
        + "uniform float keep;\n"
        + "varying vec2 at;\n"
        + "void main() {\n"
        + "    vec4 color = texture2D(now, at);\n"
        + "    vec3 left = texture2D(last, at).rgb - color.rgb;\n"
        // The picture has 8 bits per colour. Without a smallest step, rounding would leave the end of every trail on the screen.
        + "    vec3 kept = min(abs(left) * keep, max(abs(left) - 1.0 / 255.0, 0.0));\n"
        + "    gl_FragColor = vec4(color.rgb + sign(left) * kept, color.a);\n"
        + "}\n";

    private Framebuffer last, next;
    private int program, amount;
    private boolean broken;

    /** @param keep how much of the last picture stays; 0 starts anew */
    void apply(float keep) {
        if (broken || !GLX.supportsFbo() || !GLX.shadersSupported || !load()) return;
        Framebuffer screen = MinecraftClient.getInstance().getFramebuffer();
        int width = screen.textureWidth, height = screen.textureHeight;
        if (last == null || last.textureWidth != width || last.textureHeight != height) {
            close();
            last = new Framebuffer(width, height, false);
            next = new Framebuffer(width, height, false);
            screen.bind(true);
            keep = 0;
        }
        if (keep <= 0) {
            copy(last, width, height);
            return;
        }
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), alpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        GlStateManager.disableBlend();
        GlStateManager.disableDepthTest();
        GlStateManager.disableAlphaTest();
        GlStateManager.disableCull();
        next.bind(true);
        GLX.gl20UseProgram(program);
        GL20.glUniform1f(amount, keep);
        GlStateManager.activeTexture(GLX.textureUnit + 2);
        GlStateManager.bindTexture(last.colorAttachment);
        GlStateManager.activeTexture(GLX.textureUnit);
        GlStateManager.bindTexture(screen.colorAttachment);
        GL11.glBegin(GL11.GL_TRIANGLES);
        GL11.glVertex2f(-1, -1);
        GL11.glVertex2f(3, -1);
        GL11.glVertex2f(-1, 3);
        GL11.glEnd();
        GLX.gl20UseProgram(0);
        // The result is what is drawn to now, so it can be copied from there.
        copy(screen, width, height);
        GlStateManager.activeTexture(GLX.textureUnit + 2);
        GlStateManager.bindTexture(0);
        GlStateManager.activeTexture(GLX.textureUnit);
        if (blend) GlStateManager.enableBlend();
        if (depth) GlStateManager.enableDepthTest();
        if (alpha) GlStateManager.enableAlphaTest();
        if (cull) GlStateManager.enableCull();
        screen.bind(true);
        Framebuffer shown = next;
        next = last;
        last = shown;
    }

    /** Copies what is drawn to now. */
    private static void copy(Framebuffer to, int width, int height) {
        GlStateManager.bindTexture(to.colorAttachment);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        GlStateManager.bindTexture(0);
    }

    /** Gives the memory back. */
    void close() {
        if (last == null) return;
        last.delete();
        next.delete();
        last = next = null;
    }

    private boolean load() {
        if (program != 0) return true;
        try {
            int made = GL20.glCreateProgram(), vertex = shader(GL20.GL_VERTEX_SHADER, VERTEX), fragment = shader(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
            GL20.glAttachShader(made, vertex);
            GL20.glAttachShader(made, fragment);
            GL20.glLinkProgram(made);
            GL20.glDeleteShader(vertex);
            GL20.glDeleteShader(fragment);
            if (GL20.glGetProgrami(made, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException(GL20.glGetProgramInfoLog(made, 1000));
            GLX.gl20UseProgram(made);
            GL20.glUniform1i(GL20.glGetUniformLocation(made, "now"), 0);
            GL20.glUniform1i(GL20.glGetUniformLocation(made, "last"), 2);
            GLX.gl20UseProgram(0);
            amount = GL20.glGetUniformLocation(made, "keep");
            program = made;
            return true;
        } catch (RuntimeException error) { // also when the graphics card has no OpenGL 2.0
            broken = true;
            LogManager.getLogger("Maple").warn("Motion Blur is not available; the game keeps its own look", error);
            return false;
        }
    }

    private static int shader(int kind, String source) {
        int shader = GL20.glCreateShader(kind);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 1000));
        return shader;
    }
}
