package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.ItemCount;
import dev.mapleclient.core.module.ItemKind;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ItemTrackerTest {
    private static final class Stack {
        final String name; int count;
        Stack(String name, int count) { this.name = name; this.count = count; }
    }

    private TestContext ctx;
    private ItemTrackerMod tracker;
    private final Stack[] slots = new Stack[60];
    private Object player = new Object();
    private boolean alive = true;
    private long now = 10_000;
    private int asked;
    private final ItemTrackerMod.Stacks game = new ItemTrackerMod.Stacks() {
        @Override public String name(Object stack) { asked++; return ((Stack) stack).name; }
        @Override public Object icon(Object stack) { return ((Stack) stack).name; }
    };

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        ctx = new TestContext();
        ModRegistry.bind(ctx);
        CoreWidgets.register();
        tracker = CoreWidgets.itemTracker();
        tracker.setEnabled(ctx.config, true);
        slots[0] = new Stack("Stone", 10);
        tick(50);
        tick(3000);
        assertTrue(lines().isEmpty(), "what the player had all along is not news");
    }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private void tick(long millis) {
        now += millis;
        if (!tracker.begin(ctx.config, player, alive, now)) return;
        for (Stack s : slots) tracker.slot(s == null ? null : s, s == null ? 0 : s.count, game);
        tracker.end(ctx.config, now);
    }
    /** What is drawn, as "+3" and " Stone" one after the other. */
    private List<String> lines() {
        TestContext.Rec rec = new TestContext.Rec();
        tracker.render(rec, 0, 0, 0, ctx);
        return rec.texts;
    }
    private void option(String key, String value) { ModSettings.set(ctx.config, tracker.id(), ModSettings.find(tracker.settings(), key), value); }

    @Test void addsUpWhatComesAndGoes() {
        slots[0].count = 13; tick(50);
        assertEquals(Arrays.asList("+3", " Stone"), lines());
        slots[50] = new Stack("Stone", 4); tick(50);
        assertEquals(Arrays.asList("+7", " Stone"), lines(), "another place, the same item");
        slots[0].count = 1; tick(50);
        assertEquals(Arrays.asList("-5", " Stone"), lines());
        slots[0].count = 6; tick(50);
        assertTrue(lines().isEmpty(), "back to where it was");
    }

    @Test void movingAnItemIsNoChange() {
        slots[7] = slots[0]; slots[0] = null; tick(50);
        assertTrue(lines().isEmpty());
        slots[3] = new Stack("Stone", 4); slots[7] = new Stack("Stone", 6); tick(50);
        assertTrue(lines().isEmpty(), "split in two");
    }

    @Test void linesGoAfterTheirTimeAndStayWhileTheyChange() {
        slots[0].count++; tick(50);
        tick(3900);
        slots[0].count++; tick(50);
        tick(3900);
        assertEquals("+2", lines().get(0));
        tick(200);
        assertTrue(lines().isEmpty());
        slots[0].count++; tick(50);
        assertEquals("+1", lines().get(0), "counts anew");
    }

    @Test void showsOnlyWhatIsAskedFor() {
        option("lost", "false");
        slots[0].count = 2; tick(50);
        assertTrue(lines().isEmpty());
        option("ignore", " cobble , dirt,");
        slots[1] = new Stack("Cobblestone", 1); slots[2] = new Stack("Coarse Dirt", 1); slots[3] = new Stack("\u00A7bMagic \u00A7lSword", 1); tick(50);
        assertEquals(Arrays.asList("+1", " Magic Sword"), lines(), "without the codes for colours");
        option("total", "true");
        assertEquals(Arrays.asList("+1", " Magic Sword (1)"), lines());
        option("names", "false"); option("total", "false");
        assertEquals(Collections.singletonList("+1"), lines());
    }

    @Test void keepsToTheNumberOfLines() {
        option("lines", "2");
        for (int i = 1; i <= 4; i++) { slots[i] = new Stack("Item " + i, i); tick(50); }
        assertEquals(Arrays.asList("+3", " Item 3", "+4", " Item 4"), lines());
    }

    @Test void dyingRespawningAndJoiningAreNotNews() {
        slots[0].count++; tick(50);
        alive = false; slots[0] = null; tick(50);
        assertTrue(lines().isEmpty());
        player = new Object(); alive = true; tick(50);
        slots[0] = new Stack("Compass", 1); tick(500);
        assertTrue(lines().isEmpty(), "the server hands out the inventory");
        tick(2000);
        slots[0].count++; tick(50);
        assertEquals("+1", lines().get(0));
    }

    @Test void nothingIsWorkedOutWhileNothingChangesOrTheWidgetIsOff() {
        int before = asked;
        for (int i = 0; i < 20; i++) tick(50);
        assertEquals(before, asked);
        tracker.setEnabled(ctx.config, false);
        assertFalse(tracker.begin(ctx.config, player, true, now));
        assertFalse(tracker.begin(ctx.config, null, false, now));
    }

    @Test void anExampleShowsWhileArranging() {
        ctx.items.put(ItemKind.ARROWS, new ItemCount("arrow", 0));
        ctx.editing = true;
        assertEquals(Arrays.asList("+12", " Arrow"), lines());
    }
}
