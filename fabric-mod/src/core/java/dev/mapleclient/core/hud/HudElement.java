package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;

/**
 * One widget on the HUD. Its position and state are stored in the player's config under {@code hud.*} keys, so they survive
 * restarts and travel with profiles. A widget has two independent states: <b>disabled</b> (switched off but still part of the
 * layout, configured and shown dimmed in the editor, so it can be enabled again in place) and <b>removed</b> (taken out of the
 * layout; it can be restored from the widget list). Either way it keeps its saved position and settings.
 */
public interface HudElement {
    String id();
    String label();
    int width();
    int height();

    /** Whether the widget is switched on ({@link HudLayout#enable} / {@link HudLayout#disable}). A widget that is also a module follows the module's switch. */
    default boolean enabled(MapleConfig config) { return config.getBoolean(MapleConfig.key("hud.enabled.", id()), true); }
    default void setEnabled(MapleConfig config, boolean value) { config.put(MapleConfig.key("hud.enabled.", id()), Boolean.toString(value)); }

    /** Whether the widget has been taken out of the layout ({@link HudLayout#remove} / {@link HudLayout#restore}). */
    default boolean removed(MapleConfig config) { return config.getBoolean(MapleConfig.key("hud.removed.", id()), startsRemoved() && !enabled(config)); }
    default void setRemoved(MapleConfig config, boolean value) { config.put(MapleConfig.key("hud.removed.", id()), Boolean.toString(value)); }
    /** Whether a new player finds this widget in the widget list rather than already placed in the layout. */
    default boolean startsRemoved() { return false; }
    /** Whether the widget is drawn on the HUD: switched on and not removed. */
    default boolean visible(MapleConfig config) { return enabled(config) && !removed(config); }
    /** Whether it has anything to show right now. A widget without is not drawn, and nothing makes room for it. */
    default boolean hasContent(dev.mapleclient.core.module.ModContext context) { return true; }
    /** Where the player put it. {@link HudPlaces} says where it is drawn. */
    default int x(MapleConfig config, int screenWidth) { return x(this, config, screenWidth, width()); }
    default int y(MapleConfig config, int screenHeight) { return y(this, config, screenHeight, height()); }

    /** The place of a widget if it were {@code width} wide. */
    static int x(HudElement e, MapleConfig config, int screenWidth, int width) {
        String anchor = config.getString(MapleConfig.key("hud.anchor.", e.id()), e.defaultAnchor());
        if (anchor.equals("TOP_RIGHT") || anchor.equals("BOTTOM_RIGHT")) return Math.max(0, screenWidth - width - 8);
        if (anchor.equals("TOP_CENTER") || anchor.equals("BOTTOM_CENTER")) return Math.max(0, (screenWidth - width) / 2);
        return place(config.getString(MapleConfig.key("hud.fromx.", e.id()), ""), config.getInt(MapleConfig.key("hud.x.", e.id()), e.defaultX()), screenWidth, width);
    }

    static int y(HudElement e, MapleConfig config, int screenHeight, int height) {
        String anchor = config.getString(MapleConfig.key("hud.anchor.", e.id()), e.defaultAnchor());
        // In the middle the bottom edge belongs to the hotbar, the health and food rows and the held item's name.
        if (anchor.startsWith("BOTTOM_"))
            return clamp(screenHeight - height - (anchor.equals("BOTTOM_CENTER") ? 64 : 8), 0, Math.max(0, screenHeight - height));
        return place(config.getString(MapleConfig.key("hud.fromy.", e.id()), ""), config.getInt(MapleConfig.key("hud.y.", e.id()), e.defaultY(screenHeight)), screenHeight, height);
    }

    /**
     * Stores an explicit position. Besides the plain coordinates it remembers the distance from the nearest side (or the centre) of the
     * screen, so the widget stays in its corner when the window, the GUI scale or the widget's own size changes. Older Maple versions and
     * profiles only know the coordinates; without a remembered side those are used.
     */
    default void setPosition(MapleConfig config, int x, int y, int screenWidth, int screenHeight) {
        if (!config.getString(MapleConfig.key("hud.anchor.", id()), defaultAnchor()).equals("TOP_LEFT")) config.put(MapleConfig.key("hud.anchor.", id()), "TOP_LEFT");
        int left = clamp(x, 0, Math.max(0, screenWidth - width())), top = clamp(y, 0, Math.max(0, screenHeight - height()));
        config.put(MapleConfig.key("hud.x.", id()), Integer.toString(left));
        config.put(MapleConfig.key("hud.y.", id()), Integer.toString(top));
        config.put(MapleConfig.key("hud.fromx.", id()), side(left, screenWidth, width()));
        config.put(MapleConfig.key("hud.fromy.", id()), side(top, screenHeight, height()));
        HudPlaces.setSize(this, config, HudPlaces.sizeNow(this));
    }

    /** {@code START:n}, {@code CENTER:n} or {@code END:n}, for the third of the screen the middle of the widget is in. */
    static String side(int start, int screen, int size) {
        int middle = start * 2 + size;
        if (middle * 3 < screen * 2) return "START:" + start;
        if (middle * 3 > screen * 4) return "END:" + (screen - size - start);
        return "CENTER:" + (start - (screen - size) / 2);
    }

    /** Where a remembered side puts the widget now; anything unreadable falls back to the plain coordinate. */
    static int place(String side, int coordinate, int screen, int size) {
        int start = coordinate, colon = side.indexOf(':');
        if (colon > 0) {
            try {
                int distance = Integer.parseInt(side.substring(colon + 1));
                String name = side.substring(0, colon);
                if (name.equals("END")) start = screen - size - distance;
                else if (name.equals("CENTER")) start = (screen - size) / 2 + distance;
                else if (name.equals("START")) start = distance;
            } catch (NumberFormatException damaged) { start = coordinate; }
        }
        return clamp(start, 0, Math.max(0, screen - size));
    }

    /** Where the element sits until the player moves it. */
    default String defaultAnchor() { return "TOP_LEFT"; }
    default int defaultX() { return 8; }
    default int defaultY(int screenHeight) { return 8; }

    /** Draws the widget with its top-left corner at {@code (x, y)}. */
    void render(Canvas canvas, int x, int y, float tickDelta, ModContext context);

    static int clamp(int n, int min, int max) { return Math.max(min, Math.min(max, n)); }
}
