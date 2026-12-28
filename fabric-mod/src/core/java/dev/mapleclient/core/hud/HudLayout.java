package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModContext;

import java.util.ArrayList;
import java.util.Locale;
import java.util.List;

/**
 * The HUD editing model: which widgets are in the layout, which are switched off, which have been removed and can be restored,
 * and where they are. It only talks to {@link HudElement} and the config, so editing the HUD never involves gameplay code.
 * <ul>
 * <li><b>Disable</b> switches a widget off but leaves it in the layout, still configured and shown dimmed in the editor.</li>
 * <li><b>Remove</b> takes it out of the layout; it can be restored from the widget list.</li>
 * </ul>
 * Both keep the saved position and settings. A widget that is also a gameplay module (see {@link HudMod}) follows that module's
 * switch for enabled/disabled.
 */
public final class HudLayout {
    private HudLayout() { }

    /** Drawn on the HUD: switched on and not removed. */
    public static boolean isActive(HudElement e, MapleConfig c) { return e.visible(c); }
    /** Part of the layout (shown in the editor, possibly dimmed): not removed. */
    public static boolean isPresent(HudElement e, MapleConfig c) { return !e.removed(c); }
    /** In the layout but switched off. */
    public static boolean isDisabled(HudElement e, MapleConfig c) { return !e.removed(c) && !e.enabled(c); }
    public static boolean isRemoved(HudElement e, MapleConfig c) { return e.removed(c); }
    public static boolean isLocked(HudElement e, MapleConfig c) { return e != null && c != null && "true".equals(c.getString(MapleConfig.key("hud.lock.", e.id()), "false")); }
    public static void setLocked(HudElement e, MapleConfig c, boolean locked) { if (e != null && c != null) c.put(MapleConfig.key("hud.lock.", e.id()), Boolean.toString(locked)); }

    /** Switches a widget off; it stays in the layout, configured, and can be enabled again where it is. */
    public static void disable(HudElement e, MapleConfig c) { e.setEnabled(c, false); }
    public static void enable(HudElement e, MapleConfig c) { e.setEnabled(c, true); }
    /** Takes a widget out of the layout. Its position and settings are kept. */
    public static void remove(HudElement e, MapleConfig c) { e.setRemoved(c, true); }
    /** Puts a removed widget back in the layout, switched on, at the position it had. */
    public static void restore(HudElement e, MapleConfig c) { e.setRemoved(c, false); e.setEnabled(c, true); }

    /** Widgets drawn on the HUD, in registration (draw) order. */
    public static List<HudElement> active(List<HudElement> all, MapleConfig c) {
        List<HudElement> out = new ArrayList<HudElement>();
        for (int i = 0; i < all.size(); i++) if (all.get(i).visible(c)) out.add(all.get(i));
        return out;
    }
    /** Widgets in the layout (what the editor shows, including disabled ones), in draw order. */
    public static List<HudElement> present(List<HudElement> all, MapleConfig c) {
        List<HudElement> out = new ArrayList<HudElement>();
        for (int i = 0; i < all.size(); i++) if (!all.get(i).removed(c)) out.add(all.get(i));
        return out;
    }
    /** Widgets that can be restored from the widget list. */
    public static List<HudElement> removed(List<HudElement> all, MapleConfig c) {
        List<HudElement> out = new ArrayList<HudElement>();
        for (int i = 0; i < all.size(); i++) if (all.get(i).removed(c)) out.add(all.get(i));
        return out;
    }
    /** The topmost widget in the layout under the pointer (later widgets draw on top), allowing {@code pad} units around its box; null if none. */
    public static HudElement hit(List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight, double mx, double my, int pad) {
        for (int i = all.size() - 1; i >= 0; i--) {
            HudElement e = all.get(i);
            if (e.removed(c)) continue;
            int x = e.x(c, screenWidth), y = e.y(c, screenHeight);
            if (mx >= x - pad && mx <= x + e.width() + pad && my >= y - pad && my <= y + e.height() + pad) return e;
        }
        return null;
    }
    /**
     * Puts a widget the player has never moved into the first free place below its default one, so adding several does not stack them on
     * top of each other. Leaves it where it is when it is already free, was placed before, or nothing below is free.
     */
    public static void placeFree(HudElement e, List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight) {
        if (!c.getString(MapleConfig.key("hud.x.", e.id()), "").isEmpty()) return;
        int x = e.x(c, screenWidth), start = e.y(c, screenHeight), y = start, w = e.width(), h = e.height();
        for (int i = 0; i < all.size(); i++) {
            HudElement other = all.get(i);
            if (other == e || other.removed(c)) continue;
            int ox = other.x(c, screenWidth), oy = other.y(c, screenHeight);
            if (x < ox + other.width() && ox < x + w && y < oy + other.height() && oy < y + h) {
                y = oy + other.height() + 4;
                i = -1;
            }
        }
        if (y != start && y + h <= screenHeight) e.setPosition(c, x, y, screenWidth, screenHeight);
    }

    /**
     * Switches a mod on or off for the player, from a menu or a key. A widget that comes back into the layout this way gets a free place,
     * as it does in the HUD editor.
     */
    public static void switchMod(MapleMod mod, boolean on, MapleConfig c, ModContext context) {
        boolean back = on && mod instanceof HudElement && ((HudElement) mod).removed(c);
        mod.setEnabled(c, on);
        if (back) placeFree((HudElement) mod, HudElementRegistry.all(), c, context.screenWidth(), context.screenHeight());
    }

    /** Moves a widget back to its default place. */
    public static void resetPosition(HudElement e, MapleConfig c, int screenWidth, int screenHeight) {
        c.put(MapleConfig.key("hud.anchor.", e.id()), e.defaultAnchor());
        c.put(MapleConfig.key("hud.fromx.", e.id()), "");
        c.put(MapleConfig.key("hud.fromy.", e.id()), "");
        c.put(MapleConfig.key("hud.x.", e.id()), Integer.toString(HudElement.clamp(e.defaultX(), 0, Math.max(0, screenWidth - e.width()))));
        c.put(MapleConfig.key("hud.y.", e.id()), Integer.toString(HudElement.clamp(e.defaultY(screenHeight), 0, Math.max(0, screenHeight - e.height()))));
    }

    /** Moves a widget by a whole number of GUI units, clamped to the screen; used by the arrow keys in the editor. */
    public static void nudge(HudElement e, MapleConfig c, int dx, int dy, int screenWidth, int screenHeight) {
        if (isLocked(e, c)) return;
        e.setPosition(c, e.x(c, screenWidth) + dx, e.y(c, screenHeight) + dy, screenWidth, screenHeight);
    }

    /** The widgets whose name contains {@code query} (ignoring case and surrounding spaces); everything for an empty query. */
    public static List<HudElement> filter(List<HudElement> all, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<HudElement> out = new ArrayList<HudElement>();
        for (int i = 0; i < all.size(); i++) {
            HudElement e = all.get(i);
            if (q.isEmpty() || e.label().toLowerCase(Locale.ROOT).contains(q) || e.id().toLowerCase(Locale.ROOT).contains(q)) out.add(e);
        }
        return out;
    }
}
