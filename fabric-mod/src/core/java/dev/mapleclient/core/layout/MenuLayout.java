package dev.mapleclient.core.layout;

import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.theme.Brand;

/**
 * Pure Java 8 geometry of the redesigned Maple main menu:
 * centered brand mark + wordmark lockup, clean unboxed vertical stack of five action buttons,
 * a spaced subtle Quit button + version line below, and a top-right profile chip + notification bell + five utility icon tiles.
 */
public final class MenuLayout {
    public static final class Rect {
        private final int x, y, w, h;
        public Rect(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }
        public int x() { return x; }
        public int y() { return y; }
        public int w() { return w; }
        public int h() { return h; }
        public int right() { return x + w; }
        public int bottom() { return y + h; }
        public boolean contains(double mx, double my) { return mx >= x && mx < right() && my >= y && my < bottom(); }
        public boolean intersects(Rect o) { return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom(); }
        @Override public boolean equals(Object o) { return o instanceof Rect && ((Rect) o).x == x && ((Rect) o).y == y && ((Rect) o).w == w && ((Rect) o).h == h; }
        @Override public int hashCode() { return ((x * 31 + y) * 31 + w) * 31 + h; }
        @Override public String toString() { return "Rect[x=" + x + ", y=" + y + ", w=" + w + ", h=" + h + "]"; }
    }

    public static final int BUTTONS = 5, ICONS = 5;
    public final float scale;
    public final Rect logoMark;
    public final int logoTextX, logoTextY;
    public final Rect[] buttons = new Rect[BUTTONS];
    public final Rect quit;
    public final int versionY;
    public final Rect profile;          // null when the cluster has no room for it
    public final Rect bell;             // notification bell between profile chip and quick-action icons
    public final boolean logoText;
    public final Rect[] icons = new Rect[ICONS];
    public final Rect sidebar;          // removed in the clean Feather-inspired main menu (always null)
    public final Rect[] partnerTiles;   // empty
    public final Rect banner;           // removed in the clean Feather-inspired main menu (always null)
    public final Rect menuCard;         // unboxed centerpiece (always null)

    public MenuLayout(int width, int height, int partnerCount, int logoTextWidth, int nameWidth) {
        this(width, height, partnerCount, logoTextWidth, nameWidth, false);
    }

