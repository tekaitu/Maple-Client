package dev.mapleclient.core.theme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import dev.mapleclient.compat.PlatformCapability;
import dev.mapleclient.compat.PlatformDescriptor;

/**
 * Dashboard layout and visual handoff shared by the Minecraft fallback and the native Maple-UI adapter.
 * Rectangles use logical Minecraft GUI coordinates relative to the dashboard content origin.
 */
public final class MapleDashboardDesign {
    private MapleDashboardDesign() { }

    /** Product actions shared by the native and Java dashboard renderers; action ids are the stable UI handoff. */
    private static final List<Action> QUICK_ACTIONS = Collections.unmodifiableList(Arrays.asList(
        new Action(2, dev.mapleclient.core.render.Icons.SETTINGS, "Settings", "Mods & appearance"),
        new Action(3, dev.mapleclient.core.render.Icons.COSMETICS, "Wardrobe", "Manage cosmetics"),
        new Action(4, dev.mapleclient.core.render.Icons.CHAT, "Friends", "Friends and chat"),
        new Action(5, dev.mapleclient.core.render.Icons.HUD, "Edit HUD", "Arrange widgets")
    ));

    /** Pages of the shared Mods screen, in the place of cards that the running Minecraft version has no screen for. */
    public static final int WAYPOINTS = 8, PROFILES = 9;
    private static final Action WAYPOINTS_CARD = new Action(WAYPOINTS, dev.mapleclient.core.render.Icons.PIN, "Waypoints", "Places you marked");
    private static final Action PROFILES_CARD = new Action(PROFILES, dev.mapleclient.core.render.Icons.LIST, "Profiles", "Switch your setup");

    /** Description of an action the running Minecraft version does not offer yet; short enough for the narrowest card. */
    public static final String UNAVAILABLE = "Not available yet";

    public static List<Action> quickActions() { return QUICK_ACTIONS; }

    /** Resolves shared Dashboard actions against capabilities declared by the active Minecraft adapter. */
    public static List<Action> quickActions(PlatformDescriptor platform) {
        if (platform == null) return QUICK_ACTIONS;
        List<Action> resolved = new ArrayList<Action>(QUICK_ACTIONS.size());
        PlatformCapability[] required = {
            PlatformCapability.MAPLE_MODULE_SETTINGS,
            PlatformCapability.MAPLE_COSMETICS,
            PlatformCapability.MAPLE_SOCIAL,
            PlatformCapability.MAPLE_HUD_EDITOR
        };
        for (int index = 0; index < QUICK_ACTIONS.size(); index++) {
            Action action = QUICK_ACTIONS.get(index);
            if (!platform.supports(required[index]) && platform.supports(PlatformCapability.MAPLE_MODULE_SETTINGS)) {
                if (required[index] == PlatformCapability.MAPLE_COSMETICS) { resolved.add(WAYPOINTS_CARD); continue; }
                if (required[index] == PlatformCapability.MAPLE_SOCIAL) { resolved.add(PROFILES_CARD); continue; }
            }
            resolved.add(new Action(action.id(), action.icon(), action.title(),
                platform.supports(required[index]) ? action.description() : UNAVAILABLE, platform.supports(required[index])));
        }
        return Collections.unmodifiableList(resolved);
    }

    public static String heroTitle(boolean inWorld) { return inWorld ? "HUD editor" : "Multiplayer"; }
    public static String heroDescription(boolean inWorld) {
        return inWorld ? "Arrange your on-screen widgets." : "Your saved and featured servers.";
    }
    public static String primaryAction(boolean inWorld) { return inWorld ? "Edit HUD" : "Browse servers"; }

    /** Immutable product action contract consumed by each host renderer. */
    public static final class Action {
        private final int id;
        private final int icon;
        private final String title;
        private final String description;
        private final boolean enabled;

        public Action(int id, int icon, String title, String description) {
            this(id, icon, title, description, true);
        }

        public Action(int id, int icon, String title, String description, boolean enabled) {
            if (id <= 0 || icon < 0 || icon >= dev.mapleclient.core.render.Icons.COUNT) {
                throw new IllegalArgumentException("Invalid Maple dashboard action identity");
            }
            this.id = id;
            this.icon = icon;
            this.title = Objects.requireNonNull(title, "title");
            this.description = Objects.requireNonNull(description, "description");
            this.enabled = enabled;
        }

