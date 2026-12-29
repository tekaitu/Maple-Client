package dev.mapleclient.legacy.hud;

import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.module.ScoreboardInfo;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardPlayerScore;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

/** Hands the sidebar from the game to the Scoreboard widget, which shows only what the game was stopped from drawing. */
public final class LegacySidebar {
    private static final int ROWS = 15;
    private static final long KEEP_NANOS = 50_000_000L;
    /** What was taken so far in this frame, and in the frame before. Widgets are drawn before the game gets to its sidebar. */
    private static ScoreboardObjective taken, shown, built;
    private static ScoreboardInfo info;
    private static long builtAt;

    private LegacySidebar() { }

    public static void beginFrame() {
        shown = taken;
        taken = null;
    }

    /** The game is about to draw this sidebar. Returns true when the widget draws it instead; behind F3 the game keeps it. */
    public static boolean take(ScoreboardObjective objective) {
        if (MinecraftClient.getInstance().options.debugEnabled) return false;
        HudElement widget = HudElementRegistry.find("scoreboard").orElse(null);
        if (widget == null || !widget.visible(LegacyModContext.INSTANCE.config())) return false;
        taken = objective;
        return true;
    }

    /** The sidebar to show; its text is put together once per game tick, not per frame. */
    static ScoreboardInfo current() {
        if (shown == null) {
            built = null;
            info = null;
            return null;
        }
        long now = System.nanoTime();
        if (shown != built || now - builtAt >= KEEP_NANOS) {
            info = build(shown);
            built = shown;
            builtAt = now;
        }
        return info;
    }

    private static ScoreboardInfo build(ScoreboardObjective objective) {
        Scoreboard scoreboard = objective.getScoreboard();
        List<ScoreboardPlayerScore> scores = new ArrayList<ScoreboardPlayerScore>();
        // Lowest first. Names starting with # are hidden by the game's own rule.
        for (ScoreboardPlayerScore score : scoreboard.getAllPlayerScores(objective))
            if (score.getPlayerName() != null && !score.getPlayerName().startsWith("#")) scores.add(score);
        List<ScoreboardInfo.Row> rows = new ArrayList<ScoreboardInfo.Row>();
        for (int i = scores.size() - 1; i >= Math.max(0, scores.size() - ROWS); i--) {
            String player = scores.get(i).getPlayerName();
            rows.add(new ScoreboardInfo.Row(line(LegacyMods.hideName(Team.decorateName(scoreboard.getPlayerTeam(player), player))),
                line(Formatting.RED.toString() + scores.get(i).getScore())));
        }
        return new ScoreboardInfo(line(objective.getDisplayName()), rows);
    }

    private static ScoreboardInfo.Line line(String text) {
        return new ScoreboardInfo.Line(text, MinecraftClient.getInstance().textRenderer.getStringWidth(text));
    }
}
