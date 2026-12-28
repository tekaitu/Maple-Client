package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;

import java.util.List;

/**
 * Widgets the player tied together in the HUD editor so that they move as one. Linked widgets share a name stored under
 * {@code hud.link.*}, which therefore travels with profiles and comes back when a layout is undone. A widget on its own has none.
 */
public final class HudLinks {
    private HudLinks() { }

    private static String key(HudElement e) { return MapleConfig.key("hud.link.", e.id()); }
    private static String name(HudElement e, MapleConfig c) { return c.getString(key(e), ""); }

    /** A number shared by all widgets linked to this one, or 0 when it is not linked. */
    public static int group(HudElement e, List<HudElement> all, MapleConfig c) {
        String name = name(e, c);
        if (name.isEmpty()) return 0;
        for (int i = 0; i < all.size(); i++) if (name(all.get(i), c).equals(name)) return i + 1;
        return 0;
    }

    /** Ties two widgets, and everything each was already linked to, together where they are now. If one part was locked, all of it is. */
    public static void link(HudElement a, HudElement b, List<HudElement> all, MapleConfig c, int screenWidth, int screenHeight) {
        if (a == b) return;
        HudPlaces places = new HudPlaces().update(all, c, screenWidth, screenHeight);
        String keep = name(a, c), join = name(b, c);
        if (keep.isEmpty()) keep = join.isEmpty() ? unused(a.id(), all, c) : join;
        boolean locked = false;
        for (HudElement e : all) {
            if (e != a && e != b && !(name(e, c).equals(keep) || !join.isEmpty() && name(e, c).equals(join))) continue;
            c.put(key(e), keep);
            int x = places.x(all.indexOf(e)), y = places.y(all.indexOf(e));
            if (x != e.x(c, screenWidth) || y != e.y(c, screenHeight)) e.setPosition(c, x, y, screenWidth, screenHeight);
            else HudPlaces.setSize(e, c, HudPlaces.sizeNow(e));
            locked |= HudLayout.isLocked(e, c);
        }
        if (!locked) return;
        for (HudElement e : all) if (name(e, c).equals(keep)) HudLayout.setLocked(e, c, true);
    }

    /** Takes a widget out of its group. The last one left is no longer linked either. */
    public static void unlink(HudElement e, List<HudElement> all, MapleConfig c) {
        String name = name(e, c);
        if (name.isEmpty()) return;
        c.put(key(e), "");
        HudElement last = null;
        for (HudElement other : all) {
            if (!name(other, c).equals(name)) continue;
            if (last != null) return;
            last = other;
        }
        if (last != null) c.put(key(last), "");
    }

    /** A group can outlive the widget it was named after, which may then start another. */
    private static String unused(String base, List<HudElement> all, MapleConfig c) {
        String name = base;
        for (int n = 2, i = 0; i < all.size(); i++) {
            if (!name(all.get(i), c).equals(name)) continue;
            name = base + "-" + n++;
            i = -1;
        }
        return name;
    }
}
