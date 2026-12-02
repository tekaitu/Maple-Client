package dev.cirrus.core.pvp;

import dev.cirrus.core.config.CirrusConfig;
import dev.cirrus.core.hud.HudColors;
import dev.cirrus.core.module.CirrusMod;
import dev.cirrus.core.module.ModCategory;
import dev.cirrus.core.render.Colors;
import dev.cirrus.core.render.Icons;
import dev.cirrus.core.settings.ModSettings;
import dev.cirrus.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Chooses the colour and strength of the flash a player or mob shows when it is hit, armour included. This only changes how the
 * hit looks on your own screen; it gives no information the game does not already show and changes nothing for other players.
 */
public final class HitColorMod implements CirrusMod {
    /** What the game itself uses for the flash: red at 70% (alpha 178 of 255). */
    public static final int VANILLA_OPACITY = 70;
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        HudColors.setting("Hit colour", "The colour entities flash when you hit them, armour too. The game's own flash is pure red.", "#FF0000").group("Style"),
        Setting.slider("opacity", "Intensity", "How strong the flash is. The game's own flash is 70%.", VANILLA_OPACITY, 10, 100, 5, "%").group("Style")));

    public String id() { return "hit_color"; }
    public String name() { return "Hit Color"; }
    public String description() { return "Choose the colour entities flash when you hit them, armour included."; }
    public ModCategory category() { return ModCategory.COMBAT; }
    @Override public int icon() { return Icons.SWORD; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The flash colour as ARGB: the chosen colour at the chosen strength. */
    public int argb(CirrusConfig c) {
        int alpha = 255 * ModSettings.number(c, id(), SETTINGS, "opacity") / 100;
        return Colors.withAlpha(HudColors.argb(ModSettings.get(c, id(), SETTINGS, "color")), alpha);
    }

    /** The game's own flash colour, to put back when the module is switched off. */
    public static int vanillaArgb() { return 0xB2FF0000; }
}