        public int id() { return id; }
        public int icon() { return icon; }
        public String title() { return title; }
        public String description() { return description; }
        public boolean enabled() { return enabled; }
    }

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
            action, quickLabel, cards, session, sessionHeading, sessionDivider,
            sessionRows, featuredHeading, featuredCards);
    }

    private static int cardHeight(int bodyHeight, int rows, int featureTail) {
        return Math.max(CARD_MIN_HEIGHT, Math.min(CARD_MAX_HEIGHT, rawCardHeight(bodyHeight, rows, featureTail)));
    }

    private static int rawCardHeight(int bodyHeight, int rows, int featureTail) {
        int gaps = (rows - 1) * CARD_GAP;
        int available = bodyHeight - QUICK_CARDS_OFFSET - gaps - featureTail;
        return available / Math.max(1, rows);
    }

    /** The theme packed in the stable order that Maple-UI reads: colours, then 1 when animations are on. */
    public static int[] palette(MapleTheme theme) {
        return new int[] {
            theme.panel, theme.cardSurface, theme.cardHoverFill, theme.border,
            theme.elevatedBorder, theme.text, theme.muted, theme.accent,
            theme.accentLight, theme.accentDark, theme.cardSelected, theme.danger,
            theme.dangerBg, theme.subtleSurface, theme.onAccent, theme.divider,
            theme.popup, theme.surface, theme.controlTrack, theme.statusOnline,
            (theme.glass ? 0x50 : 0xF5) << 24 | (theme.accent & 0x00FFFFFF),
            0x00FFFFFF | (theme.glass ? 0x50 : 0x38) << 24,
            theme.onBackdrop,
            theme.animations ? 1 : 0
        };
    }

    /** Stable flattened geometry order: hero, action, section label, four cards, session,
     * session title, session divider, four rows, featured title, two featured rows, hero accent. */
    /**
     * Immutable Java 8-compatible dashboard geometry. The accessor names intentionally match the previous record API.
     */
    public static final class Layout {
        private final int width;
        private final int height;
        private final boolean split;
        private final int columns;
        private final int mainWidth;
        private final int sideWidth;
        private final Rect hero;
        private final Rect heroAccent;
        private final Rect heroAction;
        private final Rect quickHeading;
        private final List<Rect> cards;
        private final Rect session;
        private final Rect sessionHeading;
        private final Rect sessionDivider;
        private final List<Rect> sessionRows;
        private final Rect featuredHeading;
        private final List<Rect> featuredCards;

        public Layout(int width, int height, boolean split, int columns, int mainWidth, int sideWidth,
                      Rect hero, Rect heroAccent, Rect heroAction, Rect quickHeading, List<Rect> cards,
                      Rect session, Rect sessionHeading, Rect sessionDivider, List<Rect> sessionRows,
                      Rect featuredHeading, List<Rect> featuredCards) {
            this.width = width;
            this.height = height;
            this.split = split;
            this.columns = columns;
            this.mainWidth = mainWidth;
            this.sideWidth = sideWidth;
            this.hero = Objects.requireNonNull(hero, "hero");
            this.heroAccent = Objects.requireNonNull(heroAccent, "heroAccent");
            this.heroAction = Objects.requireNonNull(heroAction, "heroAction");
            this.quickHeading = Objects.requireNonNull(quickHeading, "quickHeading");
            this.cards = immutableCopy(cards);
            this.session = Objects.requireNonNull(session, "session");
            this.sessionHeading = Objects.requireNonNull(sessionHeading, "sessionHeading");
            this.sessionDivider = Objects.requireNonNull(sessionDivider, "sessionDivider");
            this.sessionRows = immutableCopy(sessionRows);
            this.featuredHeading = Objects.requireNonNull(featuredHeading, "featuredHeading");
            this.featuredCards = immutableCopy(featuredCards);
        }

        private static List<Rect> immutableCopy(List<Rect> value) {
            return Collections.unmodifiableList(new ArrayList<Rect>(Objects.requireNonNull(value, "value")));
        }

        public int width() { return width; }
        public int height() { return height; }
        public boolean split() { return split; }
        public int columns() { return columns; }
        public int mainWidth() { return mainWidth; }
        public int sideWidth() { return sideWidth; }
        public Rect hero() { return hero; }
        public Rect heroAccent() { return heroAccent; }
        public Rect heroAction() { return heroAction; }
        public Rect quickHeading() { return quickHeading; }
        public List<Rect> cards() { return cards; }
        public Rect session() { return session; }
        public Rect sessionHeading() { return sessionHeading; }
        public Rect sessionDivider() { return sessionDivider; }
        public List<Rect> sessionRows() { return sessionRows; }
        public Rect featuredHeading() { return featuredHeading; }
        public List<Rect> featuredCards() { return featuredCards; }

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

        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Layout)) return false;
            Layout that = (Layout) other;
            return width == that.width && height == that.height && split == that.split
                && columns == that.columns && mainWidth == that.mainWidth && sideWidth == that.sideWidth
                && hero.equals(that.hero) && heroAccent.equals(that.heroAccent)
                && heroAction.equals(that.heroAction) && quickHeading.equals(that.quickHeading)
                && cards.equals(that.cards) && session.equals(that.session)
                && sessionHeading.equals(that.sessionHeading) && sessionDivider.equals(that.sessionDivider)
                && sessionRows.equals(that.sessionRows) && featuredHeading.equals(that.featuredHeading)
                && featuredCards.equals(that.featuredCards);
        }

        @Override public int hashCode() {
            return Objects.hash(width, height, split, columns, mainWidth, sideWidth, hero, heroAccent,
                heroAction, quickHeading, cards, session, sessionHeading, sessionDivider, sessionRows,
                featuredHeading, featuredCards);
        }

        @Override public String toString() {
            return "Layout[width=" + width + ", height=" + height + ", split=" + split + ", columns=" + columns
                + ", mainWidth=" + mainWidth + ", sideWidth=" + sideWidth + ", hero=" + hero
                + ", heroAccent=" + heroAccent + ", heroAction=" + heroAction + ", quickHeading=" + quickHeading
                + ", cards=" + cards + ", session=" + session + ", sessionHeading=" + sessionHeading
                + ", sessionDivider=" + sessionDivider + ", sessionRows=" + sessionRows
                + ", featuredHeading=" + featuredHeading + ", featuredCards=" + featuredCards + "]";
        }
    }

    /** Immutable Java 8-compatible rectangle; accessors retain the former record API. */
    public static final class Rect {
        private final int x;
        private final int y;
        private final int width;
        private final int height;
        public static final Rect EMPTY = new Rect(0, 0, 0, 0);

        public Rect(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        public int x() { return x; }
        public int y() { return y; }
        public int width() { return width; }
        public int height() { return height; }
        public boolean visible() { return width > 0 && height > 0; }

        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Rect)) return false;
            Rect that = (Rect) other;
            return x == that.x && y == that.y && width == that.width && height == that.height;
        }

        @Override public int hashCode() { return Objects.hash(x, y, width, height); }

        @Override public String toString() {
            return "Rect[x=" + x + ", y=" + y + ", width=" + width + ", height=" + height + "]";
        }
    }

    /** Semantic Maple font roles consumed by both the Java screen and Minecraft text adapter. */
    public static final class Typography {
        private final int small;
        private final int body;
        private final int heading;
        private final int lineHeight;

        public Typography(int small, int body, int heading, int lineHeight) {
            this.small = small;
            this.body = body;
            this.heading = heading;
            this.lineHeight = lineHeight;
        }

        public int small() { return small; }
        public int body() { return body; }
        public int heading() { return heading; }
        public int lineHeight() { return lineHeight; }

        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Typography)) return false;
            Typography that = (Typography) other;
            return small == that.small && body == that.body && heading == that.heading && lineHeight == that.lineHeight;
        }

        @Override public int hashCode() { return Objects.hash(small, body, heading, lineHeight); }

        @Override public String toString() {
            return "Typography[small=" + small + ", body=" + body + ", heading=" + heading
                + ", lineHeight=" + lineHeight + "]";
        }
    }

    private static int put(float[] out, int cursor, Rect rect) {
        out[cursor++] = rect.x();
        out[cursor++] = rect.y();
        out[cursor++] = rect.width();
        out[cursor++] = rect.height();
        return cursor;
    }
}
