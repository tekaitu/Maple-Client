package dev.mapleclient.core.visual;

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

/** Lines around the 16 by 16 blocks the player stands in, from the bottom of the world to the top. */
public final class ChunkBordersMod implements MapleMod {
    private static final List<Setting> SETTINGS = Collections.unmodifiableList(Arrays.<Setting>asList(
        HudColors.setting("Colour", "The colour of the lines.", "#FFFF00"),
        Setting.slider("opacity", "Opacity", "How solid the lines are.", 80, 10, 100, 5, "%"),
        Setting.toggle("grid", "Grid", "Lines every two blocks. Off shows only the four corners.", true)));

    public String id() { return "chunk_borders"; }
    public String name() { return "Chunk Borders"; }
    public String description() { return "Lines around the chunk you are in. Newer versions of the game have this on F3 + G."; }
    public ModCategory category() { return ModCategory.RENDER; }
    @Override public int icon() { return Icons.CHUNKS; }
    @Override public List<Setting> settings() { return SETTINGS; }

    /** Takes the two ends of one line, in blocks from the corner of the chunk. */
    public interface Lines { void add(int x0, int y0, int z0, int x1, int y1, int z1); }

    private static final int SIZE = 16, STEP = 2;

    public int argb(MapleConfig c) {
        return Colors.withAlpha(HudColors.argb(ModSettings.get(c, id(), SETTINGS, "color")), Math.round(255 * ModSettings.number(c, id(), SETTINGS, "opacity") / 100f));
    }

    public void draw(MapleConfig c, int height, Lines out) {
        int step = ModSettings.bool(c, id(), SETTINGS, "grid") ? STEP : SIZE;
        for (int i = 0; i < SIZE; i += step) { // each side leaves its last corner to the next one
            out.add(i, 0, 0, i, height, 0);
            out.add(SIZE, 0, i, SIZE, height, i);
            out.add(SIZE - i, 0, SIZE, SIZE - i, height, SIZE);
            out.add(0, 0, SIZE - i, 0, height, SIZE - i);
        }
        if (step == SIZE) return;
        for (int y = 0; y <= height; y += step) {
            out.add(0, y, 0, SIZE, y, 0);
            out.add(SIZE, y, 0, SIZE, y, SIZE);
            out.add(SIZE, y, SIZE, 0, y, SIZE);
            out.add(0, y, SIZE, 0, y, 0);
        }
    }
}
