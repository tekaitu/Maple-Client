package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;

import java.util.List;

/**
 * Where widgets are drawn. That is where the player put them, except that linked widgets make room: when one of them has grown since they
 * were put together, its neighbours move over, away from the side of the screen they belong to, and return when it shrinks.
 *
 * <p>The size a widget had when it was placed is remembered under {@code hud.size.*}. Nothing is stored while widgets make room. One
 * object serves one HUD and allocates nothing from frame to frame while the config stays the same.
 */
public final class HudPlaces {
    private MapleConfig config;
    private int revision = -1;
    private int[] group = {}, restWidth = {}, restHeight = {}, x = {}, y = {}, width = {}, height = {};
    private int[] restX = {}, restY = {};
    private boolean[] shown = {}, visible = {};
    /** The widget that is being resized by hand and must not give way itself, or -1. */
    private int held = -1;

    private static String sizeKey(HudElement e) { return MapleConfig.key("hud.size.", e.id()); }
    /** The size its neighbours were placed beside, as {@code WxH}; empty when it was never placed. */
    static String size(HudElement e, MapleConfig c) { return c.getString(sizeKey(e), ""); }
    static void setSize(HudElement e, MapleConfig c, String size) { if (!size.equals(size(e, c))) c.put(sizeKey(e), size); }
    static String sizeNow(HudElement e) { return e.width() + "x" + e.height(); }

    public int x(int index) { return x[index]; }
    public int y(int index) { return y[index]; }
    /** The widget's size as of the last update; only for a visible one. */
    public int width(int index) { return width[index]; }
    public int height(int index) { return height[index]; }
    /** The group of linked widgets it belongs to, or 0. */
    public int group(int index) { return group[index]; }

    /** Works out this frame's places; {@code all} are the widgets the other methods number. */
    public HudPlaces update(List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight) { return update(all, c, screenWidth, screenHeight, true); }

    /** Like {@link #update}, but only for widgets that are drawn: the others are not even measured, and have no place. */
    public HudPlaces updateVisible(List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight) { return update(all, c, screenWidth, screenHeight, false); }

    /** Whether the widget is drawn, as of the last update. */
    public boolean visible(int index) { return visible[index]; }

    private HudPlaces update(List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight, boolean hidden) {
        int count = all.size();
        if (config != c || revision != c.revision() || group.length != count) read(all, c);
        int groups = 0;
        for (int i = 0; i < count; i++) {
            HudElement e = all.get(i);
            visible[i] = e.visible(c);
            if (!visible[i] && !hidden) continue;
            width[i] = e.width();
            height[i] = e.height();
            x[i] = HudElement.x(e, c, screenWidth, width[i]);
            y[i] = HudElement.y(e, c, screenHeight, height[i]);
            groups = Math.max(groups, group[i]);
        }
        if (groups == 0) return this;
        for (int i = 0; i < count; i++) {
            if (group[i] == 0) continue;
            HudElement e = all.get(i);
            shown[i] = restWidth[i] > 0 && visible[i];
            if (!visible[i] && !hidden) continue;
            restX[i] = HudElement.x(e, c, screenWidth, restWidth[i]);
            restY[i] = HudElement.y(e, c, screenHeight, restHeight[i]);
        }
        for (int g = 1; g <= groups; g++) {
            makeRoom(g, x, width, restX, restWidth, restY, restHeight, screenWidth);
            makeRoom(g, y, height, restY, restHeight, restX, restWidth, screenHeight);
        }
        return this;
    }

    /**
     * Places for the widgets beside one that the player is resizing in the editor. It remembers how they stand now; {@link #resized} then
     * moves them for good, always starting from there, so that making a widget large and small again changes nothing.
     */
    static HudPlaces resizing(int index, List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight) {
        HudPlaces now = new HudPlaces().update(all, c, screenWidth, screenHeight);
        now.held = index;
        for (int i = 0; i < all.size(); i++) {
            HudElement e = all.get(i);
            now.shown[i] = e.visible(c) || i == index;
            now.restX[i] = now.x[i];
            now.restY[i] = now.y[i];
            now.restWidth[i] = e.width();
            now.restHeight[i] = e.height();
        }
        return now;
    }

