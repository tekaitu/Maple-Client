package dev.mapleclient.legacy.input;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

/** The keyboard under the names that LWJGL 2 gave it, with GLFW's numbers. Minecraft moved to LWJGL 3 in 1.13. */
public final class Keyboard {
    /** GLFW has no key 0 either. */
    public static final int KEY_NONE = 0;
    public static final int KEY_SPACE = GLFW.GLFW_KEY_SPACE, KEY_B = GLFW.GLFW_KEY_B, KEY_C = GLFW.GLFW_KEY_C, KEY_J = GLFW.GLFW_KEY_J, KEY_K = GLFW.GLFW_KEY_K,
        KEY_V = GLFW.GLFW_KEY_V, KEY_X = GLFW.GLFW_KEY_X, KEY_ESCAPE = GLFW.GLFW_KEY_ESCAPE, KEY_RETURN = GLFW.GLFW_KEY_ENTER, KEY_NUMPADENTER = GLFW.GLFW_KEY_KP_ENTER,
        KEY_TAB = GLFW.GLFW_KEY_TAB, KEY_BACK = GLFW.GLFW_KEY_BACKSPACE, KEY_DELETE = GLFW.GLFW_KEY_DELETE, KEY_UP = GLFW.GLFW_KEY_UP, KEY_DOWN = GLFW.GLFW_KEY_DOWN,
        KEY_F3 = GLFW.GLFW_KEY_F3, KEY_LSHIFT = GLFW.GLFW_KEY_LEFT_SHIFT, KEY_RSHIFT = GLFW.GLFW_KEY_RIGHT_SHIFT, KEY_LCONTROL = GLFW.GLFW_KEY_LEFT_CONTROL,
        KEY_RCONTROL = GLFW.GLFW_KEY_RIGHT_CONTROL, KEY_LMENU = GLFW.GLFW_KEY_LEFT_ALT, KEY_RMENU = GLFW.GLFW_KEY_RIGHT_ALT;

    private Keyboard() { }

    public static boolean isKeyDown(int key) {
        return key >= GLFW.GLFW_KEY_SPACE && key <= GLFW.GLFW_KEY_LAST && GLFW.glfwGetKey(MinecraftClient.getInstance().window.getHandle(), key) == GLFW.GLFW_PRESS;
    }

    public static void enableRepeatEvents(boolean on) { MinecraftClient.getInstance().keyboard.setRepeatEvents(on); }
    public static String clipboard() { return MinecraftClient.getInstance().keyboard.getClipboard(); }
    public static void setClipboard(String text) { MinecraftClient.getInstance().keyboard.setClipboard(text); }
}
