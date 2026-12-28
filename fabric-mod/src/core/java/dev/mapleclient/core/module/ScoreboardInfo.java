package dev.mapleclient.core.module;

import java.util.Collections;
import java.util.List;

/** The server's sidebar scoreboard as the HUD needs it, already measured. Immutable. */
public final class ScoreboardInfo {
    /** One piece of text with the server's own colours. {@code text} is only ever handed back to {@link dev.mapleclient.core.render.Canvas#gameText}. */
    public static final class Line {
        private final Object text;
        private final int width;
        public Line(Object text, int width) { this.text = text; this.width = width; }
        public Object text() { return text; }
        public int width() { return width; }
    }

    public static final class Row {
        private final Line name, score;
        public Row(Line name, Line score) { this.name = name; this.score = score; }
        public Line name() { return name; }
        /** Zero wide when the server hides the number. */
        public Line score() { return score; }
    }

    private final Line title;
    private final List<Row> rows;

    /** {@code rows} from top to bottom. */
    public ScoreboardInfo(Line title, List<Row> rows) { this.title = title; this.rows = Collections.unmodifiableList(rows); }

    public Line title() { return title; }
    public List<Row> rows() { return rows; }
}
