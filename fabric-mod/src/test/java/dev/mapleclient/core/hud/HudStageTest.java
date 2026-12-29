package dev.mapleclient.core.hud;

import dev.mapleclient.core.compose.GameArea;
import dev.mapleclient.core.compose.GameHud;
import dev.mapleclient.core.compose.HudStage;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModContext;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Widgets beside what the server shows. */
class HudStageTest {
    private static final int WIDTH = 427, HEIGHT = 240;

    private static final class Box implements HudElement {
        final String id;
        int w = 40, h = 16;
        boolean content = true;
        Box(String id) { this.id = id; }
        @Override public String id() { return id; }
        @Override public String label() { return id; }
        @Override public int width() { return w; }
        @Override public int height() { return h; }
        @Override public boolean hasContent(ModContext context) { return content; }
        @Override public void render(dev.mapleclient.core.render.Canvas canvas, int x, int y, float tick, ModContext c) { }
    }

    private final TestContext context = new TestContext();
    private final MapleConfig config = context.config;
    private final Box a = new Box("a"), b = new Box("b");
    private final List<HudElement> all = Arrays.<HudElement>asList(a, b);
    private final GameHud game = new GameHud();
    private final HudStage stage = new HudStage(game);
    private long now = 1000;

    HudStageTest() {
        a.setPosition(config, 350, 100, WIDTH, HEIGHT);
        b.setPosition(config, 8, 8, WIDTH, HEIGHT);
    }

    private void sidebar() { game.drawn(GameArea.SIDEBAR, 330, 80, 426, 150); }
    /** One frame long after the one before, so that nothing is still moving. */
    private String frame() {
        game.beginFrame(now += 5000);
        stage.update(all, context, WIDTH, HEIGHT, now);
        return at(0) + " " + at(1);
    }
    private String at(int i) { return stage.visible(i) ? stage.x(i) + "," + stage.y(i) : "-"; }

    @Test void aWidgetMakesRoomForTheScoreboardAndComesBack() {
        assertEquals("350,100 8,8", frame());
        sidebar();
        frame();
        sidebar();
        assertEquals("350,62 8,8", frame(), "the shortest way is up, and nobody else moves");
        assertEquals(100, a.y(config, HEIGHT), "the player's layout stays as it is");
        frame();
        assertEquals("350,100 8,8", frame());
    }

    @Test void itStaysOnTheScreenAndOffOtherWidgets() {
        b.setPosition(config, 350, 62, WIDTH, HEIGHT);
        sidebar();
        frame();
        sidebar();
        assertEquals("350,152 350,62", frame(), "above it stands another widget, so it goes below");
        b.setPosition(config, 350, 152, WIDTH, HEIGHT);
        a.setPosition(config, 350, 110, WIDTH, HEIGHT);
        sidebar();
        frame();
        sidebar();
        assertEquals("350,62 350,152", frame());
    }

    @Test void aWidgetTouchingItOnPurposeIsNotPushedAlongEveryFrame() {
        sidebar();
        frame();
        for (int i = 0; i < 5; i++) {
            game.drawn(GameArea.SIDEBAR, 330 - i, 80 + i % 2, 426, 150);
            frame();
        }
        assertEquals(62, stage.y(0), 1);
    }

    @Test void thePlayerCanHideWidgetsOrLeaveThemThere() {
        config.put("mod.appearance.besidegame", HudStage.HIDE);
        sidebar();
        frame();
        sidebar();
        assertEquals("- 8,8", frame());
        config.put("mod.appearance.besidegame", HudStage.STAY);
        sidebar();
        assertEquals("350,100 8,8", frame());
    }

    @Test void widgetsBehindTheOpenPlayerListHide() {
        game.drawn(GameArea.PLAYER_LIST, 0, 0, 200, 60);
        assertEquals("350,100 -", frame());
        assertEquals("350,100 8,8", frame());
        config.put("mod.appearance.hidecovered", "false");
        game.drawn(GameArea.PLAYER_LIST, 0, 0, 200, 60);
        assertEquals("350,100 8,8", frame());
    }

    @Test void linkedWidgetsMoveTogether() {
        b.setPosition(config, 308, 100, WIDTH, HEIGHT);
        HudLinks.link(b, a, all, config, WIDTH, HEIGHT);
        sidebar();
        frame();
        sidebar();
        frame();
        assertEquals(42, stage.x(0) - stage.x(1));
        assertEquals(stage.y(0), stage.y(1));
        assertTrue(stage.y(0) + a.h <= 80 || stage.x(0) + a.w <= 330, at(0));
    }

    @Test void aWidgetGlidesInsteadOfJumping() {
        frame();
        sidebar();
        game.beginFrame(now += 16);
        stage.update(all, context, WIDTH, HEIGHT, now);
        assertTrue(stage.y(0) < 100 && stage.y(0) > 62, "on its way: " + at(0));
        config.put("mod.appearance.animations", "false");
        stage.update(all, context, WIDTH, HEIGHT, now += 16);
        assertEquals("350,62", at(0));
    }

    @Test void withoutAFreePlaceItStaysBehindTheServersElement() {
        game.drawn(GameArea.SIDEBAR, 0, 0, WIDTH, HEIGHT);
        assertEquals("350,100 8,8", frame());
    }

    @Test void nothingMakesRoomForAWidgetWithNothingToShow() {
        b.setPosition(config, 350, 62, WIDTH, HEIGHT);
        b.content = false;
        sidebar();
        frame();
        sidebar();
        assertEquals("350,62 -", frame());
    }

    @Test void theMiddleOfTheScreenStaysFree() {
        a.setPosition(config, 190, 90, WIDTH, HEIGHT);
        game.drawn(GameArea.BOSS_BARS, 120, 40, 300, 101);
        frame();
        assertFalse(stage.y(0) + a.h > 104 && stage.y(0) < 136 && stage.x(0) < 229 && stage.x(0) + a.w > 197, at(0));
    }
}
