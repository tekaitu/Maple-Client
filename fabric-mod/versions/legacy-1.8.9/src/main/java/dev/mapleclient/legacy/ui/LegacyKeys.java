package dev.mapleclient.legacy.ui;

import org.lwjgl.input.Keyboard;

import java.util.Arrays;

/** Translates LWJGL 2 key numbers, used by Minecraft 1.8.9, to the GLFW numbers Maple Core and Maple-UI use. */
public final class LegacyKeys {
    private static final int[] TO_GLFW = new int[256];
    private static final int[] FROM_GLFW = new int[512];

    static {
        Arrays.fill(TO_GLFW, -1);
        for (char c = 'A'; c <= 'Z'; c++) map(Keyboard.getKeyIndex(String.valueOf(c)), c);
        for (char c = '0'; c <= '9'; c++) map(Keyboard.getKeyIndex(String.valueOf(c)), c);
        for (int f = 1; f <= 15; f++) map(Keyboard.getKeyIndex("F" + f), 289 + f);
        int[][] named = {
            {Keyboard.KEY_SPACE, 32}, {Keyboard.KEY_APOSTROPHE, 39}, {Keyboard.KEY_COMMA, 44}, {Keyboard.KEY_MINUS, 45},
            {Keyboard.KEY_PERIOD, 46}, {Keyboard.KEY_SLASH, 47}, {Keyboard.KEY_SEMICOLON, 59}, {Keyboard.KEY_EQUALS, 61},
            {Keyboard.KEY_LBRACKET, 91}, {Keyboard.KEY_BACKSLASH, 92}, {Keyboard.KEY_RBRACKET, 93}, {Keyboard.KEY_GRAVE, 96},
            {Keyboard.KEY_ESCAPE, 256}, {Keyboard.KEY_RETURN, 257}, {Keyboard.KEY_TAB, 258}, {Keyboard.KEY_BACK, 259},
            {Keyboard.KEY_INSERT, 260}, {Keyboard.KEY_DELETE, 261}, {Keyboard.KEY_RIGHT, 262}, {Keyboard.KEY_LEFT, 263},
            {Keyboard.KEY_DOWN, 264}, {Keyboard.KEY_UP, 265}, {Keyboard.KEY_PRIOR, 266}, {Keyboard.KEY_NEXT, 267},
            {Keyboard.KEY_HOME, 268}, {Keyboard.KEY_END, 269}, {Keyboard.KEY_NUMPADENTER, 335}, {Keyboard.KEY_LSHIFT, 340},
            {Keyboard.KEY_LCONTROL, 341}, {Keyboard.KEY_LMENU, 342}, {Keyboard.KEY_LMETA, 343}, {Keyboard.KEY_RSHIFT, 344},
            {Keyboard.KEY_RCONTROL, 345}, {Keyboard.KEY_RMENU, 346}, {Keyboard.KEY_RMETA, 347}
        };
        for (int[] pair : named) map(pair[0], pair[1]);
    }

    private LegacyKeys() { }

    private static void map(int lwjgl, int glfw) {
        if (lwjgl <= 0 || lwjgl >= TO_GLFW.length) return;
        TO_GLFW[lwjgl] = glfw;
        FROM_GLFW[glfw] = lwjgl;
    }

    /** The GLFW number of an LWJGL 2 key, or -1 when it has none. */
    static int toGlfw(int lwjgl) { return lwjgl < 0 || lwjgl >= TO_GLFW.length ? -1 : TO_GLFW[lwjgl]; }

    /** Whether the key with this GLFW number is held. */
    public static boolean isDown(int glfw) {
        return glfw >= 0 && glfw < FROM_GLFW.length && FROM_GLFW[glfw] != 0 && Keyboard.isKeyDown(FROM_GLFW[glfw]);
    }
}
