package dev.mapleclient.legacy.input;

import dev.mapleclient.legacy.mixin.KeyBindingAccessor;
import net.minecraft.class_305;
import net.minecraft.client.option.KeyBinding;

/** One number for every key, as before 1.13: GLFW's, mouse buttons from -100 on, and keys that GLFW doesn't know from 1000 on. */
public final class GameKeys {
    private static final int MOUSE = -100, UNNAMED = 1000;

    private GameKeys() { }

    public static int code(KeyBinding key) {
        class_305.class_306 bound = ((KeyBindingAccessor) key).maple$bound();
        int number = bound.method_1444();
        switch (bound.method_1442()) {
            case MOUSE: return MOUSE + number;
            case SCANCODE: return UNNAMED + number;
            default: return Math.max(Keyboard.KEY_NONE, number);
        }
    }

    public static class_305.class_306 key(int code) {
        if (code < 0) return class_305.class_307.MOUSE.method_1447(code - MOUSE);
        if (code >= UNNAMED) return class_305.class_307.SCANCODE.method_1447(code - UNNAMED);
        return code == Keyboard.KEY_NONE ? class_305.field_1662 : class_305.class_307.KEYSYM.method_1447(code);
    }

    /** The number of a key that was just pressed. */
    public static int pressed(int key, int scancode) { return key < 0 ? UNNAMED + scancode : key; }

    /** What a new binding wants for a key. */
    public static int fresh(int code) { return code == Keyboard.KEY_NONE ? -1 : code; }
}
