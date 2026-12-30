package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.input.Display;
import dev.mapleclient.legacy.mod.LegacyBorderless;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.util.Monitor;
import net.minecraft.client.util.VideoMode;
import net.minecraft.client.util.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Borderless Fullscreen: the game changes to fullscreen as usual, but the window covers the screen instead of taking it over. Also Background FPS. */
@Mixin(Window.class)
public abstract class WindowMixin implements LegacyBorderless {
    @Shadow private Monitor field_5188;
    @Shadow private boolean fullscreen;
    @Shadow private boolean currentFullscreen;
    @Shadow private int x;
    @Shadow private int y;
    @Shadow private int width;
    @Shadow private int height;
    @Shadow private void updateWindowRegion() { throw new AssertionError(); }
    @Unique private boolean maple$borderless;

    @Override public void maple$refresh() {
        if (fullscreen && currentFullscreen && maple$borderless != LegacyMods.borderless()) updateWindowRegion();
    }

    /** Zero means that the window is an ordinary one, and the game then remembers its size for later. */
    @Redirect(method = "updateWindowRegion", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwGetWindowMonitor(J)J", remap = false))
    private long maple$covers(long window) { return maple$borderless ? 1 : GLFW.glfwGetWindowMonitor(window); }

    @Redirect(method = "updateWindowRegion", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSetWindowMonitor(JJIIIII)V", remap = false))
    private void maple$cover(long window, long monitor, int left, int top, int w, int h, int rate) {
        if (monitor != 0 && LegacyMods.borderless()) {
            maple$borderless = true;
            GLFW.glfwSetWindowAttrib(window, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
            // A window has no resolution of its own, so it takes the one that the screen has now.
            VideoMode mode = field_5188.getCurrentVideoMode();
            x = field_5188.getViewportX();
            y = field_5188.getViewportY();
            width = mode.method_1668();
            height = mode.method_1669();
            GLFW.glfwSetWindowMonitor(window, 0, x, y, width, height, GLFW.GLFW_DONT_CARE);
            return;
        }
        if (maple$borderless) {
            maple$borderless = false;
            GLFW.glfwSetWindowAttrib(window, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
        }
        GLFW.glfwSetWindowMonitor(window, monitor, left, top, w, h, rate);
    }

    @Inject(method = "method_4509", at = @At("RETURN"), cancellable = true)
    private void maple$background(CallbackInfoReturnable<Integer> cir) {
        int limit = LegacyMods.frameLimit(Display.isActive(), cir.getReturnValueI());
        if (limit != cir.getReturnValueI()) cir.setReturnValue(limit);
    }
}
