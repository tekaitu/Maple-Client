package dev.mapleclient.core.theme;

import java.util.ArrayList;
import java.util.List;

/**
 * Dashboard layout and visual handoff shared by the Minecraft fallback and the native Maple-UI adapter.
 * Rectangles use logical Minecraft GUI coordinates relative to the dashboard content origin.
 */
public final class MapleDashboardDesign {
    private MapleDashboardDesign() { }

    public static final int GAP = MapleWebsiteTokens.MINECRAFT_DASHBOARD_GAP;
    public static final int CARD_GAP = MapleWebsiteTokens.MINECRAFT_DASHBOARD_CARD_GAP;
    public static final int FEATURE_GAP = MapleWebsiteTokens.MINECRAFT_DASHBOARD_FEATURE_GAP;
    public static final int HERO_TALL = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_TALL;
    public static final int HERO_COMPACT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_COMPACT;
    public static final int HERO_ACCENT_X = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_ACCENT_X;
    public static final int HERO_ACCENT_INSET_Y = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_ACCENT_INSET_Y;
    public static final int HERO_ACCENT_WIDTH = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_ACCENT_WIDTH;
    public static final int SPLIT_MIN_WIDTH = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SPLIT_MIN_WIDTH;
    public static final int SPLIT_MIN_HEIGHT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SPLIT_MIN_HEIGHT;
    public static final int SIDE_MIN_WIDTH = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SIDE_MIN_WIDTH;
    public static final int SIDE_MAX_WIDTH = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SIDE_MAX_WIDTH;
    public static final int TWO_COLUMN_MIN_WIDTH = MapleWebsiteTokens.MINECRAFT_DASHBOARD_TWO_COLUMN_MIN_WIDTH;
    public static final int CARD_MIN_HEIGHT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_CARD_MIN_HEIGHT;
    public static final int CARD_MAX_HEIGHT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_CARD_MAX_HEIGHT;
    public static final int CARD_RADIUS = MapleDesignTokens.RADIUS_CARD;
    public static final int PANEL_RADIUS = MapleDesignTokens.RADIUS_PANEL;
    public static final int HERO_TEXT_X = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_TEXT_X;
    public static final int HERO_BUTTON_RIGHT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_BUTTON_RIGHT;
    public static final int HERO_BUTTON_HEIGHT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_BUTTON_HEIGHT;
    public static final int HERO_DESCRIPTION_OFFSET = MapleWebsiteTokens.MINECRAFT_DASHBOARD_HERO_DESCRIPTION_OFFSET;
    public static final int QUICK_LABEL_OFFSET = MapleWebsiteTokens.MINECRAFT_DASHBOARD_QUICK_LABEL_OFFSET;
    public static final int QUICK_CARDS_OFFSET = MapleWebsiteTokens.MINECRAFT_DASHBOARD_QUICK_CARDS_OFFSET;
    public static final int SESSION_INSET = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SESSION_INSET;
    public static final int SESSION_TITLE_Y = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SESSION_TITLE_Y;
    public static final int SESSION_DIVIDER_Y = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SESSION_DIVIDER_Y;
    public static final int SESSION_ROW_FIRST_Y = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SESSION_ROW_FIRST_Y;
    public static final int SESSION_ROW_STEP = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SESSION_ROW_STEP;
    public static final int SESSION_ROW_HEIGHT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SESSION_ROW_HEIGHT;
    public static final int SESSION_PANEL_MAX_HEIGHT = MapleWebsiteTokens.MINECRAFT_DASHBOARD_SESSION_PANEL_MAX_HEIGHT;
    /** Website's type hierarchy adapted to Minecraft logical sizes and the host font line boxes. */
    public static final Typography TYPOGRAPHY = new Typography(
        MapleWebsiteTokens.MINECRAFT_TYPE_SCALE_SMALL, MapleWebsiteTokens.MINECRAFT_TYPE_SCALE_BODY,
        MapleWebsiteTokens.MINECRAFT_TYPE_SCALE_HEADING, MapleWebsiteTokens.MINECRAFT_TYPE_SCALE_LINE_HEIGHT);

