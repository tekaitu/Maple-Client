package dev.mapleclient.core.module;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.input.InputState;
import dev.mapleclient.core.text.TextMetrics;

/**
 * Everything module and HUD logic is allowed to ask of the running game. A version adapter implements it once; Core modules take
 * it instead of reaching for Minecraft classes, so the same module runs on any supported version. It is deliberately small: a
 * method is added only when a real module needs it.
 */
public interface ModContext {
    /** The player's Maple settings for this instance. */
    MapleConfig config();

    /** Live keyboard and mouse state. */
    InputState input();

    /** Text measurement in the game's own font. */
    TextMetrics text();

    /** Size of the GUI in GUI units. */
    int screenWidth();

    int screenHeight();

    /** Frames per second as the game reports them. */
    int fps();

    /** Round-trip latency to the current server in milliseconds, or -1 when there is nothing to measure (no server, singleplayer). */
    int pingMillis();

    /** Whether a world is loaded and the player is in it. HUD previews in menus use sample values when this is false. */
    boolean inWorld();

    /** Whether the key currently bound to a game action is held (respects the player's own key bindings). */
    boolean isActionDown(GameAction action);

    /** The player's position; zero when there is no world. Used by coordinate displays. */
    default double playerX() { return 0; }
    default double playerY() { return 0; }
    default double playerZ() { return 0; }

    /** The player's horizontal facing in degrees, as the game reports it (0 = south, 90 = west). */
    default float playerYaw() { return 0; }

    /** Active potion effects on the player; empty when there is no world. */
    default java.util.List<EffectInfo> effects() { return java.util.Collections.emptyList(); }

    /**
     * Whether Maple is showing widgets for arranging or previewing (a menu or the HUD editor is open) rather than the live HUD.
     * Widgets that normally show nothing (potion effects when none are active) show an example so they can be found and placed.
     */
    default boolean editing() { return false; }
}
