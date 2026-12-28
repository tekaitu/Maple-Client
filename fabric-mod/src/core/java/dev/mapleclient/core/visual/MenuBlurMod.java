package dev.mapleclient.core.visual;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Blurs the world behind menus such as the inventory, on versions where the game has no option for it. */
public final class MenuBlurMod implements MapleMod {
    /** The reach of 100% on a picture 1080 pixels high. It grows with the picture, so it looks the same in every window. */
    private static final float STRONGEST = 16;
    private static final long FADE_NANOS = 150_000_000L, NEW_MENU_NANOS = 250_000_000L;
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.slider("strength", "Blur", "How blurred the world is.", 50, 0, 100, 10, "%"),
        Setting.slider("darkness", "Darkness", "How dark the world is. 100% is the game's own look.", 60, 0, 100, 10, "%"),
        Setting.toggle("fade", "Fade in", "The blur grows for a moment when a menu opens.", true)));

    private long openedAt, drawnAt;
    private boolean drawn;

    public String id() { return "menu_blur"; }
    public String name() { return "Menu Blur"; }
    public String description() { return "Blurs the world behind the inventory and other menus."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.BLUR; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /**
     * How far each of the two blurs reaches this frame, in whole pixels to each side; 0 needs no work at all. Call once per frame in which a
     * menu is drawn: after a moment without a call, the next menu counts as newly opened.
     */
    public int radius(MapleConfig c, int pictureHeight, long now) {
        if (!drawn || now - drawnAt > NEW_MENU_NANOS) openedAt = now;
        drawn = true;
        drawnAt = now;
        float full = STRONGEST * pictureHeight / 1080f * ModSettings.number(c, id(), SETTINGS, "strength") / 100f;
        float grown = ModSettings.bool(c, id(), SETTINGS, "fade") ? Math.min(1f, (now - openedAt) / (float) FADE_NANOS) : 1f;
        return Math.round(full * grown);
    }

    /** The game's dark layer over the world, as strong as the player wants it. */
    public int shade(MapleConfig c, int argb) {
        return Math.round((argb >>> 24) * ModSettings.number(c, id(), SETTINGS, "darkness") / 100f) << 24 | argb & 0xFFFFFF;
    }
}
