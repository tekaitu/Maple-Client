package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModContext;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HudPlacesTest {
    private static final int WIDTH = 427, HEIGHT = 240;

    private static class Box implements HudElement {
        final String id;
        int w = 40, h = 16;
        Box(String id) { this.id = id; }
        @Override public String id() { return id; }
        @Override public String label() { return id; }
        @Override public int width() { return w; }
        @Override public int height() { return h; }
        @Override public void render(dev.mapleclient.core.render.Canvas canvas, int x, int y, float tick, ModContext c) { }
    }

    private final MapleConfig config = new TestContext().config;
    private final Box a = new Box("a"), b = new Box("b"), c = new Box("c");
    private final List<HudElement> all = Arrays.asList(a, b, c);
    private final HudPlaces places = new HudPlaces();

    private void put(Box box, int x, int y) { box.setPosition(config, x, y, WIDTH, HEIGHT); }
    private void link() {
        HudLinks.link(b, a, all, config, WIDTH, HEIGHT);
        HudLinks.link(c, b, all, config, WIDTH, HEIGHT);
    }
    private String now() {
        places.update(all, config, WIDTH, HEIGHT);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 3; i++) out.append(i == 0 ? "" : " ").append(places.x(i)).append(',').append(places.y(i));
        return out.toString();
    }

    @Test
    void aRowOnTheLeftMakesRoomToTheRightAndReturns() {
        put(c, 94, 20); put(b, 52, 20); put(a, 10, 20);
        assertEquals("10,20 52,20 94,20", now());
        a.w = 60;
        assertEquals("10,20 52,20 94,20", now(), "widgets that are not linked keep their places");
        a.w = 40;
        link();
        a.w = 60;
        assertEquals("10,20 72,20 114,20", now());
        b.w = 45;
        assertEquals("10,20 72,20 119,20", now());
        b.w = a.w = 30;
        assertEquals("10,20 52,20 94,20", now());
    }

    @Test
    void hiddenWidgetsAreNotMeasuredForTheGame() {
        put(c, 94, 20); put(b, 52, 20); put(a, 10, 20);
        link();
        a.w = 60;
        Box hidden = new Box("hidden") {
            @Override public int width() { throw new AssertionError("measured"); }
            @Override public boolean enabled(MapleConfig config) { return false; }
        };
        places.updateVisible(Arrays.asList(a, b, c, hidden), config, WIDTH, HEIGHT);
        assertEquals("10 72 114", places.x(0) + " " + places.x(1) + " " + places.x(2), "the same places as in the editor");
        assertEquals("true true true false", places.visible(0) + " " + places.visible(1) + " " + places.visible(2) + " " + places.visible(3));
    }

    @Test
    void aRowOnTheRightMakesRoomToTheLeft() {
        put(a, 293, 20); put(b, 335, 20); put(c, 377, 20);
        link();
        c.w = 50;
        assertEquals("283,20 325,20 367,20", now());
    }

    @Test
    void aColumnAtTheBottomMakesRoomUpwards() {
        put(a, 10, 180); put(b, 10, 198); put(c, 10, 216);
        link();
        b.h = 26;
        assertEquals("10,170 10,188 10,216", now());
        b.w = 90;
        assertEquals("10,170 10,188 10,216", now(), "a wider widget is in nobody's way in a column");
    }

    @Test
    void aRowInTheMiddleMakesRoomAwayFromTheMiddle() {
        put(a, 151, 100); put(b, 193, 100); put(c, 235, 100);
        link();
        b.w = 60;
        // The middle one grows to both sides.
        assertEquals("141,100 183,100 245,100", now());
    }

    @Test
    void aHiddenWidgetNeedsNoRoomAndNothingLeavesTheScreen() {
        put(a, 10, 20); put(b, 52, 20); put(c, 94, 20);
        link();
        a.w = 60;
        HudLayout.disable(a, config);
        assertEquals("10,20 52,20 94,20", now());
        HudLayout.enable(a, config);
        a.w = 500;
        places.update(all, config, WIDTH, HEIGHT);
        assertEquals(WIDTH - c.w, places.x(2));
    }

    @Test
    void linkingAnotherWidgetKeepsWhatTheOthersMadeRoomFor() {
        put(a, 10, 20); put(b, 52, 20); put(c, 114, 20);
        HudLinks.link(b, a, all, config, WIDTH, HEIGHT);
        a.w = 60;
        assertEquals("10,20 72,20 114,20", now());
        HudLinks.link(c, b, all, config, WIDTH, HEIGHT);
        assertEquals("10,20 72,20 114,20", now());
        a.w = 65;
        assertEquals("10,20 77,20 119,20", now());
    }

    @Test
    void linksFromBeforeSizesWereRememberedKeepTheirPlaces() {
        put(a, 10, 20); put(b, 52, 20); put(c, 94, 20);
        link();
        for (Box box : new Box[] {a, b, c}) config.put("hud.size." + box.id, box == a ? "" : "broken");
        a.w = 60;
        assertEquals("10,20 52,20 94,20", now());
    }
}
