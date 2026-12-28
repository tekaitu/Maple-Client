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

/** Tooltips that do not fit the screen start at their first line and move with the mouse wheel. All others stay as they are. */
public final class TooltipScrollMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        Setting.slider("speed", "Speed", "How far one step of the mouse wheel moves the text.", 20, 5, 60, 5, "px")));

    public String id() { return "scrollable_tooltips"; }
    public String name() { return "Scrollable Tooltips"; }
    public String description() { return "Lets you scroll through item descriptions that are taller than the screen."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.TOOLTIP; }
    @Override public List<Setting> settings() { return SETTINGS; }

    private static final int MARGIN = 6;
    /** A tooltip that was not drawn for this long is a new one. */
    private static final long GONE = 250;

    private double pending;
    private int offset, content;
    private long seen = Long.MIN_VALUE / 2;

    /** The player turned the wheel by {@code notches}, up being positive. */
    public void scrolled(double notches, long now) { if (now - seen < GONE) pending += notches; }

    /**
     * Where the tooltip's text begins.
     *
     * @param placed where the game put it
     * @param content anything that differs between tooltips, so the next item starts at its first line again
     */
    public int top(MapleConfig c, int placed, int height, int screenHeight, int content, long now) {
        int hidden = height + 2 * MARGIN - screenHeight;
        if (hidden <= 0) return placed;
        if (content != this.content || now - seen >= GONE) { offset = 0; pending = 0; }
        this.content = content;
        seen = now;
        offset -= (int) Math.round(pending * ModSettings.number(c, id(), SETTINGS, "speed"));
        offset = Math.max(0, Math.min(hidden, offset));
        pending = 0;
        return MARGIN - offset;
    }
}
