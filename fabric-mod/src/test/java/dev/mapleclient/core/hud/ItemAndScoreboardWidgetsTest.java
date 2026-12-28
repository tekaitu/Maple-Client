package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.ItemCount;
import dev.mapleclient.core.module.ItemKind;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.module.ScoreboardInfo;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ItemAndScoreboardWidgetsTest {
    private TestContext ctx;

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        ctx = new TestContext();
        ModRegistry.bind(ctx);
        CoreWidgets.register();
    }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private static HudMod widget(String id) { return (HudMod) HudElementRegistry.find(id).get(); }
    private List<String> drawn(String id) {
        TestContext.Rec rec = new TestContext.Rec();
        widget(id).render(rec, 0, 0, 0, ctx);
        return rec.texts;
    }
    private void option(String id, String key, String value) {
        ModSettings.set(ctx.config, id, widget(id).settings().stream().filter(s -> s.key().equals(key)).findFirst().get(), value);
    }
    private static ScoreboardInfo.Line line(String s) { return new ScoreboardInfo.Line(s, s.length() * 5); }

    @Test void newWidgetsWaitInTheList() {
        for (String id : new String[] {"saturation", "item_counter", "scoreboard"}) {
            assertTrue(widget(id).removed(ctx.config), id);
            assertFalse(widget(id).visible(ctx.config), id);
        }
    }

    @Test void saturationCanShowHungerToo() {
        ctx.hunger = 18; ctx.saturation = 5.25f;
        assertTrue(String.join("", drawn("saturation")).contains("5.3"));
        assertEquals("18 / 5.0", InfoWidgets.Saturation.format(18, 5f, true));
        assertEquals("5.0", InfoWidgets.Saturation.format(18, 5f, false));
    }

    @Test void itemCounterShowsOnlyChosenItemsThePlayerHas() {
        ctx.items.put(ItemKind.ARROWS, new ItemCount("arrow", 130));
        ctx.items.put(ItemKind.GOLDEN_APPLES, new ItemCount("apple", 0));
        ctx.items.put(ItemKind.ENDER_PEARLS, new ItemCount("pearl", 7));
        assertEquals(java.util.Arrays.asList("130"), drawn("item_counter"), "no apples, and pearls are not switched on");
        int oneRow = widget("item_counter").height();
        option("item_counter", "hidezero", "false");
        assertEquals(java.util.Arrays.asList("130", "0"), drawn("item_counter"));
        assertTrue(widget("item_counter").height() > oneRow);
        option("item_counter", "layout", "Horizontal");
        assertEquals(oneRow, widget("item_counter").height());
        option("item_counter", "pearls", "true");
        assertEquals(java.util.Arrays.asList("130", "0", "7"), drawn("item_counter"));
    }

    @Test void holdingACountedItemDoesNotListItTwice() {
        ItemCount arrows = new ItemCount("arrow", 130);
        ctx.items.put(ItemKind.HELD, new ItemCount(arrows.stack(), 130));
        ctx.items.put(ItemKind.ARROWS, arrows);
        assertEquals(java.util.Arrays.asList("130"), drawn("item_counter"));
    }

    @Test void itemCounterCanBeFoundWhileArrangingEvenWithEverythingOff() {
        ctx.items.put(ItemKind.ARROWS, new ItemCount("arrow", 0));
        assertTrue(drawn("item_counter").isEmpty());
        ctx.editing = true;
        for (String key : new String[] {"held", "arrows", "apples"}) option("item_counter", key, "false");
        assertEquals(1, drawn("item_counter").size());
    }

    @Test void scoreboardFollowsTheServerAndItsOptions() {
        assertTrue(drawn("scoreboard").isEmpty(), "nothing to show without a scoreboard");
        List<ScoreboardInfo.Row> rows = new ArrayList<>();
        rows.add(new ScoreboardInfo.Row(line("Kills"), line("12")));
        rows.add(new ScoreboardInfo.Row(line("A much longer line"), new ScoreboardInfo.Line("", 0)));
        ctx.scoreboard = new ScoreboardInfo(line("Title"), rows);
        assertEquals(java.util.Arrays.asList("Title", "Kills", "12", "A much longer line"), drawn("scoreboard"));
        int full = widget("scoreboard").height();
        option("scoreboard", "numbers", "false");
        option("scoreboard", "title", "false");
        assertEquals(java.util.Arrays.asList("Kills", "A much longer line"), drawn("scoreboard"));
        assertTrue(widget("scoreboard").height() < full);
        option("scoreboard", "hidden", "true");
        assertTrue(drawn("scoreboard").isEmpty());
        ctx.editing = true;
        assertFalse(drawn("scoreboard").isEmpty(), "hidden or not, it can be found while arranging");
    }

    @Test void scoreboardStartsWhereTheGameHasIt() {
        HudMod board = widget("scoreboard");
        board.setEnabled(ctx.config, true);
        ctx.editing = true;
        int bottom = board.y(ctx.config, 240) + board.height();
        assertTrue(bottom > 120 && bottom < 150, "bottom at " + bottom);
        assertEquals(427 - board.width() - 8, board.x(ctx.config, 427));
    }
}
