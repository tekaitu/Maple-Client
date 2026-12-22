package dev.mapleclient.core.layout;

import dev.mapleclient.core.theme.MapleDesignTokens;

/**
 * Geometry of the Maple Mod Menu window in Minecraft GUI units (pure Java arithmetic).
 *
 * <p>Maple's spacious layout: centered matte container beneath the unified Maple chrome,
 * a horizontal top control bar (category filter strip on the left, search + favorites + utility actions on the right),
 * and a responsive 1–3 column module card grid (or full-pane module settings / profiles / appearance view).
 * The shell has a fixed design size and adapts only to the viewport Minecraft supplies at its native GUI scale.
 */
public final class ClickGuiLayout {
    public static final class Rect {
        private final int x, y, w, h;
        public Rect(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }
        public int x() { return x; }
        public int y() { return y; }
        public int w() { return w; }
        public int h() { return h; }
        public int right() { return x + w; }
        public int bottom() { return y + h; }
        public int centerX() { return x + w / 2; }
        public int centerY() { return y + h / 2; }
        public boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
        public boolean intersects(Rect o) { return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom(); }
        @Override public boolean equals(Object o) { return o instanceof Rect && ((Rect) o).x == x && ((Rect) o).y == y && ((Rect) o).w == w && ((Rect) o).h == h; }
        @Override public int hashCode() { return ((x * 31 + y) * 31 + w) * 31 + h; }
        @Override public String toString() { return "Rect[x=" + x + ", y=" + y + ", w=" + w + ", h=" + h + "]"; }
    }

    public static final int TOP_H = 0, PAD = MapleDesignTokens.MENU_WINDOW_PAD,
        DEFAULT_W = MapleDesignTokens.MENU_WINDOW_WIDTH, DEFAULT_H = MapleDesignTokens.MENU_WINDOW_HEIGHT,
        HEADER_H = MapleDesignTokens.HEADER_HEIGHT_COMPACT;

    public final Rect window, topBar, header, backButton, forwardButton, brand, homeButton, closeButton, sidebar, content, filterBar,
        search, favoritesButton, profileButton, shareButton, hudButton, list, pane;
    /** Compact horizontal layout when window width is narrow. */
    public final boolean rail;
    /** Header buttons show their labels (otherwise icons only). */
    public final boolean hudLabel, profileLabel;
    /** Module grid columns: one to three, keeping cards readable at the native Minecraft GUI scale. */
    public final int columns;

    /** @param reserveTop GUI units kept free above the centered window (used for the unified Maple chrome). */
    public ClickGuiLayout(int sw, int sh, int reserveTop) {
        int margin = sw < 360 || sh < 210 ? 6 : 12;
        int top = Math.max(0, reserveTop);
        int maxW = Math.max(1, sw - margin * 2);
        int maxH = Math.max(1, sh - margin * 2 - top);
        int w = Math.min(maxW, DEFAULT_W);
        int h = Math.min(maxH, DEFAULT_H);
        int x = (sw - w) / 2;
        int y = top + margin + (maxH - h) / 2;
        window = new Rect(x, y, w, h);

        int pad = w < 340 ? 6 : PAD;
        rail = w < 440;
        boolean showSidebar = w >= 540 && h >= 262;
        int sidebarW = showSidebar ? clamp(Math.round(w * 0.185f), 116, 134) : 0;
        int sideGap = showSidebar ? 8 : 0;
        sidebar = new Rect(x + pad, y + pad, sidebarW, Math.max(1, h - pad * 2));

        int cx = x + pad + sidebarW + sideGap;
        int cy = y + pad;
        int cw = Math.max(1, x + w - pad - cx);
        int ch = Math.max(1, h - pad * 2);
        content = new Rect(cx, cy, cw, ch);
        pane = content;

        topBar = new Rect(cx, cy, cw, 0);
        brand = showSidebar ? new Rect(sidebar.x() + 8, sidebar.y() + 8, Math.max(16, sidebarW - 16), 22) : new Rect(cx, cy, 0, 0);
        homeButton = new Rect(cx + cw, cy, 0, 0);

        boolean hasTopRow = ch >= 168;
        int topRowH = hasTopRow ? HEADER_H : 0;
        int topRowGap = hasTopRow ? 6 : 0;
        header = new Rect(cx, cy, cw, topRowH);
        int navBtn = hasTopRow ? HEADER_H : 0;
        backButton = new Rect(cx, cy, navBtn, topRowH);
        forwardButton = new Rect(cx + navBtn + (hasTopRow ? 3 : 0), cy, navBtn, topRowH);
        closeButton = new Rect(cx + cw - navBtn, cy, navBtn, topRowH);

        // Control strip inside content below top navigation strip
        int ctrlY = cy + topRowH + topRowGap;
        boolean twoLineHeader = cw < 420 && ch >= 140;
        hudLabel = cw >= 480;
        profileLabel = cw >= 540;
        int gap = 4;
        int hudW = hudLabel ? 56 : HEADER_H;
        int profW = profileLabel ? 70 : HEADER_H;

        hudButton = new Rect(content.right() - hudW, ctrlY, hudW, HEADER_H);
        shareButton = new Rect(hudButton.x() - gap - HEADER_H, ctrlY, HEADER_H, HEADER_H);
        profileButton = new Rect(shareButton.x() - gap - profW, ctrlY, profW, HEADER_H);
        favoritesButton = new Rect(profileButton.x() - gap - HEADER_H, ctrlY, HEADER_H, HEADER_H);

        int searchW = twoLineHeader
            ? Math.max(44, favoritesButton.x() - gap - cx)
            : clamp(Math.round(cw * 0.22f), 78, 132);
        int maxSearchX = Math.max(cx, favoritesButton.x() - gap - searchW);
        search = new Rect(maxSearchX, ctrlY, Math.max(40, favoritesButton.x() - gap - maxSearchX), HEADER_H);

        int filterY = twoLineHeader ? ctrlY + HEADER_H + 6 : ctrlY;
        int filterW = twoLineHeader ? cw : Math.max(0, search.x() - gap - cx);
        filterBar = new Rect(cx, filterY, filterW, HEADER_H);

        int listTop = filterY + HEADER_H + 8;
        list = new Rect(cx, listTop, cw, Math.max(1, content.bottom() - listTop));

        if (cw >= 520) columns = 3;
        else if (cw >= 230) columns = 2;
        else columns = 1;

    }

    public static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
