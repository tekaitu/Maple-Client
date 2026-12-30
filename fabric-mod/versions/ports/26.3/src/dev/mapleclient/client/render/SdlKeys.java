package dev.mapleclient.client.render;

import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.Arrays;

/**
 * Since 26.3 Minecraft gets its input from SDL, which numbers keys, buttons and modifiers differently. Maple Core and Maple UI keep GLFW's
 * numbers, so everything is translated here, where it comes in and where a key is handed to the game.
 */
public final class SdlKeys {
    /** GLFW number and SDL scancode of the same key: Minecraft's own names in 26.2 and 26.3, and the few keys it does not name. */
    private static final int[][] SAME = {
        {32, 44}, {39, 52}, {44, 54}, {45, 45}, {46, 55}, {47, 56}, {48, 39}, {49, 30}, {50, 31}, {51, 32}, {52, 33}, {53, 34},
        {54, 35}, {55, 36}, {56, 37}, {57, 38}, {59, 51}, {61, 46}, {65, 4}, {66, 5}, {67, 6}, {68, 7}, {69, 8}, {70, 9}, {71, 10},
        {72, 11}, {73, 12}, {74, 13}, {75, 14}, {76, 15}, {77, 16}, {78, 17}, {79, 18}, {80, 19}, {81, 20}, {82, 21}, {83, 22},
        {84, 23}, {85, 24}, {86, 25}, {87, 26}, {88, 27}, {89, 28}, {90, 29}, {91, 47}, {92, 49}, {93, 48}, {96, 53}, {161, 100},
        {256, 41}, {257, 40}, {258, 43}, {259, 42}, {260, 73}, {261, 76}, {262, 79}, {263, 80}, {264, 81}, {265, 82}, {266, 75},
        {267, 78}, {268, 74}, {269, 77}, {280, 57}, {281, 71}, {282, 83}, {283, 70}, {284, 72}, {290, 58}, {291, 59}, {292, 60},
        {293, 61}, {294, 62}, {295, 63}, {296, 64}, {297, 65}, {298, 66}, {299, 67}, {300, 68}, {301, 69}, {302, 104}, {303, 105},
        {304, 106}, {305, 107}, {306, 108}, {307, 109}, {308, 110}, {309, 111}, {310, 112}, {311, 113}, {312, 114}, {313, 115},
        {320, 98}, {321, 89}, {322, 90}, {323, 91}, {324, 92}, {325, 93}, {326, 94}, {327, 95}, {328, 96}, {329, 97}, {330, 99},
        {331, 84}, {332, 85}, {333, 86}, {334, 87}, {335, 88}, {336, 103}, {340, 225}, {341, 224}, {342, 226}, {343, 227}, {344, 229},
        {345, 228}, {346, 230}, {347, 231}, {348, 101}
    };
    /** Keys that GLFW has no number for keep theirs above all of GLFW's, so that they can still be bound. */
    private static final int OTHERS = 512;
    private static final int[] TO_GLFW = new int[OTHERS], TO_SDL = new int[OTHERS];

    static {
        Arrays.setAll(TO_GLFW, scancode -> scancode == 0 ? -1 : OTHERS + scancode);
        for (int[] key : SAME) {
            TO_SDL[key[0]] = key[1];
            TO_GLFW[key[1]] = key[0];
        }
    }

    private SdlKeys() { }

    public static int key(KeyEvent event) { return toGlfw(event.key()); }
    public static int button(MouseButtonEvent event) { return buttonToGlfw(event.button()); }
    public static int modifiers(KeyEvent event) { return modifiersToGlfw(event.modifiers()); }
    public static int modifiers(MouseButtonEvent event) { return modifiersToGlfw(event.modifiers()); }

    public static int toGlfw(int scancode) { return scancode < 0 || scancode >= OTHERS ? -1 : TO_GLFW[scancode]; }

    /** The scancode of a GLFW key, or 0, the game's number for no key. */
    public static int toSdl(int glfw) { return glfw >= OTHERS ? glfw - OTHERS : glfw < 0 ? 0 : TO_SDL[glfw]; }

    /** GLFW counts left, right, middle from 0 and SDL left, middle, right from 1. */
    public static int buttonToGlfw(int sdl) { return sdl == 2 ? 2 : sdl == 3 ? 1 : sdl - 1; }
    public static int buttonToSdl(int glfw) { return glfw == 2 ? 2 : glfw == 1 ? 3 : glfw + 1; }

    public static int modifiersToGlfw(int sdl) {
        return ((sdl & 0x3) != 0 ? 1 : 0) | ((sdl & 0xC0) != 0 ? 2 : 0) | ((sdl & 0x300) != 0 ? 4 : 0) | ((sdl & 0xC00) != 0 ? 8 : 0);
    }
}
