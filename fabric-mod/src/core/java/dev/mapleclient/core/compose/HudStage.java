package dev.mapleclient.core.compose;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudPlaces;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.theme.Appearance;

import java.util.List;

/**
 * Puts Maple's widgets on the screen together with what the game and the server draw there ({@link GameHud}). A widget stands where the
 * player put it. While something of the game needs that place, it moves the shortest way to a free one, hides or stays, as the player
 * chose, and comes back afterwards. Nothing of this is saved: the layout stays the player's own.
 *
 * <p>Linked widgets move as one block. Free places are only looked for when a widget is in the way of something and that has changed;
 * a frame in which nothing changes only compares numbers and allocates nothing.
 */
public final class HudStage {
    /** What a widget does when something of the game needs its place. */
    public static final String MOVE = "Move aside", HIDE = "Hide", STAY = "Stay";
    /** Space kept free around the game's elements. */
    static final int GAP = 2;
    private static final int GLIDE_MILLIS = 160;

    private final GameHud game;
    private final HudPlaces places = new HudPlaces();
    /** One block per widget or group of linked widgets: the first widget in it, the hull at home, and how far it is moved. */
    private int[] block = {}, l = {}, t = {}, r = {}, b = {}, dx = {}, dy = {}, homeL = {}, homeT = {}, homeR = {}, homeB = {};
    private float[] shownX = {}, shownY = {};
    private boolean[] visible = {}, hidden = {}, seen = {};
    private int solvedRevision = -1, screenWidth, screenHeight;
    private long lastMillis;
    private boolean moveAside;

    public HudStage(GameHud game) { this.game = game; }

    public boolean visible(int index) { return visible[index]; }
    public int x(int index) { return places.x(index) + Math.round(shownX[block[index]]); }
    public int y(int index) { return places.y(index) + Math.round(shownY[block[index]]); }

    /** Works out this frame's places; {@code all} are the widgets the other methods number. */
    public HudStage update(List<HudElement> all, ModContext context, int width, int height, long millis) {
        MapleConfig config = context.config();
        int count = all.size();
        if (block.length != count) {
            block = new int[count]; l = new int[count]; t = new int[count]; r = new int[count]; b = new int[count];
            dx = new int[count]; dy = new int[count];
            homeL = new int[count]; homeT = new int[count]; homeR = new int[count]; homeB = new int[count];
            shownX = new float[count]; shownY = new float[count];
            visible = new boolean[count]; hidden = new boolean[count]; seen = new boolean[count];
            solvedRevision = -1;
        }
        places.updateVisible(all, config, width, height);
        String mode = Appearance.besideGame(config);
        boolean covered = Appearance.hideCovered(config), changed = solvedRevision != game.revision() || screenWidth != width || screenHeight != height || moveAside != MOVE.equals(mode);
        moveAside = MOVE.equals(mode);
        screenWidth = width;
        screenHeight = height;

        // Hulls. A block is numbered by its first widget; the others only point to it.
        for (int i = 0; i < count; i++) {
            visible[i] = places.visible(i) && all.get(i).hasContent(context);
            hidden[i] = false;
            block[i] = i;
            if (!visible[i]) { changed |= seen[i]; seen[i] = false; continue; }
            int left = places.x(i), top = places.y(i), right = left + places.width(i), bottom = top + places.height(i), g = places.group(i);
            if (g > 0) for (int j = 0; j < i; j++) if (visible[j] && places.group(j) == g) { block[i] = block[j]; break; }
            int at = block[i];
            if (at == i) { l[i] = left; t[i] = top; r[i] = right; b[i] = bottom; }
            else { l[at] = Math.min(l[at], left); t[at] = Math.min(t[at], top); r[at] = Math.max(r[at], right); b[at] = Math.max(b[at], bottom); }
        }
        for (int i = 0; i < count; i++) {
            if (!visible[i] || block[i] != i) continue;
            if (!seen[i] || l[i] != homeL[i] || t[i] != homeT[i] || r[i] != homeR[i] || b[i] != homeB[i]) {
                homeL[i] = l[i]; homeT[i] = t[i]; homeR[i] = r[i]; homeB[i] = b[i];
                changed = true;
            }
        }

        if (changed) {
            solve(count, STAY.equals(mode));
            solvedRevision = game.revision();
        }
        float step = lastMillis == 0 || !Appearance.animations(config) ? 1 : Math.min(1, (millis - lastMillis) / (float) GLIDE_MILLIS * 2.5f);
        lastMillis = millis;
        for (int i = 0; i < count; i++) {
            if (!visible[i] || block[i] != i) continue;
            // A widget that just appeared is where it belongs; the others glide there.
            shownX[i] = seen[i] ? glide(shownX[i], dx[i], step) : dx[i];
            shownY[i] = seen[i] ? glide(shownY[i], dy[i], step) : dy[i];
            seen[i] = true;
            hidden[i] = HIDE.equals(mode) && hit(l[i], t[i], r[i], b[i], false) || covered && hit(l[i] + dx[i], t[i] + dy[i], r[i] + dx[i], b[i] + dy[i], true);
        }
        for (int i = 0; i < count; i++) if (visible[i] && hidden[block[i]]) visible[i] = false;
        return this;
    }