    public static Layout layout(int width, int height, int featuredCount) {
        int safeWidth = Math.max(0, width);
        int safeHeight = Math.max(0, height);
        int heroHeight = safeHeight >= 205 ? HERO_TALL : HERO_COMPACT;
        boolean split = safeWidth >= SPLIT_MIN_WIDTH && safeHeight >= SPLIT_MIN_HEIGHT;
        int sideWidth = split ? Math.min(SIDE_MAX_WIDTH, Math.max(SIDE_MIN_WIDTH, safeWidth / 4)) : 0;
        int mainWidth = Math.max(0, safeWidth - (split ? sideWidth + GAP : 0));
        int columns = mainWidth >= TWO_COLUMN_MIN_WIDTH ? 2 : 1;
        int rows = 4 / columns;
        int bodyY = Math.min(safeHeight, heroHeight + GAP);
        int bodyHeight = Math.max(0, safeHeight - bodyY);
        int cardWidth = Math.max(0, (mainWidth - (columns - 1) * CARD_GAP) / columns);

        int visibleFeatured = Math.min(2, Math.max(0, featuredCount));
        int featureTail = visibleFeatured == 0 ? 0
            : FEATURE_GAP + 14 + visibleFeatured * 34 + (visibleFeatured - 1) * 4;
        int candidateHeight = rawCardHeight(bodyHeight, rows, featureTail);
        boolean showFeatured = visibleFeatured > 0 && candidateHeight >= CARD_MIN_HEIGHT;
        int cardHeight = cardHeight(bodyHeight, rows, showFeatured ? featureTail : 0);
        if (!showFeatured) {
            visibleFeatured = 0;
            featureTail = 0;
        }

        Rect hero = new Rect(0, 0, mainWidth, heroHeight);
        Rect heroAccent = new Rect(HERO_ACCENT_X, HERO_ACCENT_INSET_Y, HERO_ACCENT_WIDTH,
            Math.max(1, heroHeight - HERO_ACCENT_INSET_Y * 2));
        int actionWidth = Math.min(132, Math.max(96, mainWidth / 3));
        Rect action = new Rect(Math.max(0, mainWidth - actionWidth - HERO_BUTTON_RIGHT),
            Math.max(0, (heroHeight - HERO_BUTTON_HEIGHT) / 2), actionWidth, HERO_BUTTON_HEIGHT);
        Rect quickLabel = new Rect(0, bodyY + QUICK_LABEL_OFFSET, mainWidth, 10);
        List<Rect> cards = new ArrayList<>(4);
        int cardsTop = bodyY + QUICK_CARDS_OFFSET;
        for (int i = 0; i < 4; i++) {
            int column = i % columns;
            int row = i / columns;
            cards.add(new Rect(column * (cardWidth + CARD_GAP), cardsTop + row * (cardHeight + CARD_GAP), cardWidth, cardHeight));
        }

        int sessionHeight = split ? Math.min(bodyHeight, SESSION_PANEL_MAX_HEIGHT) : 0;
        Rect session = split ? new Rect(mainWidth + GAP, bodyY, sideWidth, sessionHeight) : Rect.EMPTY;
        Rect sessionHeading = split
            ? new Rect(session.x() + SESSION_INSET, session.y() + SESSION_TITLE_Y, Math.max(0, sideWidth - SESSION_INSET * 2), 9)
            : Rect.EMPTY;
        Rect sessionDivider = split
            ? new Rect(session.x() + SESSION_INSET, session.y() + SESSION_DIVIDER_Y, Math.max(0, sideWidth - SESSION_INSET * 2), 1)
            : Rect.EMPTY;
        List<Rect> sessionRows = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            int rowY = SESSION_ROW_FIRST_Y + i * SESSION_ROW_STEP;
            sessionRows.add(split && rowY + SESSION_ROW_HEIGHT <= sessionHeight - 4
                ? new Rect(session.x() + SESSION_INSET, session.y() + rowY,
                    Math.max(0, sideWidth - SESSION_INSET * 2), SESSION_ROW_HEIGHT)
                : Rect.EMPTY);
        }

