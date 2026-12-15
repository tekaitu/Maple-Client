package dev.mapleclient.core.layout;

import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.theme.Brand;

/**
 * Geometry of the Feather-inspired Maple main menu, pure arithmetic so it can be unit tested without Minecraft.
 *
 * <p>Authored on an 800x450 GUI-unit reference (a 1600x900 window at GUI scale 2): a centred centerpiece stack of
 * five wide buttons with a refined Quit button beneath inside a subtle backdrop card, the Maple lockup above,
 * a clickable profile chip + Notification Bell + five quick-action icon buttons top right, an iconic left Server Rail,
 * and a live/fallback bottom-right spotlight card.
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
    public final Rect bell;             // optional notification bell between profile and icon buttons
    public final boolean logoText;
    public final Rect[] icons = new Rect[ICONS];
    public final Rect sidebar;          // left server rail (always present when alwaysShowRail is true, or when items > 0)
    public final Rect[] partnerTiles;
    public final Rect banner;           // bottom-right featured spotlight card (null when viewport is too tight)
    public final Rect menuCard;         // centerpiece subtle card framing lockup + action stack

    public MenuLayout(int width, int height, int partnerCount, int logoTextWidth, int nameWidth) {
        this(width, height, partnerCount, logoTextWidth, nameWidth, false);
    }

    public MenuLayout(int width, int height, int serverCount, int logoTextWidth, int nameWidth, boolean alwaysShowRail) {
        float s = Math.max(0.45f, Math.min(width / 800f, height / 450f));
        scale = s;
        int bh = Math.max(16, Math.round(26 * s));
        int bw = Math.max(100, Math.round(151 * s));
        int gap = Math.max(3, Math.round(7.25f * s));
        int quitH = Math.max(14, Math.round(24 * s)), quitW = Math.max(86, Math.round(118 * s));
        int markH = Math.max(16, Math.round(25 * s)), markW = Brand.markWidth(markH);
        int versionGap = Math.max(4, Math.round(12f * s));
        int cx = width / 2;
        int chipPad = Math.max(4, Math.round(6 * s));
        int chipW = Math.max(44, Math.min(Math.round(130 * s), Math.max(Math.round(72 * s), bh - 6 + chipPad * 3 + nameWidth)));

        int top = Math.round(height / 2f + (218.75f - 225f) * s);
        int logoGap = Math.max(4, Math.round(8 * s));
        int logoY = Math.round(height / 2f + (135f - 225f) * s) - markH / 2;
        int bottomNeeded = top + BUTTONS * (bh + gap) + quitH + versionGap + 9;
        if (bottomNeeded > height - 3) {
            gap = Math.max(2, gap - 2);
            bottomNeeded = top + BUTTONS * (bh + gap) + quitH + versionGap + 9;
            int shift = Math.max(0, bottomNeeded - (height - 3));
            top -= shift;
        }
        if (logoY + markH + logoGap > top) logoY = top - logoGap - markH;
        if (logoY < 3) { logoY = 3; int over = logoY + markH + logoGap - top; if (over > 0) top += over; }

        int textGap = Math.max(6, Math.round(8 * s));
        int lockW = markW + textGap + logoTextWidth;
        int lockX = cx - lockW / 2;
        int margin = Math.max(6, Math.round(48 * s));
        int iconGap = Math.max(3, Math.round(5.5f * s));
        int clusterY = Math.max(4, Math.round(height / 2f + (33.5f - 225f) * s));
        Rect[] cluster = cluster(width, margin, iconGap, clusterY, bh, chipW);
        Rect lock = new Rect(lockX, logoY, lockW, markH);
        boolean text = true, chip = true, showBell = true;
        if (lock.intersects(union(cluster, true, true))) {
            cluster = cluster(width, 6, iconGap, clusterY, bh, chipW);
            if (lock.intersects(union(cluster, true, true))) {
                showBell = false;
                if (lock.intersects(union(cluster, true, false))) {
                    text = false; lockX = cx - markW / 2; lock = new Rect(lockX, logoY, markW, markH);
                    if (lock.intersects(union(cluster, true, false))) chip = false;
                }
            }
        }
        if (cluster[ICONS + 1].x() < 4 || cluster[ICONS + 1].intersects(new Rect(cx - bw / 2, top, bw, bh))) {
            showBell = false;
        }
        if (cluster[ICONS].x() < 4) {
            chip = false;
        }
        logoText = text;
        logoMark = new Rect(lockX, logoY, markW, markH);
        logoTextX = lockX + markW + textGap;
        logoTextY = logoY + (markH - TextFit.LINE) / 2;
        bell = showBell ? cluster[ICONS + 1] : null;
        profile = chip ? cluster[ICONS] : null;
        System.arraycopy(cluster, 0, icons, 0, ICONS);

        for (int i = 0; i < BUTTONS; i++) buttons[i] = new Rect(cx - bw / 2, top + i * (bh + gap), bw, bh);
        int quitTop = top + BUTTONS * (bh + gap);
        quit = new Rect(cx - quitW / 2, quitTop, quitW, quitH);
        versionY = quitTop + quitH + versionGap;

        int cardPadX = Math.max(8, Math.round(14 * s));
        int cardPadTop = Math.max(6, Math.round(10 * s));
        int cardPadBot = Math.max(6, Math.round(10 * s));
        int cardTop = Math.max(2, logoY - cardPadTop);
        int cardBottom = Math.min(height - 2, quit.bottom() + cardPadBot);
        menuCard = new Rect(cx - bw / 2 - cardPadX, cardTop, bw + cardPadX * 2, Math.max(40, cardBottom - cardTop));

        // Left server rail
        int tile = Math.max(16, Math.round(22 * s));
        int padS = Math.max(2, Math.round(4 * s));
        int pitch = Math.max(tile + 4, Math.round(30 * s));
        int sx = Math.max(4, Math.round(8 * s));
        int maxHeight = height - 2 * Math.max(6, Math.round(10 * s));
        int fit = Math.max(0, (maxHeight - 2 * padS + (pitch - tile)) / pitch);
        int n = Math.min(serverCount, fit);
        if (n == 0) {
            partnerTiles = new Rect[0];
            if (alwaysShowRail && sx + tile + 2 * padS + 6 < buttons[0].x() && maxHeight >= tile + 2 * padS + 16) {
                int emptyH = Math.min(maxHeight, Math.max(tile * 2 + padS * 2, Math.round(68 * s)));
                int panelY = Math.round(height / 2f - emptyH / 2f);
                sidebar = new Rect(sx, panelY, tile + 2 * padS, emptyH);
            } else {
                sidebar = null;
            }
        } else {
            int panelH = n * pitch - (pitch - tile) + 2 * padS;
            int panelY = Math.round(height / 2f - panelH / 2f - 0.5f * s);
            sidebar = new Rect(sx, panelY, tile + 2 * padS, panelH);
            partnerTiles = new Rect[n];
            for (int i = 0; i < n; i++) partnerTiles[i] = new Rect(sx + padS, panelY + padS + i * pitch, tile, tile);
        }

        // Bottom-right spotlight card (reads live Dashboard banners/news OR bundled offline card)
        int bnW = Math.round(142 * s), bnH = Math.round(78 * s);
        int bnX = width - Math.max(8, Math.round(22 * s)) - bnW;
        int bnY = Math.max(clusterY + bh + 10, height - Math.max(8, Math.round(18 * s)) - bnH);
        Rect candidate = new Rect(bnX, bnY, bnW, bnH);
        Rect column = new Rect(menuCard.x() - 4, top, menuCard.w() + 8, versionY + 9 - top);
        banner = bnW >= 84 && bnY + bnH <= height - 3 && !candidate.intersects(column) ? candidate : null;
    }

    /** Computes a bounded detail card next to a hovered/selected server tile on the left rail. */
    public static Rect serverPopup(Rect rail, Rect tile, int popupW, int popupH, int screenW, int screenH) {
        if (rail == null) return new Rect(8, 8, Math.min(popupW, screenW - 16), Math.min(popupH, screenH - 16));
        int x = Math.min(screenW - popupW - 8, rail.right() + 8);
        int anchorY = tile != null ? tile.y() - 6 : rail.y();
        int y = Math.max(8, Math.min(screenH - popupH - 8, anchorY));
        return new Rect(x, y, Math.min(popupW, Math.max(80, screenW - x - 8)), Math.min(popupH, screenH - 16));
    }

    private static Rect[] cluster(int width, int margin, int iconGap, int y, int bh, int chipW) {
        // out[0..4] = 5 square icon buttons, out[5] = profile chip, out[6] = bell icon button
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