    public MenuLayout(int width, int height, int serverCount, int logoTextWidth, int nameWidth, boolean alwaysShowRail) {
        float s = Math.max(0.45f, Math.min(width / 800f, height / 450f));
        scale = s;
        int bh = Math.max(16, Math.round(25 * s));
        int bw = Math.max(106, Math.round(154 * s));
        int gap = Math.max(3, Math.round(6.5f * s));
        int quitH = Math.max(14, Math.round(22 * s));
        int quitW = Math.max(88, Math.round(122 * s));
        int quitGap = Math.max(8, Math.round(20 * s));
        int markH = Math.max(16, Math.round(27 * s));
        int markW = Brand.markWidth(markH);
        int logoGap = Math.max(6, Math.round(14 * s));
        int versionGap = Math.max(4, Math.round(10 * s));
        int cx = width / 2;

        int stackH = BUTTONS * bh + (BUTTONS - 1) * gap;
        int totalBlockH = markH + logoGap + stackH + quitGap + quitH + versionGap + 9;
        int logoY = Math.max(6, Math.round((height - totalBlockH) * 0.48f));
        int top = logoY + markH + logoGap;

        int bottomNeeded = top + stackH + quitGap + quitH + versionGap + 9;
        if (bottomNeeded > height - 4) {
            gap = Math.max(2, gap - 2);
            quitGap = Math.max(4, Math.round(8 * s));
            logoGap = Math.max(4, Math.round(6 * s));
            stackH = BUTTONS * bh + (BUTTONS - 1) * gap;
            totalBlockH = markH + logoGap + stackH + quitGap + quitH + versionGap + 9;
            logoY = Math.max(3, (height - totalBlockH) / 2);
            top = logoY + markH + logoGap;
            bottomNeeded = top + stackH + quitGap + quitH + versionGap + 9;
            if (bottomNeeded > height - 3) {
                int shift = bottomNeeded - (height - 3);
                logoY = Math.max(3, logoY - shift);
                top = Math.max(logoY + markH + 3, top - shift);
            }
        }

        int chipPad = Math.max(4, Math.round(6 * s));
        int chipW = Math.max(44, Math.min(Math.round(132 * s), Math.max(Math.round(74 * s), bh - 6 + chipPad * 3 + nameWidth)));
        int textGap = Math.max(6, Math.round(8 * s));
        int lockW = markW + textGap + logoTextWidth;
        int lockX = cx - lockW / 2;

        int margin = Math.max(6, Math.round(22 * s));
        int iconGap = Math.max(3, Math.round(5 * s));
        int clusterH = Math.max(16, Math.round(23 * s));
        int clusterY = Math.max(5, Math.round(16 * s));
        if (clusterY + clusterH > logoY - 4 && width < 480) {
            clusterY = Math.max(4, Math.round(8 * s));
        }

        Rect[] cluster = cluster(width, margin, iconGap, clusterY, clusterH, chipW);
        Rect lock = new Rect(lockX, logoY, lockW, markH);
        boolean text = true, chip = true, showBell = true;
        if (lock.intersects(union(cluster, true, true))) {
            cluster = cluster(width, 6, iconGap, clusterY, clusterH, chipW);
            if (lock.intersects(union(cluster, true, true))) {
                showBell = false;
                if (lock.intersects(union(cluster, true, false))) {
                    text = false;
                    lockX = cx - markW / 2;
                    lock = new Rect(lockX, logoY, markW, markH);
                    if (lock.intersects(union(cluster, true, false))) chip = false;
                }
            }
        }
        Rect firstBtn = new Rect(cx - bw / 2, top, bw, bh);
        if (cluster[ICONS + 1].x() < 4 || cluster[ICONS + 1].intersects(firstBtn) || cluster[ICONS + 1].intersects(lock)) {
            showBell = false;
        }
        if (cluster[ICONS].x() < 4 || cluster[ICONS].intersects(firstBtn) || cluster[ICONS].intersects(lock)) {
            chip = false;
        }
        for (int i = 0; i < ICONS; i++) {
            if (cluster[i].intersects(firstBtn)) {
                int shiftedY = Math.max(top, cluster[i].bottom() + 4);
                top = shiftedY;
                logoY = Math.max(3, top - logoGap - markH);
                lockX = text ? cx - lockW / 2 : cx - markW / 2;
                break;
            }
        }

        logoText = text;
        logoMark = new Rect(lockX, logoY, markW, markH);
        logoTextX = lockX + markW + textGap;
        logoTextY = logoY + (markH - TextFit.LINE) / 2;
        bell = showBell ? cluster[ICONS + 1] : null;
        profile = chip ? cluster[ICONS] : null;
        System.arraycopy(cluster, 0, icons, 0, ICONS);

        for (int i = 0; i < BUTTONS; i++) {
            buttons[i] = new Rect(cx - bw / 2, top + i * (bh + gap), bw, bh);
        }
        int quitTop = buttons[BUTTONS - 1].bottom() + quitGap;
        int maxQuitTop = height - quitH - versionGap - 10;
        if (quitTop > maxQuitTop) {
            quitTop = Math.max(buttons[BUTTONS - 1].bottom() + 3, maxQuitTop);
        }
        quit = new Rect(cx - quitW / 2, quitTop, quitW, quitH);
        versionY = Math.min(height - 9, quit.bottom() + versionGap);

        // Rail, promo banner, and enclosing centerpiece card are intentionally omitted.
        sidebar = null;
        partnerTiles = new Rect[0];
        banner = null;
        menuCard = null;
    }

    private static Rect[] cluster(int width, int margin, int iconGap, int y, int bh, int chipW) {
        Rect[] out = new Rect[ICONS + 2];
        int x = width - margin - ICONS * bh - (ICONS - 1) * iconGap;
        for (int i = 0; i < ICONS; i++) out[i] = new Rect(x + i * (bh + iconGap), y, bh, bh);
        int bellX = out[0].x() - iconGap - bh;
        out[ICONS + 1] = new Rect(bellX, y, bh, bh);
        out[ICONS] = new Rect(bellX - iconGap - chipW, y, chipW, bh);
        return out;
    }

    private static Rect union(Rect[] cluster, boolean withChip, boolean withBell) {
        Rect first = withChip ? cluster[ICONS] : (withBell ? cluster[ICONS + 1] : cluster[0]);
        Rect last = cluster[ICONS - 1];
        return new Rect(first.x(), first.y(), last.right() - first.x(), first.h());
    }
}
