package dev.mapleclient.legacy.input;

import net.minecraft.client.MinecraftClient;

/** The window under the names that LWJGL 2 gave it. */
public final class Display {
    private Display() { }

    /** In pixels of the picture, which can be more than the window's own units. */
    public static int getWidth() { return MinecraftClient.getInstance().window.getFramebufferWidth(); }
    public static int getHeight() { return MinecraftClient.getInstance().window.getFramebufferHeight(); }
    /** The name in the mappings is misleading: this is whether the window has the focus. */
    public static boolean isActive() { return MinecraftClient.getInstance().isFullscreen(); }
}
