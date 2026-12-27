package dev.mapleclient.core.theme;

/** Minecraft logical layout and shape tokens. Brand colors and visual hierarchy are shared through generated Website values. */
public final class MapleDesignTokens {
    private MapleDesignTokens() { }

    public static final int SPACE_1 = MapleWebsiteTokens.MINECRAFT_SPACING_1;
    public static final int SPACE_2 = MapleWebsiteTokens.MINECRAFT_SPACING_2;
    public static final int SPACE_3 = MapleWebsiteTokens.MINECRAFT_SPACING_3;
    public static final int SPACE_4 = MapleWebsiteTokens.MINECRAFT_SPACING_4;
    public static final int SPACE_5 = MapleWebsiteTokens.MINECRAFT_SPACING_5;
    public static final int PAGE_MARGIN_COMPACT = MapleWebsiteTokens.MINECRAFT_LAYOUT_PAGE_MARGIN_COMPACT;
    public static final int PAGE_MARGIN = MapleWebsiteTokens.MINECRAFT_LAYOUT_PAGE_GUTTER;
    public static final int HEADER_HEIGHT_COMPACT = MapleWebsiteTokens.MINECRAFT_LAYOUT_HEADER_HEIGHT_COMPACT;
    public static final int HEADER_HEIGHT = MapleWebsiteTokens.MINECRAFT_LAYOUT_HEADER_HEIGHT;
    public static final int MENU_WINDOW_WIDTH = MapleWebsiteTokens.MINECRAFT_LAYOUT_MENU_WIDTH;
    public static final int MENU_WINDOW_HEIGHT = MapleWebsiteTokens.MINECRAFT_LAYOUT_MENU_HEIGHT;
    public static final int MENU_WINDOW_PAD = MapleWebsiteTokens.MINECRAFT_LAYOUT_MENU_PADDING;

    /** Minecraft-sized shapes that share the Website's soft, low-contrast surface language. */
    public static final int RADIUS_SMALL = MapleWebsiteTokens.MINECRAFT_RADIUS_SMALL;
    public static final int RADIUS_CONTROL = MapleWebsiteTokens.MINECRAFT_RADIUS_CONTROL;
    public static final int RADIUS_CARD = MapleWebsiteTokens.MINECRAFT_RADIUS_CARD;
    public static final int RADIUS_PANEL = MapleWebsiteTokens.MINECRAFT_RADIUS_PANEL;
    public static final int RADIUS_DIALOG = MapleWebsiteTokens.MINECRAFT_RADIUS_DIALOG;

    public static final int CONTENT_MAX_WIDTH = MapleWebsiteTokens.MINECRAFT_LAYOUT_CONTENT_MAX_WIDTH;
    /** Shared Maple identity with independent Minecraft layout geometry. */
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
