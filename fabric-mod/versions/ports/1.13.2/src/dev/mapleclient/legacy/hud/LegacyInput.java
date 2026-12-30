package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.input.InputState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.legacy.input.Mouse;
import dev.mapleclient.legacy.input.OldInput;
import dev.mapleclient.legacy.ui.LegacyKeys;

/** Keyboard and mouse state, asked of GLFW directly so nothing can get stuck. */
final class LegacyInput implements InputState {
    @Override public double mouseX() { return OldInput.pointerX(); }
    @Override public double mouseY() { return OldInput.pointerY(); }
    @Override public boolean isMouseDown(int button) { return Mouse.isButtonDown(button); }
    @Override public boolean isKeyDown(int key) { return LegacyKeys.isDown(key); }

    @Override public int modifiers() {
        return (isKeyDown(Keys.LEFT_SHIFT) || isKeyDown(Keys.RIGHT_SHIFT) ? Keys.MOD_SHIFT : 0)
            | (isKeyDown(Keys.LEFT_CONTROL) || isKeyDown(Keys.RIGHT_CONTROL) ? Keys.MOD_CONTROL : 0)
            | (isKeyDown(Keys.LEFT_ALT) || isKeyDown(Keys.RIGHT_ALT) ? Keys.MOD_ALT : 0);
    }

    /** Movement and scroll reach the screens as events; no widget asks for them. */
    @Override public double mouseDeltaX() { return 0; }
    @Override public double mouseDeltaY() { return 0; }
    @Override public double scrollX() { return 0; }
    @Override public double scrollY() { return 0; }
}
