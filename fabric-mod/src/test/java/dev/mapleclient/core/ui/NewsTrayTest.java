package dev.mapleclient.core.ui;

import dev.mapleclient.core.dashboard.DashboardParser;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NewsTrayTest {
    private static final TextMetrics TEXT = new TextMetrics() {
        @Override public int width(String text, TextStyle style) { return text.length() * 5; }
        @Override public int lineHeight(TextStyle style) { return 9; }
    };

    private static NewsTray tray(int width, int height, int count) {
        StringBuilder json = new StringBuilder("{\"schema\":1,\"news\":[");
        for (int i = 0; i < count; i++) json.append(i > 0 ? "," : "").append("{\"id\":\"n").append(i).append("\",\"title\":\"Title\",\"body\":\"").append("some words ".repeat(25)).append("\"}");
        return new NewsTray(width - 120, 40, width, height, DashboardParser.parse(json.append("]}").toString()).news(), TEXT);
    }

    @Test void staysOnTheScreenWithTheNewestFirst() {
        for (int[] size : new int[][] {{285, 160}, {320, 240}, {427, 240}, {640, 360}, {1280, 720}}) for (int count = 0; count <= 8; count++) {
            NewsTray tray = tray(size[0], size[1], count);
            assertTrue(tray.panel.x() >= 0 && tray.panel.y() >= 0 && tray.panel.right() <= size[0] && tray.panel.bottom() <= size[1], size[0] + "x" + size[1] + " " + count);
            assertEquals(tray.news.size(), tray.cards.size());
            assertTrue(count == 0 ? tray.news.isEmpty() : tray.news.get(0).id().equals("n0"));
            int y = tray.panel.y();
            for (Rect card : tray.cards) {
                assertTrue(card.y() > y && card.bottom() < tray.panel.bottom());
                y = card.bottom();
            }
        }
        assertEquals(3, tray(640, 360, 8).news.size());
    }
}
