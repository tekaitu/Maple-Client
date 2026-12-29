package dev.mapleclient.core.compose;

import java.util.Arrays;

/**
 * Where the game's own HUD elements are, in GUI units. The adapter calls {@link #beginFrame} before the game draws its HUD and
 * {@link #drawn} from the places where the game draws an element, with the very rectangles the game uses; nothing is guessed from the
 * scoreboard's or boss bar's contents. An element that was not drawn is not there, also when a widget has taken its place.
 *
 * <p>The areas read here are those of the frame before, because the widgets are drawn below the server's elements. An area grows at once
 * but shrinks and leaves only after a moment ({@link GameArea}), so that a scoreboard whose lines change in length every second does not
 * make widgets twitch. Used from the render thread only; allocates nothing.
 */
public final class GameHud {
    private static final int N = GameArea.ALL.length;
    /** The HUD of this game. */
    public static final GameHud LIVE = new GameHud();

    /** Left, top, right and bottom of every area: as drawn in this frame, and as the widgets see it. */
    private final int[] now = new int[N * 4], kept = new int[N * 4];
    private final boolean[] drawn = new boolean[N], there = new boolean[N];
    private final long[] agreed = new long[N];
    private int revision;

    /** A new frame of the game's HUD starts; what was reported since the last call becomes the current state. */
    public void beginFrame(long millis) {
        for (int i = 0; i < N; i++) {
            int at = i * 4;
            if (drawn[i]) {
                if (!there[i] || same(at)) {
                    if (!there[i]) take(i, at);
                    agreed[i] = millis;
                } else if (millis - agreed[i] >= GameArea.ALL[i].holdMillis) {
                    take(i, at);
                    agreed[i] = millis;
                } else grow(at);
            } else if (there[i] && millis - agreed[i] >= GameArea.ALL[i].holdMillis) {
                there[i] = false;
                revision++;
            }
            drawn[i] = false;
        }
    }

    /** The game draws (part of) this element here in this frame. Several parts add up to one area. */
    public void drawn(GameArea area, int left, int top, int right, int bottom) {
        if (right <= left || bottom <= top) return;
        int i = area.ordinal(), at = i * 4;
        if (!drawn[i]) {
            drawn[i] = true;
            now[at] = left; now[at + 1] = top; now[at + 2] = right; now[at + 3] = bottom;
            return;
        }
        now[at] = Math.min(now[at], left);
        now[at + 1] = Math.min(now[at + 1], top);
        now[at + 2] = Math.max(now[at + 2], right);
        now[at + 3] = Math.max(now[at + 3], bottom);
    }

    /** Another world or server: nothing is there until it is drawn again. */
    public void clear() {
        Arrays.fill(drawn, false);
        Arrays.fill(there, false);
        revision++;
    }

    public boolean there(GameArea area) { return there[area.ordinal()]; }
    public int left(GameArea area) { return kept[area.ordinal() * 4]; }
    public int top(GameArea area) { return kept[area.ordinal() * 4 + 1]; }
    public int right(GameArea area) { return kept[area.ordinal() * 4 + 2]; }
    public int bottom(GameArea area) { return kept[area.ordinal() * 4 + 3]; }
    /** Where the player list starts: below the boss bars, unless it is so long that it would then leave the screen. */
    public int listTop(int vanilla, int screenHeight) {
        if (!there(GameArea.BOSS_BARS)) return vanilla;
        int room = there(GameArea.PLAYER_LIST) ? screenHeight - (bottom(GameArea.PLAYER_LIST) - top(GameArea.PLAYER_LIST)) - 2 : screenHeight / 2;
        return Math.max(vanilla, Math.min(bottom(GameArea.BOSS_BARS) + 5, room));
    }

    /** Changes whenever any area does. */
    public int revision() { return revision; }

    private boolean same(int at) { return now[at] == kept[at] && now[at + 1] == kept[at + 1] && now[at + 2] == kept[at + 2] && now[at + 3] == kept[at + 3]; }

    private void take(int i, int at) {
        System.arraycopy(now, at, kept, at, 4);
        there[i] = true;
        revision++;
    }

    private void grow(int at) {
        int l = Math.min(kept[at], now[at]), t = Math.min(kept[at + 1], now[at + 1]), r = Math.max(kept[at + 2], now[at + 2]), b = Math.max(kept[at + 3], now[at + 3]);
        if (l == kept[at] && t == kept[at + 1] && r == kept[at + 2] && b == kept[at + 3]) return;
        kept[at] = l; kept[at + 1] = t; kept[at + 2] = r; kept[at + 3] = b;
        revision++;
    }
}