    private static float glide(float from, int to, float step) {
        float next = from + (to - from) * step;
        return Math.abs(to - next) < 0.5f ? to : next;
    }

    /** Whether a rectangle touches something of the game: what the player opened over it, or everything else. */
    private boolean hit(int left, int top, int right, int bottom, boolean covering) {
        for (GameArea area : GameArea.ALL) {
            if (area.covers() != covering || !game.there(area)) continue;
            int gap = covering ? 0 : GAP;
            if (left < game.right(area) + gap && game.left(area) - gap < right && top < game.bottom(area) + gap && game.top(area) - gap < bottom) return true;
        }
        return false;
    }

    private void solve(int count, boolean stay) {
        for (int i = 0; i < count; i++) {
            if (!visible[i] || block[i] != i) continue;
            int oldX = dx[i], oldY = dy[i];
            dx[i] = dy[i] = 0;
            if (stay || !moveAside || !hit(l[i], t[i], r[i], b[i], false)) continue;
            // Where it stands already is good as long as it is free, so that small changes of the scoreboard don't make it jump.
            if ((oldX != 0 || oldY != 0) && free(i, oldX, oldY, count) && !shorter(i, Math.abs(oldX) + Math.abs(oldY) - 24, count)) { dx[i] = oldX; dy[i] = oldY; continue; }
            find(i, count, Integer.MAX_VALUE, true);
        }
    }

    private boolean shorter(int i, int limit, int count) { return limit > 0 && find(i, count, limit, false); }

    /** The nearest free place. Straight moves come first; nothing is changed when there is none, so the widget then stays below the game's element. */
    private boolean find(int i, int count, int limit, boolean apply) {
        int best = limit, bestX = 0, bestY = 0, n = GameArea.ALL.length * 2, w = r[i] - l[i], h = b[i] - t[i];
        for (int a = -1; a < n; a++) {
            if (a >= 0 && !game.there(GameArea.ALL[a / 2])) continue;
            int x = a < 0 ? 0 : edge(a, w, true) - l[i];
            for (int c = -1; c < n; c++) {
                if (a < 0 && c < 0 || c >= 0 && !game.there(GameArea.ALL[c / 2])) continue;
                int y = c < 0 ? 0 : edge(c, h, false) - t[i], cost = Math.abs(x) + Math.abs(y);
                if (cost < best && free(i, x, y, count)) { best = cost; bestX = x; bestY = y; }
            }
        }
        // Beside another widget that is in the way there.
        for (int j = 0; j < count; j++) {
            if (j == i || !visible[j] || block[j] != j) continue;
            for (int k = 0; k < 4; k++) {
                int x = k == 0 ? l[j] + dx[j] - GAP - r[i] : k == 1 ? r[j] + dx[j] + GAP - l[i] : 0, y = k == 2 ? t[j] + dy[j] - GAP - b[i] : k == 3 ? b[j] + dy[j] + GAP - t[i] : 0;
                int cost = Math.abs(x) + Math.abs(y);
                if (cost < best && free(i, x, y, count)) { best = cost; bestX = x; bestY = y; }
            }
        }
        if (best == limit) return false;
        if (apply) { dx[i] = bestX; dy[i] = bestY; }
        return true;
    }

    /** The coordinate that puts something of this size just before or just after an area. */
    private int edge(int n, int size, boolean across) {
        GameArea area = GameArea.ALL[n / 2];
        if (n % 2 == 0) return (across ? game.left(area) : game.top(area)) - GAP - size;
        return (across ? game.right(area) : game.bottom(area)) + GAP;
    }

    /** Whether the block could stand there: on the screen, clear of the game's elements and the crosshair, and not on a widget it wasn't on before. */
    private boolean free(int i, int x, int y, int count) {
        int left = l[i] + x, top = t[i] + y, right = r[i] + x, bottom = b[i] + y;
        if (left < 0 || top < 0 || right > screenWidth || bottom > screenHeight || hit(left, top, right, bottom, false)) return false;
        int cx = screenWidth / 2, cy = screenHeight / 2;
        if (left < cx + 16 && right > cx - 16 && top < cy + 16 && bottom > cy - 16) return false;
        for (int j = 0; j < count; j++) {
            if (j == i || !visible[j] || block[j] != j) continue;
            // Widgets later in the list have not moved yet; they are counted where they stand, unless they have to go as well.
            int ox = j < i ? dx[j] : 0, oy = j < i ? dy[j] : 0;
            boolean there = left < r[j] + ox && l[j] + ox < right && top < b[j] + oy && t[j] + oy < bottom;
            boolean athome = l[i] < r[j] && l[j] < r[i] && t[i] < b[j] && t[j] < b[i];
            if (there && !athome && !(j > i && hit(l[j], t[j], r[j], b[j], false))) return false;
        }
        return true;
    }
}
