package dev.mapleclient.legacy.input;

import net.minecraft.client.MinecraftClient;

/** The size of the screen in the units that menus are drawn in. The game worked it out in a class like this one until 1.12. */
public final class Window {
    private final net.minecraft.client.util.Window window;

    public Window(MinecraftClient game) { window = game.window; }

    public int getWidth() { return window.getScaledWidth(); }
    public int getHeight() { return window.getScaledHeight(); }
    public int getScaleFactor() { return (int) window.getScaleFactor(); }
}
