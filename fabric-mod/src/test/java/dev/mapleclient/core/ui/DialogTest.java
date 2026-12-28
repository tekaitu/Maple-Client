package dev.mapleclient.core.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DialogTest {
    private static final TextMetrics FIXED = new TextMetrics() {
        @Override public int width(String text, TextStyle style) { return text.length() * 6; }
        @Override public int lineHeight(TextStyle style) { return 9; }
    };

    @Test void partsStayInsideAndApart() {
        for (int[] size : new int[][] {{320, 180}, {320, 240}, {427, 240}, {640, 360}, {1920, 1080}})
            for (int fields = 0; fields <= 2; fields++)
                for (int buttons = 1; buttons <= 3; buttons++)
                    for (String title : new String[] {"Title", "This server recommends the use of a custom resource pack."}) for (int lines : new int[] {0, 1, Dialog.maxLines(size[1], fields, buttons)}) {
                        if (fields == 2 && lines > 0) continue;
                        String at = size[0] + "x" + size[1] + " " + fields + " " + buttons + " " + lines;
                        var dialog = new Dialog(size[0], size[1], title, lines, new String[fields], buttons, FIXED);
                        assertTrue(dialog.panel.y() >= 0 && dialog.panel.bottom() <= size[1] && dialog.panel.x() >= 8, at);
                        List<Rect> parts = new ArrayList<>();
                        if (lines > 0) parts.add(new Rect(dialog.textX(), dialog.textY(0), Dialog.textWidth(size[0]), lines * Dialog.LINE));
                        for (int i = 0; i < fields; i++) parts.add(dialog.field(i));
                        for (int i = 0; i < buttons; i++) parts.add(dialog.button(i));
                        for (Rect part : parts) {
                            assertTrue(part.x() > dialog.panel.x() && part.right() < dialog.panel.right() && part.y() > dialog.panel.y() && part.bottom() < dialog.panel.bottom(), at);
                            for (Rect other : parts) assertTrue(part == other || !part.intersects(other), at);
                        }
                    }
    }

    @Test void theLastTwoButtonsShareARow() {
        var dialog = new Dialog(640, 360, "Title", 0, new String[2], 3, FIXED);
        assertEquals(dialog.button(1).y(), dialog.button(2).y());
        assertTrue(dialog.button(0).bottom() <= dialog.button(1).y() && dialog.button(1).right() < dialog.button(2).x());
    }
}
