package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.KeyBinds;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.module.ModsScreenModel;
import dev.mapleclient.core.profile.Profiles;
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
        String[] page = {};
        @Override public void setPageState(int id, String[] values) { page = values; sent++; }
        @Override public void setPalette(int[] palette) { palettes++; }
        /** Maple-UI reports a page it opens for the host the same way as one the player opened. */
        final List<Integer> pages = new ArrayList<>();
        @Override public void openPage(int page) { pages.add(page); events.add(page == -2 ? "page\tappearance" : page == -3 ? "page\tprofiles" : page == -4 ? "page\tkeys" : page == -5 ? "page\twaypoints" : "open\t" + page); }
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
    private java.nio.file.Path directory;
    private String clipboard = "";
    private final FakeKeys keys = new FakeKeys();

    /** Two keys; 0 stands for none. */
    private static final class FakeKeys implements KeyBinds {
        final int[] codes = {46, 0};
        @Override public int count() { return codes.length; }
        @Override public String name(int row) { return row == 0 ? "Zoom" : "FPS on/off"; }
        @Override public String key(int row) { return codes[row] == 0 ? "None" : "K" + codes[row]; }
        @Override public boolean bound(int row) { return codes[row] != 0; }
        @Override public String conflict(int row) { return codes[0] == codes[1] ? name(1 - row) : ""; }
        @Override public void bind(int row, int code) { codes[row] = code; }
        @Override public void clear(int row) { codes[row] = 0; }
        @Override public void reset() { codes[0] = 46; codes[1] = 0; }
    }
    private ModsScreenModel model;

    @BeforeEach void setUp() {
        ModRegistry.reset(); HudElementRegistry.reset();
        TestContext ctx = new TestContext();
        config = ctx.config;
        directory = ctx.directory;
        ModRegistry.bind(ctx);
        CoreWidgets.register();
        model = new ModsScreenModel(config, List.of("blur"), new Profiles(directory), keys, new ModsScreenModel.Host() {
            @Override public String clipboard() { return clipboard; }
            @Override public void copy(String text) { clipboard = text; }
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

    @Test void themesAreShownAsPicturesInThePlayersColours() {
        event("page", "appearance");
        int at = session.settingKeys().indexOf("theme") * SettingRows.STRINGS;
        assertEquals("THEME", session.settings[at + 2]);
        String[] pictures = session.settings[at + 6].split("\u001f");
        assertEquals(session.settings[at + 9].split("\u001f").length, pictures.length);
        assertEquals(pictures.length, new java.util.HashSet<>(Arrays.asList(pictures)).size(), "every picture is different");
        assertEquals("Light", session.settings[at + 3], "the default theme is the light one");
        for (String picture : pictures) assertTrue(picture.matches("(FF[0-9A-F]{6}){4}"), picture);
        event("setting", "theme", "Midnight");
        assertEquals("Midnight", session.settings[at + 3]);
        event("setting", "accent", "#123456");
        for (String picture : session.settings[at + 6].split("\u001f")) assertTrue(picture.endsWith("FF123456"), picture);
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

    @Test void profilesAreSavedLoadedSharedAndDeleted() {
        event("page", "profiles");
        assertEquals(List.of("", ""), List.of(session.page));
        event("profile", "create", "Bed Wars");
        assertEquals("Bed Wars", session.page[0]);
        assertEquals("Bed Wars", session.page[2]);
        event("enabled", "" + index("fps"), "false");
        event("profile", "create", "");
        assertEquals("Profile", session.page[0]);
        event("profile", "load", "0");
        assertTrue(mod("fps").enabled(config), "the first profile was saved with FPS on");
        assertEquals(1 | 4, state("fps"), "the list follows");
        assertEquals("Loaded Bed Wars.", session.page[1]);
        event("profile", "share", "1");
        event("profile", "import");
        assertEquals(5, session.page.length, "three profiles now");
        event("profile", "delete", "0");
        assertEquals(4, session.page.length);
        assertEquals("", session.page[0], "the deleted profile is no longer in use");
        clipboard = "hello";
        event("profile", "import");
        assertEquals("That is not a Maple profile code.", session.page[1]);
        event("profile", "load", "99");
        event("profile", "load", "x");
        assertEquals(4, session.page.length);
    }

    @Test void aKeyIsBoundToWhatIsPressedNext() {
        event("page", "keys");
        assertEquals(List.of("Zoom", "", "K46", "bound", "FPS on/off", "", "None", ""), List.of(session.page));
        assertFalse(model.listening());
        event("key", "listen", "1");
        assertTrue(model.listening());
        assertEquals("listening", session.page[7]);
        model.bind(46);
        assertFalse(model.listening());
        assertEquals("Also used by Zoom", session.page[5]);
        event("key", "listen", "1");
        model.unbind();
        assertEquals("None", session.page[6]);
        event("key", "listen", "0");
        event("page", "mods");
        assertFalse(model.listening(), "leaving the page stops waiting");
        event("page", "keys");
        event("key", "clear", "0");
        assertEquals("None", session.page[2]);
        event("key", "reset");
        assertEquals("K46", session.page[2]);
        event("key", "listen", "7");
        assertFalse(model.listening());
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

    @Test void aNewSessionFirstHearsWhereTheScreenStarted() {
        model.startAt("profiles").attach(session);
        assertEquals(List.of(-3), session.pages);
        event("page", "appearance");
        FakeSession resized = new FakeSession();
        model.attach(resized);
        assertEquals(List.of(-3, -2), resized.pages);
        resized.events.add("page\tmods");
        model.drainEvents();
        resized = new FakeSession();
        model.attach(resized);
        assertEquals(List.of(-3, -1), resized.pages);
    }

    @Test void waypointsAreManagedOnTheirPage() {
        ModRegistry.register(new dev.mapleclient.core.waypoint.WaypointsMod());
        model = new ModsScreenModel(config, List.of(), new Profiles(directory), keys, new ModsScreenModel.Host() {
            @Override public String clipboard() { return ""; }
            @Override public void copy(String text) { }
            @Override public void editHud(String id) { }
            @Override public void done() { }
        }).startAt("waypoint_list");
        model.attach(session);
        model.drainEvents();
        assertEquals(List.of("", "world", "", "", ""), List.of(session.page));
        event("waypoint", "add", "Base", "1 2");
        assertTrue(session.page[0].startsWith("Write"));
        event("waypoint", "add", "Base", "1 2 3");
        assertEquals("Added Base.", session.page[0]);
        assertEquals(List.of("Base", "1 2 3 \u00B7 Overworld \u00B7 4 m", "#E25303", "shown"), Arrays.asList(session.page).subList(5, 9));
        assertEquals(1 | 4, state("waypoints"), "it was switched on");
        event("waypoint", "edit", "0");
        assertEquals(List.of("0", "Base", "1 2 3"), Arrays.asList(session.page).subList(2, 5));
        event("waypoint", "save", "Farm", "nowhere");
        assertEquals("0", session.page[2], "still open to be corrected");
        event("waypoint", "save", "Farm", "4 5 6");
        assertEquals("", session.page[2]);
        event("waypoint", "color", "0");
        event("waypoint", "toggle", "0");
        assertEquals(List.of("Farm", "#3FB950", "hidden"), List.of(session.page[5], session.page[7], session.page[8]));
        event("enabled", "" + index("waypoints"), "false");
        event("page", "mods");
        event("page", "waypoints");
        assertTrue(session.page[0].contains("switched off"));
        event("waypoint", "delete", "0");
        event("waypoint", "delete", "0");
        assertEquals("That waypoint is gone.", session.page[0]);
        assertEquals(5, session.page.length);
    }
}
