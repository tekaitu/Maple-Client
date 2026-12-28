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
 * Shows entity hitboxes with the game's own hitbox display, and lets the player choose how they look: colour, line width, strength, which
 * kinds of entity get a box and whether the eye-height and look-direction lines are drawn. These only change how boxes are drawn on your own
 * screen; the display shows what the game already knows and gives no advantage over the game's own F3+B.
 */
public final class HitboxesMod implements MapleMod {
    /** What an entity is, for the "which entities" options. The client decides the kind of each entity. */
    public enum Kind { PLAYER, HOSTILE, PASSIVE, OTHER }

    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.asList(
        HudColors.setting("Box colour", "The colour of the hitbox lines.", "#FFFFFF").group("Style"),
        Setting.slider("width", "Line width", "How thick the hitbox lines are.", 2, 1, 10, 1, "px").group("Style"),
        Setting.slider("opacity", "Opacity", "How solid the lines are.", 100, 10, 100, 5, "%").group("Style"),
        Setting.toggle("players", "Players", "Show boxes on other players.", true).group("Show on"),
        Setting.toggle("hostile", "Hostile mobs", "Show boxes on monsters.", true).group("Show on"),
        Setting.toggle("passive", "Animals and villagers", "Show boxes on animals, villagers and other friendly mobs.", true).group("Show on"),
        Setting.toggle("other", "Other entities", "Show boxes on items, projectiles, armour stands and everything else.", true).group("Show on"),
        Setting.toggle("eyeline", "Eye height line", "Draw the line at the height of the entity's eyes.", true).group("Lines"),
        Setting.toggle("lookline", "Look direction line", "Draw the line along the way the entity is looking.", true).group("Lines")));

    public String id() { return "hitboxes"; }
    public String name() { return "Hitboxes"; }
    public String description() { return "Shows entity hitboxes. Choose the colour, line width and which entities get a box."; }
    public ModCategory category() { return ModCategory.COMBAT; }
    @Override public int icon() { return Icons.HITBOX; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** The line colour as ARGB: the chosen colour at the chosen opacity. */
    public int argb(MapleConfig c) {
        int alpha = 255 * ModSettings.number(c, id(), SETTINGS, "opacity") / 100;
        return Colors.withAlpha(HudColors.argb(ModSettings.get(c, id(), SETTINGS, "color")), alpha);
    }

    /** The line width the player chose, in pixels (1 to 10). */
    public int lineWidth(MapleConfig c) { return ModSettings.number(c, id(), SETTINGS, "width"); }

    /** Whether entities of this kind get a box. */
    public boolean shows(MapleConfig c, Kind kind) {
        switch (kind) {
            case PLAYER: return ModSettings.bool(c, id(), SETTINGS, "players");
            case HOSTILE: return ModSettings.bool(c, id(), SETTINGS, "hostile");
            case PASSIVE: return ModSettings.bool(c, id(), SETTINGS, "passive");
            default: return ModSettings.bool(c, id(), SETTINGS, "other");
        }
    }

    public boolean eyeLine(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "eyeline"); }
    public boolean lookLine(MapleConfig c) { return ModSettings.bool(c, id(), SETTINGS, "lookline"); }
}
