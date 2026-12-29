package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.module.ScoreboardInfo;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The server's sidebar as a widget: movable, resizable, and without the numbers if the player likes. While it is on, the version
 * adapter keeps the game from drawing its own sidebar; while it is off, the game's sidebar is untouched.
 */
public final class ScoreboardMod extends HudMod {
    private static final int LINE = 9, PAD = 3, SCORE_GAP = 8;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("numbers", "Numbers", "Show the red numbers on the right.", true).group("Scoreboard"),
        Setting.toggle("title", "Title", "Show the title line.", true).group("Scoreboard"),
        Setting.toggle("hidden", "Hide the scoreboard", "Show no scoreboard at all while you play.", false).group("Scoreboard")));
    private static final List<Setting> LOOK = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("background", "Background", "Draw a panel behind the text.", true).group("Appearance"),
        HudColors.backgroundSetting(),
        Setting.slider("opacity", "Background opacity", "How solid the background is.", 35, 10, 100, 5, "%").requires("background", "true").group("Appearance"),
        Setting.slider("radius", "Corner radius", "How round the corners of the background are.", 4, 0, 14, 1, "px").requires("background", "true").group("Appearance"),
        Setting.toggle("border", "Border", "Thin outline around the background.", false).requires("background", "true").group("Appearance"),
        Setting.toggle("shadow", "Text shadow", "Keeps text readable when the background is off.", false).group("Appearance"),
        Setting.slider("scale", "Scale", "Size of this element on screen.", 100, 50, 200, 10, "%").group("Appearance")));
    private static final String[][] SAMPLE = {{"Kills", "12"}, {"Deaths", "4"}, {"Coins", "350"}, {"play.example.net", "1"}};

    @Override public String id() { return "scoreboard"; }
    @Override public String name() { return "Scoreboard"; }
    @Override public String description() { return "Move and resize the server's scoreboard, or hide its numbers."; }
    @Override public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.TROPHY; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return LOOK; }
    @Override public boolean defaultEnabled() { return false; }
    @Override public boolean startsRemoved() { return true; }
    @Override public String defaultAnchor() { return "TOP_RIGHT"; }
    /** About where the game has it: the lower edge a little under the middle. */
    @Override public int defaultY(int screenHeight) { return Math.max(8, screenHeight / 2 - height() * 2 / 3); }

    /** The scoreboard to show now, or null for nothing. An example stands in while arranging and in menus. */
    private ScoreboardInfo shown(ModContext m) {
        boolean arranging = m.editing() || !m.inWorld();
        if (!arranging && on(m.config(), "hidden")) return null;
        ScoreboardInfo live = m.inWorld() ? m.scoreboard() : null;
        return live != null || !arranging ? live : sample(m);
    }

    private static ScoreboardInfo sample(ModContext m) {
        List<ScoreboardInfo.Row> rows = new ArrayList<ScoreboardInfo.Row>();
        for (String[] row : SAMPLE) rows.add(new ScoreboardInfo.Row(line(m, row[0]), line(m, "\u00a7c" + row[1])));
        return new ScoreboardInfo(line(m, "\u00a7eScoreboard"), rows);
    }
    private static ScoreboardInfo.Line line(ModContext m, String text) { return new ScoreboardInfo.Line(text, m.text().width(text, TextStyle.HUD)); }

    @Override public boolean hasContent(ModContext m) { return shown(m) != null; }
    @Override protected int baseWidth(ModContext m) {
        ScoreboardInfo board = shown(m);
        if (board == null) return 1;
        boolean numbers = on(m.config(), "numbers");
        int w = on(m.config(), "title") ? board.title().width() : 0;
        for (ScoreboardInfo.Row row : board.rows()) {
            int score = numbers ? row.score().width() : 0;
            w = Math.max(w, row.name().width() + (score > 0 ? SCORE_GAP + score : 0));
        }
        return w + PAD * 2;
    }

    @Override protected int baseHeight(ModContext m) {
        ScoreboardInfo board = shown(m);
        return board == null ? 1 : board.rows().size() * LINE + (on(m.config(), "title") ? LINE + 2 : 0) + PAD * 2 - 1;
    }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        ScoreboardInfo board = shown(m);
        if (board == null) return;
        MapleConfig c = m.config();
        MapleTheme t = MapleTheme.current(c);
        boolean shadow = shadowOn(c), numbers = on(c, "numbers");
        int w = baseWidth(m), line = y + PAD;
        surface(canvas, x, y, w, baseHeight(m), 4, c, t);
        if (on(c, "title")) {
            canvas.gameText(board.title().text(), x + (w - board.title().width()) / 2, line, shadow);
            if (backgroundOn(c)) Shapes.fillRound(canvas, x + PAD, line + LINE, w - PAD * 2, 1, 0, Colors.withAlpha(0xFFFFFFFF, 0x30));
            line += LINE + 2;
        }
        for (ScoreboardInfo.Row row : board.rows()) {
            canvas.gameText(row.name().text(), x + PAD, line, shadow);
            if (numbers && row.score().width() > 0) canvas.gameText(row.score().text(), x + w - PAD - row.score().width(), line, shadow);
            line += LINE;
        }
    }
}
