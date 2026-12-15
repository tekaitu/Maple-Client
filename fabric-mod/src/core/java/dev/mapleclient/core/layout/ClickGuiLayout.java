package dev.mapleclient.core.layout;

/**
 * Geometry of the redesigned Maple Mod Menu window in GUI units (pure Java 8 arithmetic).
 *
 * <p>Spacious Feather-inspired layout: centered matte container beneath the unified Maple chrome,
 * a horizontal top control bar (category filter strip on the left, search + favorites + utility actions on the right),
 * and a responsive 1–4 column module card grid (or full-pane module settings / profiles / appearance view).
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
        public boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
        public boolean intersects(Rect o) { return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom(); }
        @Override public boolean equals(Object o) { return o instanceof Rect && ((Rect) o).x == x && ((Rect) o).y == y && ((Rect) o).w == w && ((Rect) o).h == h; }
        @Override public int hashCode() { return ((x * 31 + y) * 31 + w) * 31 + h; }
        @Override public String toString() { return "Rect[x=" + x + ", y=" + y + ", w=" + w + ", h=" + h + "]"; }
    }

    public static final int TOP_H = 0, PAD = 10, DEFAULT_W = 680, DEFAULT_H = 384, HEADER_H = 22;
    public static final int MIN_W = 260, MIN_H = 170;

    public final Rect window, topBar, brand, homeButton, closeButton, sidebar, content, filterBar,
        search, favoritesButton, profileButton, shareButton, hudButton, list, pane, grip;
    /** Compact horizontal layout when window width is narrow. */
    public final boolean rail;
    /** Header buttons show their labels (otherwise icons only). */
    public final boolean hudLabel, profileLabel;
    /** Module grid columns: 1 to 4 depending on available content width. */
    public final int columns;

    public ClickGuiLayout(int sw, int sh, int prefW, int prefH, int brandW) {
        this(sw, sh, prefW, prefH, brandW, 0);
    }

    /** @param reserveTop GUI units kept free above the centered window (used for the unified Maple chrome). */
    public ClickGuiLayout(int sw, int sh, int prefW, int prefH, int brandW, int reserveTop) {
        int margin = sw < 360 || sh < 210 ? 6 : 12;
        int top = Math.max(0, reserveTop);
        int maxW = Math.max(1, sw - margin * 2);
        int maxH = Math.max(1, sh - margin * 2 - top);
        int w = prefW > 0 ? clamp(prefW, Math.min(MIN_W, maxW), maxW) : Math.min(maxW, DEFAULT_W);
        int h = prefH > 0 ? clamp(prefH, Math.min(MIN_H, maxH), maxH) : Math.min(maxH, DEFAULT_H);
        int x = (sw - w) / 2;
        int y = top + margin + (maxH - h) / 2;
        window = new Rect(x, y, w, h);

        int pad = w < 340 ? 6 : PAD;
        int cx = x + pad;
        int cy = y + pad;
        int cw = Math.max(1, w - pad * 2);
        int ch = Math.max(1, h - pad * 2);
        content = new Rect(cx, cy, cw, ch);
        pane = content;

        rail = w < 440;
        // Legacy chrome rects are kept cleanly bounded inside window (MapleChrome handles outer tabs/close).
        topBar = new Rect(cx, cy, cw, 0);
        sidebar = new Rect(cx, cy, 0, ch);
        brand = new Rect(cx, cy, 0, 0);
        homeButton = new Rect(cx + cw, cy, 0, 0);
        closeButton = new Rect(cx + cw, cy, 0, 0);

        // Top control strip: right cluster (HUD, Share, Profiles, Favorites, Search), left filter chips.
        boolean twoLineHeader = cw < 420 && ch >= 140;
        hudLabel = cw >= 540;
        profileLabel = cw >= 620;
        int gap = 4;
        int hy = cy;
        int hudW = hudLabel ? 56 : HEADER_H;
        int profW = profileLabel ? 70 : HEADER_H;

        hudButton = new Rect(content.right() - hudW, hy, hudW, HEADER_H);
        shareButton = new Rect(hudButton.x() - gap - HEADER_H, hy, HEADER_H, HEADER_H);
        profileButton = new Rect(shareButton.x() - gap - profW, hy, profW, HEADER_H);
        favoritesButton = new Rect(profileButton.x() - gap - HEADER_H, hy, HEADER_H, HEADER_H);

        int searchW = twoLineHeader
            ? Math.max(44, favoritesButton.x() - gap - cx)
            : clamp(Math.round(cw * 0.22f), 78, 132);
        int maxSearchX = Math.max(cx, favoritesButton.x() - gap - searchW);
        search = new Rect(maxSearchX, hy, Math.max(40, favoritesButton.x() - gap - maxSearchX), HEADER_H);

        int filterY = twoLineHeader ? hy + HEADER_H + 6 : hy;
        int filterW = twoLineHeader ? cw : Math.max(0, search.x() - gap - cx);
        filterBar = new Rect(cx, filterY, filterW, HEADER_H);

        int listTop = filterY + HEADER_H + 8;
        list = new Rect(cx, listTop, cw, Math.max(1, content.bottom() - listTop));

        if (cw >= 520) columns = 4;
        else if (cw >= 350) columns = 3;
        else if (cw >= 230) columns = 2;
        else columns = 1;

        grip = new Rect(x + w - 12, y + h - 12, 12, 12);
    }

    public static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
