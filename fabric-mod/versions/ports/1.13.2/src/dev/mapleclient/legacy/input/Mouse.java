package dev.mapleclient.legacy.input;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

/** The mouse under the names that LWJGL 2 gave it. */
public final class Mouse {
    private Mouse() { }

    public static boolean isButtonDown(int button) {
        return button >= 0 && button <= GLFW.GLFW_MOUSE_BUTTON_LAST && GLFW.glfwGetMouseButton(MinecraftClient.getInstance().window.getHandle(), button) == GLFW.GLFW_PRESS;
    }
}