    /** The widget is at a new place or has a new size. */
    void resized(int left, int top, List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight) {
        for (int i = 0; i < all.size(); i++) {
            x[i] = i == held ? left : restX[i];
            y[i] = i == held ? top : restY[i];
            width[i] = i == held ? all.get(i).width() : restWidth[i];
            height[i] = i == held ? all.get(i).height() : restHeight[i];
        }
        makeRoom(group[held], x, width, restX, restWidth, restY, restHeight, screenWidth);
        makeRoom(group[held], y, height, restY, restHeight, restX, restWidth, screenHeight);
        for (int i = 0; i < all.size(); i++) if (group[i] == group[held] && shown[i]) all.get(i).setPosition(c, x[i], y[i], screenWidth, screenHeight);
    }

    boolean isResizing(int index) { return held == index; }

    private void read(List<HudElement> all, MapleConfig c) {
        int count = all.size();
        if (group.length != count) {
            group = new int[count]; restWidth = new int[count]; restHeight = new int[count];
            x = new int[count]; y = new int[count]; width = new int[count]; height = new int[count];
            restX = new int[count]; restY = new int[count];
            shown = new boolean[count];
            visible = new boolean[count];
        }
        for (int i = 0; i < count; i++) {
            HudElement e = all.get(i);
            group[i] = HudLinks.group(e, all, c);
            restWidth[i] = restHeight[i] = 0;
            String size = group[i] == 0 ? "" : size(e, c);
            int cross = size.indexOf('x');
            if (cross < 1) continue;
            try {
                int w = Integer.parseInt(size.substring(0, cross)), h = Integer.parseInt(size.substring(cross + 1));
                if (w > 0 && h > 0) { restWidth[i] = w; restHeight[i] = h; }
            } catch (NumberFormatException damaged) { /* It then stays where it is. */ }
        }
        config = c;
        revision = c.revision();
    }

    /** Keeps the gaps between neighbours along one axis at least as large as they were when the player made them. */
    private void makeRoom(int g, int[] at, int[] size, int[] restAt, int[] rest, int[] acrossAt, int[] across, int screen) {
        int count = group.length;
        boolean moved = true;
        // Each pass can push one neighbour further, so a row needs as many passes as it has widgets.
        for (int pass = 0; moved && pass < count; pass++) {
            moved = false;
            for (int a = 0; a < count; a++) {
                if (group[a] != g || !shown[a]) continue;
                for (int b = 0; b < count; b++) {
                    if (b == a || group[b] != g || !shown[b]) continue;
                    int gap = restAt[b] - restAt[a] - rest[a];
                    boolean beside = acrossAt[a] < acrossAt[b] + across[b] && acrossAt[b] < acrossAt[a] + across[a];
                    if (gap < 0 || !beside) continue;
                    int missing = at[a] + size[a] + gap - at[b];
                    if (missing <= 0) continue;
                    if (firstMoves(a, b, restAt, rest, screen)) at[a] -= missing;
                    else at[b] += missing;
                    moved = true;
                }
            }
        }
        for (int i = 0; i < count; i++) if (group[i] == g && shown[i]) at[i] = HudElement.clamp(at[i], 0, Math.max(0, screen - size[i]));
    }

    /** Of two neighbours the one farther from the side they are held to moves; {@code a} is the left or upper one. */
    private boolean firstMoves(int a, int b, int[] at, int[] size, int screen) {
        if (held == a || held == b) return held == b;
        if (HudElement.side(at[b], screen, size[b]).startsWith("END")) return true;
        if (HudElement.side(at[a], screen, size[a]).startsWith("START")) return false;
        return Math.abs(at[a] * 2 + size[a] - screen) > Math.abs(at[b] * 2 + size[b] - screen);
    }
}
