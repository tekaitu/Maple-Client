package dev.mapleclient.client;

import dev.mapleclient.client.nativeui.MapleUiNative;
import net.minecraft.client.gui.screens.Screen;

/** Opens Maple's mods menu: the shared screen every Minecraft version has, or the older Java menu where Maple-UI can't load. */
public final class MapleMenus {
    private MapleMenus() { }

    public static Screen mods(Screen parent) { return at(parent, ""); }
    public static Screen appearance(Screen parent) { return at(parent, "appearance"); }
    public static Screen profiles(Screen parent) { return at(parent, "profiles"); }
    public static Screen waypoints() { return at(null, "waypoint_list"); }
    /** The options of one mod. */
    public static Screen options(Screen parent, String modId) { return at(parent, modId); }

    public static boolean isMods(Screen screen) { return screen instanceof MapleModsScreen || screen instanceof MapleMenuScreen; }

    private static Screen at(Screen parent, String place) { return MapleUiNative.available() ? new MapleModsScreen(parent, place) : fallback(parent, place); }

    static Screen fallback(Screen parent, String place) {
        return switch (place) {
            case "appearance" -> new MapleMenuScreen(parent).withAppearance();
            case "waypoint_list" -> new MapleMenuScreen(parent).withModule("waypoints");
            case "profiles" -> new MapleMenuScreen(parent, true);
            default -> new MapleMenuScreen(parent).withModule(place);
        };
    }
}
