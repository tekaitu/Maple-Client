package dev.mapleclient.client.render;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * Draws one picture from others across its whole area, with a small shader of our own. Up to 1.21.4 every release loads shaders and
 * screen effects in its own way, so this uses OpenGL itself and works the same on all of them.
 *
 * <p>The game remembers which settings it made last, so everything touched here is put back. Render thread only.
 */
public final class ScreenPass implements AutoCloseable {
    /** A picture that can be drawn into. */
    public static final class Picture implements AutoCloseable {
        public final int width, height;
        public int texture, framebuffer;

        public Picture(int width, int height) {
            this.width = width;
            this.height = height;
            int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            framebuffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, before);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        }

        @Override public void close() {
            if (texture == 0) return;
            GL30.glDeleteFramebuffers(framebuffer);
            GL11.glDeleteTextures(texture);
            texture = framebuffer = 0;
        }
    }

    /** This release still runs on the oldest kind of context, and macOS gives that one nothing newer than these shaders. */
    private static final String VERTEX = """
        #version 120
        varying vec2 at;
        void main() {
            at = gl_Vertex.xy * 0.5 + 0.5;
            gl_Position = vec4(gl_Vertex.xy, 0.0, 1.0);
        }
        """;
    private static final String HEAD = """
        #version 120
        #define texture texture2D
        #define color gl_FragColor
        uniform sampler2D first;
        uniform sampler2D second;
        uniform vec4 values;
        varying vec2 at;
        """;
    private static final int[] SWITCHES = {GL11.GL_BLEND, GL11.GL_DEPTH_TEST, GL11.GL_CULL_FACE, GL11.GL_SCISSOR_TEST, GL11.GL_ALPHA_TEST};

    private final int program, values;
    private final boolean[] on = new boolean[SWITCHES.length];
    private final int[] viewport = new int[4];
    private final ByteBuffer mask = org.lwjgl.BufferUtils.createByteBuffer(4);

    /** @param main the body of the shader, which reads {@code first}, {@code second} and {@code values} and writes {@code color} */
    public ScreenPass(String main) {
        int vertex = compile(GL20.GL_VERTEX_SHADER, VERTEX), fragment = compile(GL20.GL_FRAGMENT_SHADER, HEAD + main);
        program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vertex);
        GL20.glAttachShader(program, fragment);
        GL20.glLinkProgram(program);
        GL20.glDeleteShader(vertex);
        GL20.glDeleteShader(fragment);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("Maple's screen shader: " + GL20.glGetProgramInfoLog(program));
        int before = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "first"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "second"), 1);
        GL20.glUseProgram(before);
        values = GL20.glGetUniformLocation(program, "values");
    }

    private static int compile(int kind, String source) {
        int shader = GL20.glCreateShader(kind);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException("Maple's screen shader: " + GL20.glGetShaderInfoLog(shader));
        return shader;
    }

    /** @param second another texture, or 0 */
    public void draw(int framebuffer, int width, int height, int first, int second, float x, float y, float z, float w) {
        int programBefore = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int drawBefore = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), readBefore = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int unitBefore = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
        for (int i = 0; i < SWITCHES.length; i++) if (on[i] = GL11.glIsEnabled(SWITCHES[i])) GL11.glDisable(SWITCHES[i]);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int secondBefore = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        if (second != 0) GL11.glBindTexture(GL11.GL_TEXTURE_2D, second);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int firstBefore = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, first);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GL11.glViewport(0, 0, width, height);
        GL11.glDepthMask(false);
        GL11.glColorMask(true, true, true, true);
        GL20.glUseProgram(program);
        GL20.glUniform4f(values, x, y, z, w);

        // One triangle that is larger than the picture.
        GL11.glBegin(GL11.GL_TRIANGLES);
        GL11.glVertex2f(-1, -1);
        GL11.glVertex2f(3, -1);
        GL11.glVertex2f(-1, 3);
        GL11.glEnd();

        GL20.glUseProgram(programBefore);
        GL11.glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
        GL11.glDepthMask(depthMask);
        GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawBefore);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readBefore);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, firstBefore);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, secondBefore);
        GL13.glActiveTexture(unitBefore);
        for (int i = 0; i < SWITCHES.length; i++) if (on[i]) GL11.glEnable(SWITCHES[i]);
    }

    /** Copies a picture of the same size. */
    public static void copy(int from, int to, int width, int height) {
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        boolean clip = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (clip) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to);
        GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        if (clip) GL11.glEnable(GL11.GL_SCISSOR_TEST);
    }

    @Override public void close() {
        GL20.glDeleteProgram(program);
    }
}
