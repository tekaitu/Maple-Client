package dev.mapleclient.client.render;

import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLMouse;

/** The mouse as it is now. Since 26.4 the game keeps its position and buttons to itself. */
public final class Mouse {
    private Mouse() { }

    /** In interface units, as widgets are placed. */
    public static double x(Minecraft mc) { return mc.mouseHandler.getScaledXPos(mc.getWindow()); }
    public static double y(Minecraft mc) { return mc.mouseHandler.getScaledYPos(mc.getWindow()); }

    public static boolean isLeftPressed() { return pressed(SDLMouse.SDL_BUTTON_LEFT); }
    public static boolean isMiddlePressed() { return pressed(SDLMouse.SDL_BUTTON_MIDDLE); }
    public static boolean isRightPressed() { return pressed(SDLMouse.SDL_BUTTON_RIGHT); }

    private static boolean pressed(int button) { return (SDLMouse.nSDL_GetMouseState(0L, 0L) & 1 << button - 1) != 0; }
}
