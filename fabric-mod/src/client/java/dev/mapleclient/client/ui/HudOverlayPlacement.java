package dev.mapleclient.client.ui;

import java.util.List;

/** Places editor controls beside their widget while avoiding other visible widgets. */
public final class HudOverlayPlacement {
    private HudOverlayPlacement() { }

    public record Rect(int x, int y, int width, int height) {
        public int overlap(Rect other) {
            return Math.max(0, Math.min(x + width, other.x + other.width) - Math.max(x, other.x))
                * Math.max(0, Math.min(y + height, other.y + other.height) - Math.max(y, other.y));
        }
    }

    public static Rect beside(Rect widget, int width, int height, int screenWidth, int screenHeight,
                              List<Rect> obstacles) {
        int gap = 6;
        int centerX = widget.x + (widget.width - width) / 2;
        int centerY = widget.y + (widget.height - height) / 2;
        Rect[] candidates = {
            new Rect(centerX, widget.y + widget.height + gap, width, height),
            new Rect(widget.x + widget.width + gap, centerY, width, height),
            new Rect(widget.x - width - gap, centerY, width, height),
            new Rect(centerX, widget.y - height - gap, width, height)
        };
        Rect best = null;
        long bestScore = Long.MAX_VALUE;
        for (Rect candidate : candidates) {
            int x = Math.max(4, Math.min(candidate.x, screenWidth - width - 4));
            int y = Math.max(4, Math.min(candidate.y, screenHeight - height - 4));
            Rect bounded = new Rect(x, y, width, height);
            long overlap = bounded.overlap(widget);
            for (Rect obstacle : obstacles) overlap += bounded.overlap(obstacle);
            // Prefer the first direction when overlap is equal.
            long score = overlap * 10 + (Math.abs(x - candidate.x) + Math.abs(y - candidate.y));
            if (score < bestScore) {
                best = bounded;
                bestScore = score;
            }
        }
        return best;
    }
}
