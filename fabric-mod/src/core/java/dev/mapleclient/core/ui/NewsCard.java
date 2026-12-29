package dev.mapleclient.core.ui;

import dev.mapleclient.core.dashboard.DashboardConfig;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.List;

/** One announcement of Maple's website, on every version. */
public final class NewsCard {
    private NewsCard() { }

    private static List<String> body(TextMetrics m, DashboardConfig.News news, int w, int most) { return TextFit.wrap(m, news.body(), w - 16, most, TextStyle.SMALL); }

    /** With at most {@code most} lines under the title. */
    public static int height(TextMetrics m, DashboardConfig.News news, int w, int most) { return 22 + 10 * Math.max(1, body(m, news, w, most).size()); }

    /** @param hover from 0 to 1; always 0 when there is no page to open */
    public static void draw(Canvas c, TextMetrics m, DashboardConfig.News news, int x, int y, int w, int most, float hover, boolean focused, MapleTheme t) {
        int accent = t.light ? t.accent : t.accentLight, h = height(m, news, w, most);
        Shapes.fillRound(c, x, y, w, h, 6, Colors.mix(t.cardFill, t.cardHover, hover));
        Shapes.strokeRound(c, x, y, w, h, 6, 0.5f, Colors.mix(t.border, accent, focused ? 1f : hover));
        Shapes.fillRound(c, x + 2, y + 5, 2, h - 10, 1, accent);
        c.text(TextFit.fit(m, news.title(), w - 16, TextStyle.BODY), TextStyle.BODY, x + 8, y + 5, t.text, false);
        List<String> lines = body(m, news, w, most);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), TextStyle.SMALL, x + 8, y + 18 + 10 * i, t.muted, false);
    }
}
