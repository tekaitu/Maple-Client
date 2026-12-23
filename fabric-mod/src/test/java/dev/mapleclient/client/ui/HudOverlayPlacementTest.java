package dev.mapleclient.client.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HudOverlayPlacementTest {
    @Test void usesFreeSideWhenSpaceBelowIsOccupied() {
        var widget = new HudOverlayPlacement.Rect(8, 8, 56, 16);
        var neighbour = new HudOverlayPlacement.Rect(4, 28, 86, 20);
        var result = HudOverlayPlacement.beside(widget, 69, 19, 640, 360, List.of(neighbour));
        assertEquals(0, result.overlap(neighbour));
        assertEquals(0, result.overlap(widget));
    }

    @Test void keepsControlsInsideTheScreenAtBottomRight() {
        var result = HudOverlayPlacement.beside(new HudOverlayPlacement.Rect(600, 340, 40, 20),
            69, 19, 640, 360, List.of());
        assertTrue(result.x() >= 4 && result.y() >= 4);
        assertTrue(result.x() + result.width() <= 636 && result.y() + result.height() <= 356);
    }
}
