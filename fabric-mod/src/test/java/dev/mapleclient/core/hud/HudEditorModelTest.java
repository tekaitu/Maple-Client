package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.settings.ModSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HudEditorModelTest {
    private static final class FakeSession implements HudEditorModel.Session {
        final Deque<String> events = new ArrayDeque<>();
        final List<Integer> synced = new ArrayList<>();
        int lastState, settingsSent;
        String[] rows = {};
        @Override public void syncHudWidget(int index, float x, float y, float width, float height, int state) { synced.add(index); lastState = state; }
        @Override public void setHudSettings(String[] next, int[] ranges) { rows = next; settingsSent++; assertEquals(next.length / 12 * 3, ranges.length); }
        @Override public String pollHudEvent() { return events.poll(); }
    }

    private final FakeSession session = new FakeSession();
    private final List<String> opened = new ArrayList<>();
    private MapleConfig config;
    private HudEditorModel model;

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        TestContext ctx = new TestContext();
        config = ctx.config;
        ModRegistry.bind(ctx);
        CoreWidgets.register();
        model = new HudEditorModel(config, "", opened::add);
        model.attach(session, 427, 240);
    }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private static HudElement widget(String id) { return HudElementRegistry.find(id).get(); }
    private void event(String name, String id, String... values) {
        session.events.add(name + "\t" + HudEditorModel.indexOf(id) + (values.length == 0 ? "" : "\t" + String.join("\t", values)));
        model.drainEvents();
    }

    @Test void theSessionStartsWithEveryWidget() {
        int n = HudElementRegistry.all().size();
        assertEquals(n, HudEditorModel.ids().length);
        assertEquals(n, HudEditorModel.labels().length);
        assertEquals(n * 4, HudEditorModel.geometry(config, 427, 240).length);
        int[] states = HudEditorModel.states(config);
        assertEquals(1, states[HudEditorModel.indexOf("fps")] & 3);
        assertEquals(2, states[HudEditorModel.indexOf("clock")] & 3);
        assertEquals(-1, HudEditorModel.indexOf("nothing"));
    }

    @Test void everyActionReachesTheConfigAndIsConfirmed() {
        event("move", "fps", "100.00", "50.00", Integer.toString(widget("fps").width()), Integer.toString(widget("fps").height()));
        assertEquals(100, widget("fps").x(config, 427));
        assertEquals(50, widget("fps").y(config, 240));
        event("enabled", "fps", "false");
        assertFalse(widget("fps").enabled(config));
        event("locked", "fps", "true");
        assertTrue(HudLayout.isLocked(widget("fps"), config));
        assertEquals(4, session.lastState & 7);
        event("removed", "fps", "true");
        assertTrue(widget("fps").removed(config));
        event("restore", "clock");
        assertTrue(widget("clock").visible(config));
        assertEquals("clock", model.selectedId());
        event("reset-position", "fps");
        assertEquals(widget("fps").defaultX(), widget("fps").x(config, 427));
        assertFalse(session.synced.isEmpty());
    }

    private int group(String id) { return HudEditorModel.states(config)[HudEditorModel.indexOf(id)] >> 8; }
    private String option(String id, String key) { return ModSettings.get(config, id, ((HudMod) widget(id)).settings(), key); }
    private static String index(String id) { return Integer.toString(HudEditorModel.indexOf(id)); }

    @Test void linkedWidgetsShareAGroupUntilTheyArePartedAgain() {
        assertEquals(0, group("fps"));
        event("link", "fps", index("ping"));
        assertTrue(group("fps") > 0);
        assertEquals(group("fps"), group("ping"));
        assertEquals(0, group("cps"));
        event("link", "coordinates", index("cps"));
        assertNotEquals(group("fps"), group("cps"));
        event("link", "ping", index("cps"), "999");
        assertEquals(group("fps"), group("coordinates"), "joining one of a group joins all of it");
        assertEquals(1, HudEditorModel.states(config)[HudEditorModel.indexOf("fps")] & 7, "the other states are kept");

        event("unlink", "fps");
        assertEquals(0, group("fps"));
        assertEquals(group("ping"), group("coordinates"));
        event("link", "fps", index("clock"));
        assertNotEquals(group("fps"), group("ping"), "a new group is not mixed up with the one it left");
        session.synced.clear();
        event("removed", "clock", "true");
        assertEquals(0, group("fps"), "nothing is linked to itself");
        assertTrue(session.synced.contains(HudEditorModel.indexOf("fps")));
        event("reset-position", "ping");
        assertEquals(0, group("ping"));
        assertTrue(group("cps") > 0);
        event("unlink", "cps");
        assertEquals(0, group("coordinates"));
    }

    @Test void linkedWidgetsMakeRoomForTheOneThatIsResized() {
        HudElement fps = widget("fps"), ping = widget("ping");
        fps.setPosition(config, 20, 100, 427, 240);
        int beside = 20 + fps.width() + 2, small = fps.width(), high = fps.height();
        ping.setPosition(config, beside, 100, 427, 240);
        event("link", "ping", index("fps"));
        event("move", "fps", "20", "100", Integer.toString(small * 2), Integer.toString(high * 2));
        assertTrue(fps.width() > small, "it was made larger");
        assertEquals(20 + fps.width() + 2, ping.x(config, 427));
        assertTrue(session.synced.contains(HudEditorModel.indexOf("ping")));
        event("move", "fps", "20", "100", Integer.toString(fps.width()), Integer.toString(fps.height()));
        event("move", "fps", "20", "100", Integer.toString(small), Integer.toString(high));
        assertEquals(20 + fps.width() + 2, ping.x(config, 427), "it comes back while the size is still being chosen");
    }

    @Test void aLockAppliesToEverythingThatJoins() {
        event("locked", "ping", "true");
        event("link", "fps", index("ping"));
        assertTrue(HudLayout.isLocked(widget("fps"), config));
        assertFalse(HudLayout.isLocked(widget("cps"), config));
    }

    @Test void aLayoutPartsLinkedWidgetsAndUndoingItLinksThemAgain() {
        event("link", "fps", index("ping"));
        session.events.add("layout\tpvp");
        model.drainEvents();
        assertEquals(0, group("fps"));
        session.events.add("layout\tundo");
        model.drainEvents();
        assertTrue(group("fps") > 0);
        assertEquals(group("fps"), group("ping"));
    }

    @Test void oneWidgetsLookCanBeGivenToAllAndTakenBack() {
        HudMod fps = (HudMod) widget("fps");
        ModSettings.set(config, "fps", ModSettings.find(fps.settings(), "background"), "true");
        ModSettings.set(config, "fps", ModSettings.find(fps.settings(), "color"), "#112233");
        ModSettings.set(config, "fps", ModSettings.find(fps.settings(), "radius"), "2");
        ModSettings.set(config, "fps", ModSettings.find(fps.settings(), "scale"), "150");
        ModSettings.set(config, "ping", ModSettings.find(((HudMod) widget("ping")).settings(), "color"), "#445566");
        String format = option("ping", "format");
        event("look", "fps");
        assertEquals("true", option("ping", "background"));
        assertEquals("#112233", option("ping", "color"));
        assertEquals("#112233", option("coordinates", "color"));
        assertEquals("2", option("scoreboard", "radius"));
        assertEquals("true", option("keystrokes", "background"));
        assertEquals("100", option("ping", "scale"), "sizes stay");
        assertEquals(format, option("ping", "format"));

        event("select", "ping");
        session.events.add("look-undo");
        model.drainEvents();
        assertEquals("false", option("ping", "background"));
        assertEquals("#445566", option("ping", "color"));
        assertEquals("4", option("scoreboard", "radius"));
        assertEquals("#112233", option("fps", "color"));
        assertEquals("#445566", session.rows[java.util.Arrays.asList(session.rows).indexOf("color") + 3], "the open options follow");
        session.events.add("look-undo");
        model.drainEvents();
        assertEquals("#445566", option("ping", "color"), "there is nothing left to undo");
    }

    @Test void optionsAreShownChangedAndReset() {
        event("select", "clock");
        assertEquals("hours", session.rows[0]);
        session.events.add("setting\thours\t12-hour");
        model.drainEvents();
        assertEquals("12-hour", ModSettings.get(config, "clock", ((HudMod) widget("clock")).settings(), "hours"));
        assertEquals("12-hour", session.rows[3]);
        int sent = session.settingsSent;
        model.syncSettings();
        assertEquals(sent, session.settingsSent, "nothing changed, nothing sent");
        event("reset-options", "clock");
        assertEquals("24-hour", session.rows[3]);
    }

    @Test void resizingUsesTheScaleOption() {
        int w = widget("fps").width(), h = widget("fps").height();
        event("move", "fps", "8", "8", Integer.toString(w * 2), Integer.toString(h * 2));
        assertEquals(200, ModSettings.number(config, "fps", ((HudMod) widget("fps")).settings(), "scale"));
    }

    @Test void damagedAndUnknownEventsAreIgnored() {
        for (String bad : new String[] {"", "navigate", "setting\tx", "move\t0\t1", "enabled\t0", "select\t999", "select\t-1", "future\t0"}) session.events.add(bad);
        model.drainEvents();
        assertTrue(opened.isEmpty());
        assertTrue(session.synced.isEmpty());
    }

    @Test void leavingStopsReadingEvents() {
        HudEditorModel[] self = {null};
        self[0] = new HudEditorModel(config, "", d -> { opened.add(d); self[0].attach(null, 427, 240); });
        self[0].attach(session, 427, 240);
        session.events.add("navigate\tdone");
        session.events.add("navigate\tsettings");
        self[0].drainEvents();
        assertEquals(List.of("done"), opened);
        self[0].drainEvents();
        assertEquals(1, session.events.size());
    }

    @Test void aNewScreenSizeMovesEveryWidgetOnce() {
        model.resizeWidgets(427, 240);
        assertTrue(session.synced.isEmpty());
        model.resizeWidgets(640, 360);
        assertEquals(HudElementRegistry.all().size(), session.synced.size());
    }

    @Test void addedWidgetsDoNotLandOnOthers() {
        for (HudElement e : HudElementRegistry.all()) if (e.removed(config)) event("restore", e.id());
        HudElement direction = widget("direction"), potions = widget("potion_effects");
        int d = direction.y(config, 240), p = potions.y(config, 240);
        assertTrue(d >= p + potions.height() || p >= d + direction.height());
        event("move", "clock", "200", "100", "50", "16");
        event("removed", "clock", "true");
        event("restore", "clock");
        assertEquals(200, widget("clock").x(config, 427), "a place the player chose is kept");
    }

    @Test void layoutsFitTheScreenWithoutOverlapsAndCanBeUndone() {
        event("move", "fps", "100", "50", Integer.toString(widget("fps").width()), Integer.toString(widget("fps").height()));
        event("restore", "clock");
        event("locked", "ping", "true");
        int pingX = widget("ping").x(config, 427);
        for (String name : new String[] {"minimal", "pvp", "exploration", "default"}) {
            session.events.add("layout\t" + name);
            model.drainEvents();
            var shown = HudLayout.active(HudElementRegistry.all(), config);
            assertTrue(shown.size() >= 2, name);
            assertEquals(pingX, widget("ping").x(config, 427), "a locked widget stays");
            if (name.equals("default")) continue;
            for (HudElement a : shown) for (HudElement b : shown) if (a != b)
                assertFalse(a.x(config, 427) < b.x(config, 427) + b.width() && b.x(config, 427) < a.x(config, 427) + a.width()
                    && a.y(config, 240) < b.y(config, 240) + b.height() && b.y(config, 240) < a.y(config, 240) + a.height(),
                    name + ": " + a.id() + " over " + b.id());
        }
        assertFalse(widget("clock").visible(config));
        session.events.add("layout\tundo");
        model.drainEvents();
        assertTrue(widget("coordinates").visible(config), "back to the layout before the last one");
        session.events.add("layout\tnothing");
        model.drainEvents();
        assertTrue(widget("coordinates").visible(config));
    }

    @Test void undoRestoresPositionsAndSwitches() {
        event("move", "fps", "100", "50", Integer.toString(widget("fps").width()), Integer.toString(widget("fps").height()));
        event("restore", "clock");
        int clockY = widget("clock").y(config, 240);
        session.events.add("layout\tpvp");
        session.events.add("layout\tundo");
        model.drainEvents();
        assertEquals(100, widget("fps").x(config, 427));
        assertTrue(widget("clock").visible(config));
        assertEquals(clockY, widget("clock").y(config, 240));
        assertFalse(widget("combo").visible(config));
    }
}
