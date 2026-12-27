package dev.mapleclient.core.theme;

/**
 * Shared Maple layout and shape tokens used by the launcher-facing game screens and the core layout engine.
 * These values describe the product's hierarchy; rendering remains owned by each platform.
 */
public final class MapleDesignTokens {
    private MapleDesignTokens() { }

    public static final int SPACE_1 = MapleWebsiteTokens.SPACE_1;
    public static final int SPACE_2 = MapleWebsiteTokens.SPACE_2;
    public static final int SPACE_3 = MapleWebsiteTokens.SPACE_3;
    public static final int SPACE_4 = MapleWebsiteTokens.SPACE_4;
    public static final int SPACE_5 = MapleWebsiteTokens.SPACE_5;
    public static final int PAGE_MARGIN_COMPACT = 6;
    public static final int PAGE_MARGIN = SPACE_3;
    public static final int HEADER_HEIGHT_COMPACT = 22;
    public static final int HEADER_HEIGHT = 32;
    public static final int MENU_WINDOW_WIDTH = 736;
    public static final int MENU_WINDOW_HEIGHT = 408;
    public static final int MENU_WINDOW_PAD = 10;

    /** Website radii adapted to Minecraft's denser logical coordinate space. */
    public static final int RADIUS_CONTROL = MapleWebsiteTokens.CONTROL_RADIUS * 3 / 4;
    public static final int RADIUS_CARD = MapleWebsiteTokens.CARD_RADIUS * 3 / 4;
    public static final int RADIUS_PANEL = MapleWebsiteTokens.PANEL_RADIUS * 3 / 4;
    public static final int RADIUS_DIALOG = MapleWebsiteTokens.PANEL_RADIUS;

    public static final int CONTENT_MAX_WIDTH = 780;
    /** Website-first light defaults, adapted to the same compact in-game layout geometry. */
    public static final int MAPLE_LIGHT = MapleWebsiteTokens.LIGHT_BACKGROUND_PRIMARY;
    public static final int MAPLE_LIGHT_SURFACE = MapleWebsiteTokens.LIGHT_SURFACE_ELEVATED;
    /** Compatibility aliases for existing graphite-specific screens and saved preferences. */
    public static final int MAPLE_GRAPHITE = MapleWebsiteTokens.DARK_BACKGROUND_SECONDARY;
    public static final int MAPLE_GRAPHITE_SURFACE = MapleWebsiteTokens.DARK_SURFACE_ELEVATED;
    /** Optional forest palette, retained for the Colorful theme and existing player preferences. */
    public static final int MAPLE_FOREST = 0xFF172019;
    public static final int MAPLE_FOREST_SURFACE = 0xFF202A22;
    public static final int MAPLE_BONE = MapleWebsiteTokens.DARK_TEXT_PRIMARY;
    public static final int MAPLE_LEAF = MapleWebsiteTokens.LIGHT_ACCENT;
}
