package dev.mapleclient.core.pvp;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudColors;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Chooses the colour and strength of the flash a player or mob shows when it is hit, armour included. This only changes how the
 * hit looks on your own screen; it gives no information the game does not already show and changes nothing for other players.
 */
public final class HitColorMod implements MapleMod {
    /** How much of the game's own flash is red; the other 70% is the entity's own texture. */
    public static final int VANILLA_STRENGTH = 30;
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        HudColors.setting("Hit colour", "The colour entities flash when you hit them, armour too. The game's own flash is pure red.", "#FF0000").group("Style"),
        // Not the old "opacity" key: that one worked backwards, so a saved value means the opposite of what was asked for.
        Setting.slider("strength", "Intensity", "How strong the flash is. The game's own flash is 30%.", VANILLA_STRENGTH, 10, 100, 5, "%").group("Style")));

    public String id() { return "hit_color"; }
    public String name() { return "Hit Color"; }
    public String description() { return "Choose the colour entities flash when you hit them, armour included."; }
    public ModCategory category() { return ModCategory.COMBAT; }
    @Override public int icon() { return Icons.SWORD; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The chosen colour, opaque. */
    public int color(MapleConfig c) { return HudColors.argb(ModSettings.get(c, id(), SETTINGS, "color")); }

    /** How much of the flash is the chosen colour, 0 to 1. */
    public float strength(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "strength") / 100f; }

    /**
     * The flash as modern versions store it in their overlay texture. Its alpha is how much of the entity's own texture stays
     * visible, so a stronger flash has a lower alpha. It never reaches 0, which callers use for "no flash of ours".
     */
    public int argb(MapleConfig c) {
        return Colors.withAlpha(color(c), Math.max(1, 255 * (100 - ModSettings.number(c, id(), SETTINGS, "strength")) / 100));
    }

    /** The game's own flash, to put back when the module is switched off. */
    public static int vanillaArgb() { return 0xB2FF0000; }
}
