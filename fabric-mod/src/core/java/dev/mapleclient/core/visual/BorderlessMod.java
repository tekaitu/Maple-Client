package dev.mapleclient.core.visual;

import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;

import java.util.Locale;

/** Makes the game's fullscreen a window without a border that is as large as the screen, so other windows can be opened over it at once. */
public final class BorderlessMod implements MapleMod {
    public String id() { return "borderless"; }
    public String name() { return "Borderless Fullscreen"; }
    public String description() { return "Fullscreen as a window without a border, so you switch to other programs without a black screen."; }
    public ModCategory category() { return ModCategory.UTILITY; }
    @Override public int icon() { return Icons.BORDERLESS; }

    /** Not on macOS, where the menu bar would stay in front of such a window. */
    public static boolean supported() { return !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac"); }
}
