package dev.mapleclient.core.theme;

/**
 * Shared Maple layout and shape tokens used by the launcher-facing game screens and the core layout engine.
 * These values describe the product's hierarchy; rendering remains owned by each platform.
 */
public final class MapleDesignTokens {
    private MapleDesignTokens() { }

    public static final int SPACE_1 = 4;
    public static final int SPACE_2 = 8;
    public static final int SPACE_3 = 12;
    public static final int SPACE_4 = 16;
    public static final int SPACE_5 = 24;
    public static final int PAGE_MARGIN_COMPACT = 6;
    public static final int PAGE_MARGIN = SPACE_3;
    public static final int HEADER_HEIGHT_COMPACT = 22;
    public static final int HEADER_HEIGHT = 32;
    public static final int MENU_WINDOW_WIDTH = 736;
    public static final int MENU_WINDOW_HEIGHT = 408;
    public static final int MENU_WINDOW_PAD = 10;

    public static final int RADIUS_CONTROL = 5;
    public static final int RADIUS_CARD = 8;
    public static final int RADIUS_PANEL = 10;
    public static final int RADIUS_DIALOG = 12;

    public static final int CONTENT_MAX_WIDTH = 780;
    /** Default Maple surfaces: neutral graphite lets the orange brand accent carry the emphasis. */
    public static final int MAPLE_GRAPHITE = 0xFF191C21;
    public static final int MAPLE_GRAPHITE_SURFACE = 0xFF25292F;
    /** Optional forest palette, retained for the Colorful theme and existing player preferences. */
    public static final int MAPLE_FOREST = 0xFF172019;
    public static final int MAPLE_FOREST_SURFACE = 0xFF202A22;
    public static final int MAPLE_BONE = 0xFFF3F1E9;
    public static final int MAPLE_LEAF = Brand.MAIN;
}
