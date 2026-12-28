package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.module.ModsScreenModel;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.SettingRows;
import dev.mapleclient.core.theme.Appearance;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModsScreenModelTest {
    private static final class FakeSession implements ModsScreenModel.Session {
        final Deque<String> events = new ArrayDeque<>();
        String[] mods = {}, settings = {};
        int[] states = {};
        int sent, palettes;
        @Override public void setMods(String[] strings, int[] numbers) { mods = strings; states = numbers; sent++; }
        @Override public void setSettings(String[] strings, int[] numbers) {
            settings = strings;
            sent++;
            assertEquals(strings.length / SettingRows.STRINGS * SettingRows.NUMBERS, numbers.length);
        }
        @Override public void setPalette(int[] palette) { palettes++; }
        /** Maple-UI reports a page it opens for the host the same way as one the player opened. */
        @Override public void openPage(int page) { events.add(page == -2 ? "page\tappearance" : "open\t" + page); }
        @Override public String pollEvent() { return events.poll(); }

        List<String> settingKeys() {
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < settings.length; i += SettingRows.STRINGS) keys.add(settings[i]);
            return keys;
        }
    }

    private final FakeSession session = new FakeSession();
    private final List<String> opened = new ArrayList<>();
    private MapleConfig config;
    private ModsScreenModel model;

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        TestContext ctx = new TestContext();
        config = ctx.config;
        ModRegistry.bind(ctx);
        CoreWidgets.register();
        model = new ModsScreenModel(config, List.of("blur"), new ModsScreenModel.Navigator() {
            @Override public void editHud(String id) { opened.add("hud:" + id); }
            @Override public void done() { opened.add("done"); model.attach(null); }
        });
        model.attach(session);
    }
    @AfterEach void tearDown() { ModRegistry.reset(); HudElementRegistry.reset(); }

    private static int index(String id) {
        for (int i = 0; i < ModRegistry.userVisible().size(); i++) if (ModRegistry.userVisible().get(i).id().equals(id)) return i;
        throw new AssertionError(id);
    }
    private static MapleMod mod(String id) { return ModRegistry.find(id).orElseThrow(); }
    private void event(String... fields) { session.events.add(String.join("\t", fields)); model.drainEvents(); }
    private int state(String id) { return session.states[index(id) * 3 + 1]; }

    @Test void everyModIsDescribedWithItsStateAndPreview() {
        int count = ModRegistry.userVisible().size();
        assertEquals(count * 5, session.mods.length);
        assertEquals("FPS", session.mods[index("fps") * 5 + 1]);
        assertEquals(1 | 4, state("fps"), "on and switchable");
        assertEquals(4, state("clock"), "not on the HUD");
        assertEquals(HudEditorModel.indexOf("clock"), session.states[index("clock") * 3 + 2]);
        for (String text : session.mods) assertNotNull(text);
    }

    @Test void switchesAndFavoritesReachTheConfigAndTheScreen() {
        event("enabled", "" + index("fps"), "false");
        assertFalse(mod("fps").enabled(config));
        assertEquals(4, state("fps"));
        event("favorite", "" + index("fps"), "true");
        assertTrue(mod("fps").favorite(config));
        assertEquals(2 | 4, state("fps"));
    }

    @Test void switchingOnAWidgetPutsItBackWhereItIsFree() {
        event("enabled", "" + index("clock"), "true");
        HudElement clock = (HudElement) mod("clock");
        assertTrue(clock.visible(config));
        assertEquals(1 | 4, state("clock"));
        for (HudElement other : HudElementRegistry.all()) {
            if (other == clock || !other.visible(config)) continue;
            boolean apart = clock.x(config, 427) >= other.x(config, 427) + other.width() || other.x(config, 427) >= clock.x(config, 427) + clock.width()
                || clock.y(config, 240) >= other.y(config, 240) + other.height() || other.y(config, 240) >= clock.y(config, 240) + clock.height();
            assertTrue(apart, "clock covers " + other.id());
        }
    }

    @Test void optionsBelongToTheOpenPage() {
        event("setting", "hours", "12-hour");
        assertEquals(0, session.settings.length, "no page is open");
        event("open", "" + index("clock"));
        assertTrue(session.settingKeys().contains("hours"));
        event("setting", "hours", "12-hour");
        assertEquals("12-hour", ModSettings.get(config, "clock", mod("clock").settings(), "hours"));
        assertEquals("12-hour", session.settings[session.settingKeys().indexOf("hours") * SettingRows.STRINGS + 3]);
        event("reset");
        assertEquals("24-hour", ModSettings.get(config, "clock", mod("clock").settings(), "hours"));
    }

    @Test void appearanceOffersOnlyWhatTheVersionSupportsAndShowsAtOnce() {
        event("page", "appearance");
        assertFalse(session.settingKeys().contains("blur"));
        assertTrue(session.settingKeys().containsAll(Arrays.asList("theme", "accent", "font")));
        event("setting", "blur", Appearance.BLUR_ALL);
        assertFalse(Appearance.blurMenus(config), "an option that is not offered cannot be set");
        event("setting", "theme", "Dark");
        assertEquals("Dark", Appearance.currentThemeName(config));
        assertEquals(1, session.palettes);
    }

    @Test void nothingIsSentWhileNothingChanges() {
        event("open", "" + index("fps"));
        int sent = session.sent;
        model.sync();
        model.drainEvents();
        assertEquals(sent, session.sent);
    }

    @Test void aNewSessionReturnsToTheOpenPage() {
        event("open", "" + index("clock"));
        FakeSession next = new FakeSession();
        model.attach(next);
        assertTrue(next.settingKeys().contains("hours"));
    }

    @Test void theScreenLeadsToTheEditorAndBack() {
        event("position", "" + index("clock"));
        event("navigate", "hud");
        session.events.add("navigate\tdone");
        session.events.add("enabled\t0\tfalse");
        model.drainEvents();
        assertEquals(List.of("hud:clock", "hud:", "done"), opened);
        assertEquals(1, session.events.size(), "events after leaving are not read");
    }

    @Test void damagedAndUnknownEventsAreIgnored() {
        for (String bad : new String[] {"", "navigate", "open\tx", "open\t999", "open\t-3", "enabled\t0", "setting", "future\t0\t1"}) session.events.add(bad);
        model.drainEvents();
        assertTrue(opened.isEmpty());
        assertTrue(mod(ModRegistry.userVisible().get(0).id()).enabled(config));
    }
}
