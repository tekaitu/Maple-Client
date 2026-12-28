package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.input.InputState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.legacy.ui.LegacyKeys;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.Window;
import org.lwjgl.input.Mouse;

/** Keyboard and mouse state on Minecraft 1.8.9, asked of LWJGL 2 directly so nothing can get stuck. */
final class LegacyInput implements InputState {
    @Override public double mouseX() { return Mouse.getX() / (double) scale(); }
    @Override public double mouseY() { return (MinecraftClient.getInstance().height - Mouse.getY() - 1) / (double) scale(); }
    private static int scale() { return new Window(MinecraftClient.getInstance()).getScaleFactor(); }

    @Override public boolean isMouseDown(int button) { return button >= 0 && button < Mouse.getButtonCount() && Mouse.isButtonDown(button); }
    @Override public boolean isKeyDown(int key) { return LegacyKeys.isDown(key); }

    @Override public int modifiers() {
        return (isKeyDown(Keys.LEFT_SHIFT) || isKeyDown(Keys.RIGHT_SHIFT) ? Keys.MOD_SHIFT : 0)
            | (isKeyDown(Keys.LEFT_CONTROL) || isKeyDown(Keys.RIGHT_CONTROL) ? Keys.MOD_CONTROL : 0)
            | (isKeyDown(Keys.LEFT_ALT) || isKeyDown(Keys.RIGHT_ALT) ? Keys.MOD_ALT : 0);
    }

    /** Movement and scroll reach 1.8.9 screens as events; no widget asks for them. */
    @Override public double mouseDeltaX() { return 0; }
    @Override public double mouseDeltaY() { return 0; }
    @Override public double scrollX() { return 0; }
    @Override public double scrollY() { return 0; }
}
