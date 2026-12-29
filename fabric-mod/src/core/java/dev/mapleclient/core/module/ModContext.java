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

    /** The name of the key bound to a game action as the player's keyboard has it ("W", "Left Shift"), LMB and the like for the mouse, or empty. */
    default String actionKey(GameAction action) { return ""; }

    /** The player's position; zero when there is no world. Used by coordinate displays. */
    default double playerX() { return 0; }
    default double playerY() { return 0; }
    default double playerZ() { return 0; }

    /** The player's horizontal facing in degrees, as the game reports it (0 = south, 90 = west). */
    default float playerYaw() { return 0; }

    /** The player's horizontal speed in blocks per second. */
    default double playerSpeed() { return 0; }

    /** World age in ticks as the sky shows it (24000 per day), or -1 when there is no world. */
    default long worldTime() { return -1; }

    /** Address of the current server; empty in singleplayer or without a world. */
    default String serverAddress() { return ""; }

    /** A name of the current world or server that stays the same between visits; empty without a world. */
    default String worldId() { return ""; }

    /** The dimension the player is in, such as {@code minecraft:overworld}. */
    default String dimension() { return "minecraft:overworld"; }

    /**
     * Where a point of the world is on the screen in the frame being drawn, in GUI units.
     *
     * @param out receives the place from the left and from the top
     * @return false when the point is behind the camera
     */
    default boolean project(double x, double y, double z, float[] out) { return false; }

    /** Receives one lit TNT: the middle of its bottom, in the frame being drawn, and the ticks until it explodes as far as the version knows. */
    interface TntVisitor { void tnt(int id, double x, double y, double z, float ticksLeft); }

    /** All lit TNT the game knows about. */
    default void litTnt(TntVisitor visitor) { }

    /**
     * What the game knows about a living entity.
     *
     * @param out receives the middle of its head and its health with absorption, as x, y, z and health points
     * @return false when there is no such entity here
     */
    default boolean living(int id, double[] out) { return false; }

    /** Whether no block hides a point of the world from the player's eyes. */
    default boolean canSee(double x, double y, double z) { return true; }

    /** Names of the player's active resource packs, the one with the highest priority first; empty when only the default is in use. */
    default java.util.List<String> resourcePacks() { return java.util.Collections.emptyList(); }

    /** The player's own recent hits. */
    dev.mapleclient.core.combat.CombatTracker NO_COMBAT = new dev.mapleclient.core.combat.CombatTracker();
    default dev.mapleclient.core.combat.CombatTracker combat() { return NO_COMBAT; }

    /** Helmet, chestplate, leggings and boots, null for an empty slot; example pieces when there is no player. */
    default java.util.List<ItemInfo> armor() { return java.util.Collections.emptyList(); }

    /** What the player carries of one kind; null when there is nothing to count (an empty hand). An example when there is no player. */
    default ItemCount itemCount(ItemKind kind) { return null; }

    /** The block under the crosshair and within reach, or null. */
    default BlockInfo lookedAtBlock() { return null; }

    /** The block widgets show while they are arranged and in menus. */
    default BlockInfo exampleBlock() { return new BlockInfo(null, "Grass Block", "minecraft:grass_block", 0, 64, 0); }

    /** The items the player carries and can't use yet; empty when there are none. */
    default java.util.List<CooldownInfo> cooldowns() { return java.util.Collections.emptyList(); }

    /** The hunger the food bar shows, 0 to 20, and the hidden saturation that is used up first. */
    default int hunger() { return 20; }
    default float saturation() { return 0; }

    /** The scoreboard the server shows in the sidebar, or null when there is none or the game draws it itself. */
    default ScoreboardInfo scoreboard() { return null; }

    /** The boss bars to show, top first; empty when there are none or the game draws them itself. */
    default java.util.List<BossBarInfo> bossBars() { return java.util.Collections.emptyList(); }

    /** Active potion effects on the player; empty when there is no world. */
    default java.util.List<EffectInfo> effects() { return java.util.Collections.emptyList(); }

    /**
     * Whether Maple is showing widgets for arranging or previewing (a menu or the HUD editor is open) rather than the live HUD.
     * Widgets that normally show nothing (potion effects when none are active) show an example so they can be found and placed.
     */
    default boolean editing() { return false; }
}
