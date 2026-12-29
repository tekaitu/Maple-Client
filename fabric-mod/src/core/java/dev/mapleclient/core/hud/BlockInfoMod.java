package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.BlockInfo;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The block the player looks at, within reach: its picture, name and, when asked for, its id and position. */
public final class BlockInfoMod extends HudMod {
    private static final int PAD = 4, ICON = 16, GAP = 5, LINE = 10;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("icon", "Picture", "Show the block as an item.", true).group("Block"),
        Setting.toggle("blockid", "Block id", "Show the name used in commands, such as minecraft:stone.", false).group("Block"),
        Setting.toggle("position", "Position", "Show where the block is. Others can read it on your stream.", false).group("Block"),
        HudColors.setting()));

    @Override public String id() { return "block_info"; }
    @Override public String name() { return "Block Information"; }
    @Override public String description() { return "Names the block you are looking at."; }
    @Override public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.BLOCK; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override public boolean defaultEnabled() { return false; }
    @Override public boolean startsRemoved() { return true; }
    @Override public String defaultAnchor() { return "TOP_CENTER"; }
    @Override public int defaultY(int screenHeight) { return screenHeight * 3 / 10; }

    /** The block to show, or null for none. While arranging or previewing there is an example, so the widget can be found. */
    private static BlockInfo shown(ModContext m) {
        BlockInfo block = m.lookedAtBlock();
        return block != null || m.inWorld() && !m.editing() ? block : m.exampleBlock();
    }

    private List<String> lines(BlockInfo block, MapleConfig c) {
        List<String> lines = new ArrayList<String>(3);
        lines.add(block.name());
        if (on(c, "blockid")) lines.add(block.id());
        if (on(c, "position")) lines.add(block.position());
        return lines;
    }

    private boolean picture(BlockInfo block, MapleConfig c) { return block.stack() != null && on(c, "icon"); }

    private int widthOf(ModContext m, BlockInfo block, List<String> lines) {
        int text = 0;
        for (String line : lines) text = Math.max(text, m.text().width(line, TextStyle.HUD));
        return text + PAD * 2 + (picture(block, m.config()) ? ICON + GAP : 0);
    }

    private int heightOf(ModContext m, BlockInfo block, List<String> lines) {
        return Math.max(lines.size() * LINE - 2, picture(block, m.config()) ? ICON : 0) + PAD * 2;
    }

    @Override protected int baseWidth(ModContext m) {
        BlockInfo block = shown(m);
        return block == null ? 1 : widthOf(m, block, lines(block, m.config()));
    }

    @Override public boolean hasContent(ModContext m) { return shown(m) != null; }
    @Override protected int baseHeight(ModContext m) {
        BlockInfo block = shown(m);
        return block == null ? 1 : heightOf(m, block, lines(block, m.config()));
    }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        BlockInfo block = shown(m);
        if (block == null) return;
        MapleConfig c = m.config();
        List<String> lines = lines(block, c);
        int w = widthOf(m, block, lines), h = heightOf(m, block, lines), textX = x + PAD, textY = y + (h - lines.size() * LINE + 2) / 2;
        surface(canvas, x, y, w, h, 6, c, MapleTheme.current(c));
        if (picture(block, c)) {
            canvas.item(block.stack(), textX, y + (h - ICON) / 2);
            textX += ICON + GAP;
        }
        int color = textColor(c), quiet = Colors.withAlpha(color, 0xB0);
        for (int i = 0; i < lines.size(); i++) canvas.text(lines.get(i), TextStyle.HUD, textX, textY + i * LINE, i == 0 ? color : quiet, shadowOn(c));
    }
}