        int cardsEnd = cardsTop + rows * cardHeight + (rows - 1) * CARD_GAP;
        Rect featuredHeading = visibleFeatured > 0
            ? new Rect(0, cardsEnd + FEATURE_GAP, mainWidth, 10) : Rect.EMPTY;
        List<Rect> featuredCards = new ArrayList<>(2);
        for (int i = 0; i < 2; i++) {
            featuredCards.add(i < visibleFeatured
                ? new Rect(0, featuredHeading.y() + 14 + i * 38, mainWidth, 34) : Rect.EMPTY);
        }

        return new Layout(safeWidth, safeHeight, split, columns, mainWidth, sideWidth, hero, heroAccent,
            action, quickLabel, List.copyOf(cards), session, sessionHeading, sessionDivider,
            List.copyOf(sessionRows), featuredHeading, List.copyOf(featuredCards));
    }

    private static int cardHeight(int bodyHeight, int rows, int featureTail) {
        return Math.max(CARD_MIN_HEIGHT, Math.min(CARD_MAX_HEIGHT, rawCardHeight(bodyHeight, rows, featureTail)));
    }

    private static int rawCardHeight(int bodyHeight, int rows, int featureTail) {
        int gaps = (rows - 1) * CARD_GAP;
        int available = bodyHeight - QUICK_CARDS_OFFSET - gaps - featureTail;
        return available / Math.max(1, rows);
    }

    /** Palette packed in the stable order consumed by the Maple-UI dashboard FFI. */
    public static int[] palette(MapleTheme theme) {
        return new int[] {
            theme.panel, theme.cardSurface, theme.cardHoverFill, theme.border,
            theme.elevatedBorder, theme.text, theme.muted, theme.accent,
            theme.accentLight, theme.accentDark, theme.cardSelected, theme.danger,
            theme.dangerBg, theme.subtleSurface, theme.onAccent, theme.divider,
            theme.popup, theme.surface, theme.controlTrack, theme.statusOnline,
            (theme.glass ? 0x50 : 0xF5) << 24 | (theme.accent & 0x00FFFFFF),
            0x00FFFFFF | (theme.glass ? 0x50 : 0x38) << 24
        };
    }

    /** Stable flattened geometry order: hero, action, section label, four cards, session,
     * session title, session divider, four rows, featured title, two featured rows, hero accent. */
    public record Layout(int width, int height, boolean split, int columns, int mainWidth, int sideWidth,
                         Rect hero, Rect heroAccent, Rect heroAction, Rect quickHeading, List<Rect> cards,
                         Rect session, Rect sessionHeading, Rect sessionDivider, List<Rect> sessionRows,
                         Rect featuredHeading, List<Rect> featuredCards) {
        public float[] nativeGeometry() {
            float[] values = new float[72];
            int cursor = put(values, 0, hero);
            cursor = put(values, cursor, heroAction);
            cursor = put(values, cursor, quickHeading);
            for (Rect rect : cards) cursor = put(values, cursor, rect);
            cursor = put(values, cursor, session);
            cursor = put(values, cursor, sessionHeading);
            cursor = put(values, cursor, sessionDivider);
            for (Rect rect : sessionRows) cursor = put(values, cursor, rect);
            cursor = put(values, cursor, featuredHeading);
            for (Rect rect : featuredCards) cursor = put(values, cursor, rect);
            cursor = put(values, cursor, heroAccent);
            if (cursor != values.length) throw new IllegalStateException("Maple dashboard geometry contract changed");
            return values;
        }
    }

    public record Rect(int x, int y, int width, int height) {
        public static final Rect EMPTY = new Rect(0, 0, 0, 0);
        public boolean visible() { return width > 0 && height > 0; }
    }

    /** Semantic Maple font roles consumed by both the Java screen and Minecraft text adapter. */
    public record Typography(int small, int body, int heading, int lineHeight) { }

    private static int put(float[] out, int cursor, Rect rect) {
        out[cursor++] = rect.x();
        out[cursor++] = rect.y();
        out[cursor++] = rect.width();
        out[cursor++] = rect.height();
        return cursor;
    }
}
