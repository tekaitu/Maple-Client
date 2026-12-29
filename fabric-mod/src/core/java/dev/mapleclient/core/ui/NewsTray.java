package dev.mapleclient.core.ui;

import dev.mapleclient.core.dashboard.DashboardConfig;
import dev.mapleclient.core.i18n.MapleLanguage;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The announcements under the bell of the title screen, for versions where the bell has nothing else to say. Newest first, as the website sends them. */
public final class NewsTray {
    private static final int TOP = 32, GAP = 4, BOTTOM = 8, EMPTY = 40, MOST = 3, LINES = 4;

    public final Rect panel;
    /** What is shown, and where. */
    public final List<DashboardConfig.News> news;
    public final List<Rect> cards = new ArrayList<Rect>();
    private final int lines;

    /** @param right where the tray should end; it stays on the screen */
    public NewsTray(int right, int top, int width, int height, List<DashboardConfig.News> all, TextMetrics m) {
        int w = Math.min(256, width - 12), inner = w - 20, room = height - top - 6;
        int shown = Math.min(MOST, all.size()), most = LINES;
        while (shown > 0 && tall(all, shown, inner, most, m) > room && (most > 1 || shown > 1)) {
            if (most > 1) most--;
            else shown--;
        }
        lines = most;
        news = Collections.unmodifiableList(new ArrayList<DashboardConfig.News>(all.subList(0, shown)));
        int h = shown == 0 ? TOP + EMPTY : tall(all, shown, inner, most, m);
        int x = Math.max(6, Math.min(width - w - 6, right - w)), y = Math.max(6, Math.min(height - h - 6, top));
        panel = new Rect(x, y, w, h);
        y += TOP;
        for (DashboardConfig.News each : news) {
            Rect card = new Rect(x + 10, y, inner, NewsCard.height(m, each, inner, most));
            cards.add(card);
            y = card.bottom() + GAP;
        }
    }

    private static int tall(List<DashboardConfig.News> all, int shown, int w, int lines, TextMetrics m) {
        int h = TOP + BOTTOM - GAP;
        for (int i = 0; i < shown; i++) h += NewsCard.height(m, all.get(i), w, lines) + GAP;
        return h;
    }

    /** @param states one for each of {@link #cards} */
    public void draw(Canvas c, TextMetrics m, Buttons.State[] states, MapleTheme t) {
        Shapes.fillRound(c, panel.x(), panel.y() + 1, panel.w(), panel.h(), 10, t.light ? 0x18000000 : 0x28000000);
        Shapes.fillRound(c, panel.x(), panel.y(), panel.w(), panel.h(), 10, 0xFF000000 | t.popup);
        Shapes.strokeRound(c, panel.x(), panel.y(), panel.w(), panel.h(), 10, 0.5f, t.elevatedBorder);
        c.icon(Icons.BELL, panel.x() + 10, panel.y() + 7, 12, t.light ? t.accent : t.accentLight);
        c.text(MapleLanguage.tr("announcements.title"), TextStyle.HEADING, panel.x() + 27, panel.y() + 9, t.text, false);
        c.fill(panel.x() + 8, panel.y() + 26, panel.right() - 8, panel.y() + 27, t.divider);
        if (news.isEmpty()) {
            String none = MapleLanguage.tr("announcements.none");
            c.text(none, TextStyle.BODY, panel.centerX() - m.width(none, TextStyle.BODY) / 2, panel.y() + TOP + (EMPTY - 6 - TextFit.LINE) / 2, t.muted, false);
        }
        for (int i = 0; i < news.size(); i++) {
            Rect card = cards.get(i);
            NewsCard.draw(c, m, news.get(i), card.x(), card.y(), card.w(), lines, states[i].hover, states[i].focused, t);
        }
    }
}
