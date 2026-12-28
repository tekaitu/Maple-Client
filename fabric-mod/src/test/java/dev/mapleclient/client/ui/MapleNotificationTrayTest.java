package dev.mapleclient.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MapleNotificationTrayTest {
    @Test void leavesRoomForTheLineAboutTheOthers() {
        assertEquals(0, MapleNotificationTray.visibleRows(0, 180));
        assertEquals(5, MapleNotificationTray.visibleRows(5, 180), "all fit");
        assertEquals(4, MapleNotificationTray.visibleRows(6, 180), "four and the line, not five");
        assertEquals(1, MapleNotificationTray.visibleRows(3, 40), "never an empty menu");
    }
}
