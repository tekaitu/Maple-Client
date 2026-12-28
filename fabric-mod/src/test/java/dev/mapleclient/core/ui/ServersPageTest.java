package dev.mapleclient.core.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.layout.ServersLayout;
import dev.mapleclient.core.ui.ServersPage.Server;
import dev.mapleclient.core.ui.ServersPage.Status;
import org.junit.jupiter.api.Test;

import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ServersPageTest {
    @Test void nothingOverlapsOrLeavesTheScreen() {
        assertEquals(ServersLayout.BUTTONS, ServersPage.Action.values().length);
        for (int[] size : new int[][] {{320, 180}, {320, 240}, {427, 240}, {504, 300}, {640, 360}, {1920, 1080}}) {
            String at = size[0] + "x" + size[1];
            var page = new ServersLayout(size[0], size[1]);
            assertTrue(page.list.x() >= 8 && page.list.right() <= size[0] - 8 && page.list.h() >= 24, at);
            if (page.details != null) assertTrue(page.details.x() > page.list.right() && page.details.right() == page.stage.right(), at);
            for (int i = 0; i < ServersLayout.BUTTONS; i++) {
                Rect button = page.button(i);
                assertTrue(button.x() >= page.stage.x() && button.right() <= page.stage.right() && button.y() >= page.list.bottom() && button.bottom() <= size[1], at);
                assertTrue(button.w() >= 70, at);
                for (int j = i + 1; j < ServersLayout.BUTTONS; j++) assertFalse(button.intersects(page.button(j)), at);
            }
        }
        assertNull(new ServersLayout(320, 240).details);
        assertNotNull(new ServersLayout(640, 360).details);
    }

    @Test void detailsShowOnlyWhatIsKnown() {
        assertEquals("Address, Status, Players, Ping, Version", labels(new Server("A", "a.example", Status.ONLINE, "3/20", 20, "1.8.9")));
        assertEquals("Address, Status, Ping", labels(new Server("A", "a.example", Status.ONLINE, "", 20, null)));
        assertEquals("Address, Status, Version", labels(new Server("A", "a.example", Status.OTHER_VERSION, "3/20", 20, "1.21.5")));
        // What an earlier answer left behind does not count while a server is asked again, or when it does not answer.
        assertEquals("Address, Status", labels(new Server("A", "a.example", Status.CHECKING, "3/20", 20, "1.8.9")));
        assertEquals("Address, Status", labels(new Server("A", "a.example", Status.UNREACHABLE, "3/20", -1, "1.8.9")));
        assertEquals("Status", labels(new Server("A", null, Status.NEARBY, null, 0, null)));
    }

    private static String labels(Server server) { return server.rows().stream().map(row -> row[0]).collect(Collectors.joining(", ")); }
}
