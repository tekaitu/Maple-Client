package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.ScreenManager;
import com.mojang.blaze3d.platform.Window;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.BorderlessWindow;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Borderless Fullscreen: the game changes to fullscreen as usual, but the window covers the screen instead of taking it over. */
@Mixin(Window.class)
public abstract class WindowMixin implements BorderlessWindow {
    @Shadow @Final private ScreenManager screenManager;
    @Shadow private boolean fullscreen;
    @Shadow private boolean actuallyFullscreen;
    @Shadow private int x;
    @Shadow private int y;
    @Shadow private int width;
    @Shadow private int height;
    @Shadow private void setMode() { throw new AssertionError(); }
    @Unique private boolean maple$borderless;

    @Override public boolean maple$borderless() { return maple$borderless; }

    @Override public void maple$refresh() {
        if (fullscreen && actuallyFullscreen && maple$borderless != PvpHooks.borderless()) setMode();
    }

    /** Zero means that the window is an ordinary one, and the game then remembers its size for later. */
    @Redirect(method = "setMode", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwGetWindowMonitor(J)J", remap = false), require = 0)
    private long maple$covers(long window) { return maple$borderless ? 1 : GLFW.glfwGetWindowMonitor(window); }

    @Redirect(method = "setMode", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSetWindowMonitor(JJIIIII)V", remap = false), require = 0)
    private void maple$cover(long window, long monitor, int left, int top, int w, int h, int rate) {
        Monitor screen = monitor != 0 && PvpHooks.borderless() ? screenManager.getMonitor(monitor) : null;
        if (screen != null) {
            maple$borderless = true;
            GLFW.glfwSetWindowAttrib(window, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
            // A window has no resolution of its own, so it takes the one that the screen has now.
            var mode = screen.getCurrentMode();
            x = screen.getX();
            y = screen.getY();
            width = mode.getWidth();
            height = mode.getHeight();
            GLFW.glfwSetWindowMonitor(window, 0, x, y, width, height, GLFW.GLFW_DONT_CARE);
            return;
        }
        if (maple$borderless) {
            maple$borderless = false;
            GLFW.glfwSetWindowAttrib(window, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
        }
        GLFW.glfwSetWindowMonitor(window, monitor, left, top, w, h, rate);
    }
}
