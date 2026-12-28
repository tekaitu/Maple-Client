package dev.mapleclient.core.module;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.hud.HudLayout;
import dev.mapleclient.core.profile.ProfileStore;
import dev.mapleclient.core.profile.Profiles;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.settings.SettingRows;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.waypoint.Waypoint;
import dev.mapleclient.core.waypoint.WaypointsMod;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Mods screen's side of the conversation with Maple-UI, shared by every Minecraft version. Maple-UI draws the list of mods, their
 * options and the appearance options, and reports what the player did as text events; this class applies them to the modules and the
 * config, and sends the result back. Screens only forward input, draw the frame and open other screens.
 */
public final class ModsScreenModel {
    /** Pages of the screen besides the page of each mod; must match {@code open_page} in Maple-UI. */
    private static final int LIST = -1, APPEARANCE = -2, PROFILES = -3, KEYS = -4, WAYPOINTS = -5;
    /** State bits; must match {@code ModEntry::parse} in Maple-UI. */
    private static final int ENABLED = 1, FAVORITE = 2, SWITCHABLE = 4;

    /** The Maple-UI session, as far as this screen needs it. */
    public interface Session {
        /** Id, name, description, category and note, and icon, state and preview widget, of every mod. */
        void setMods(String[] strings, int[] numbers);
        void setSettings(String[] strings, int[] numbers);
        void setPalette(int[] palette);
        void openPage(int page);
        /** What the profiles, key binds or waypoints page shows; the order of the values must match {@code set_page_state} in Maple-UI. */
        void setPageState(int page, String[] values);
        /** The next event, or null when there is none. */
        String pollEvent();
    }

    /** What only the game can do: leave the screen, to the HUD editor with the widget {@code id} selected (empty for none) or back, and use the clipboard. */
    public interface Host {
        void editHud(String id);
        void done();
        String clipboard();
        void copy(String text);
    }

    private final MapleConfig config;
    private final Host host;
    private final Profiles profiles;
    private final KeyBinds keys;
    private final List<Setting> appearance;
    private final List<MapleMod> mods;
    private Session session;
    private int page = LIST;
    /** Where {@link #startAt} opened the screen. */
    private int start = LIST;
    private MapleTheme theme;
    private String[] sentMods;
    private int[] sentStates;
    private SettingRows sentSettings;
    private String[] sentPage;
    /** What the last profile action did. */
    private String status = "";
    private List<String> profileNames = Collections.emptyList();
    /** Null where this version has none. */
    private final WaypointsMod waypoints;
    /** The waypoint whose name and place are in the form, or -1. */
    private int editing = -1;
    /** The key that waits for the player to press something, or -1. */
    private int listening = -1;

    /** {@code unsupported} are the appearance options that do nothing on this version; they are left out. */
    public ModsScreenModel(MapleConfig config, Collection<String> unsupported, Profiles profiles, KeyBinds keys, Host host) {
        this.config = config;
        this.host = host;
        this.profiles = profiles;
        this.keys = keys;
        Set<String> hidden = new HashSet<String>(unsupported);
        List<Setting> shown = new ArrayList<Setting>();
        for (Setting s : Appearance.settings()) if (!hidden.contains(s.key())) shown.add(s);
        appearance = Collections.unmodifiableList(shown);
        mods = ModRegistry.userVisible();
        WaypointsMod found = null;
        for (MapleMod mod : mods) if (mod instanceof WaypointsMod) found = (WaypointsMod) mod;
        waypoints = found;
    }

    /** Chooses the first page: {@code appearance}, {@code profiles}, {@code keys}, {@code waypoint_list} or the id of a mod. Anything else is the list. */
    public ModsScreenModel startAt(String place) {
        if (place.equals("appearance")) show(APPEARANCE);
        else if (place.equals("profiles")) show(PROFILES);
        else if (place.equals("keys")) show(KEYS);
        else if (place.equals("waypoint_list")) show(WAYPOINTS);
        else for (int i = 0; i < mods.size(); i++) if (mods.get(i).id().equals(place)) show(i);
        start = page;
        return this;
    }

    /** Starts talking to a session on the page that was open last, or stops when it is null. */
    public void attach(Session next) {
        session = next;
        sentMods = null;
        sentStates = null;
        sentSettings = null;
        sentPage = null;
        listening = -1;
        theme = Appearance.theme(config);
        if (next == null) return;
        syncMods();
        // The first page a session hears about is where Escape closes the screen, also after a resize on another page.
        int current = page;
        if (start != LIST) next.openPage(start);
        if (current != start) next.openPage(current);
        drainEvents();
    }

    /** Sends whatever changed since the last call, also when something else changed it. Cheap when nothing did. */
    public void sync() {
        if (session == null) return;
        MapleTheme now = Appearance.theme(config);
        if (now != theme) {
            theme = now;
            session.setPalette(MapleDashboardDesign.palette(now));
        }
        syncMods();
        if (page == PROFILES || page == KEYS || page == WAYPOINTS) syncPage();
        else if (page != LIST) syncSettings();
    }

    private void syncPage() {
        List<String> values = new ArrayList<String>();
        if (page == PROFILES) {
            values.add(profiles.active());
            values.add(status);
            values.addAll(profileNames);
        } else if (page == WAYPOINTS) {
            addWaypoints(values);
        } else {
            for (int i = 0; i < keys.count(); i++) {
                String conflict = keys.conflict(i);
                values.add(keys.name(i));
                values.add(conflict.isEmpty() ? "" : "Also used by " + conflict);
                values.add(keys.key(i));
                values.add(i == listening ? "listening" : keys.bound(i) ? "bound" : "");
            }
        }
        String[] now = values.toArray(new String[0]);
        if (Arrays.equals(now, sentPage)) return;
        sentPage = now;
        session.setPageState(page, now);
    }

    private void syncMods() {
        String[] strings = new String[mods.size() * 5];
        int[] numbers = new int[mods.size() * 3];
        for (int i = 0; i < mods.size(); i++) {
            MapleMod mod = mods.get(i);
            boolean switchable = mod.available() && !mod.isCoreProtected();
            strings[i * 5] = mod.id();
            strings[i * 5 + 1] = mod.name();
            strings[i * 5 + 2] = mod.note().isEmpty() ? mod.description() : mod.description() + " " + mod.note();
            strings[i * 5 + 3] = mod.category().label;
            strings[i * 5 + 4] = switchable ? "" : mod.available() ? "Always on" : mod.statusLabel();
            numbers[i * 3] = mod.icon();
            numbers[i * 3 + 1] = (isOn(mod) ? ENABLED : 0) | (mod.favorite(config) ? FAVORITE : 0) | (switchable ? SWITCHABLE : 0);
            numbers[i * 3 + 2] = mod.available() && mod instanceof HudElement ? HudElementRegistry.all().indexOf(mod) : -1;
        }
        if (Arrays.equals(strings, sentMods) && Arrays.equals(numbers, sentStates)) return;
        sentMods = strings;
        sentStates = numbers;
        session.setMods(strings, numbers);
    }

    /** A widget that was taken off the HUD is not on, whatever its own switch says. */
    private boolean isOn(MapleMod mod) {
        return mod instanceof HudElement ? mod.enabled(config) && !((HudElement) mod).removed(config) : mod.enabled(config);
    }

    private void syncSettings() {
        SettingRows rows = new SettingRows(config, pageId(), pageSettings());
        if (page == APPEARANCE) showThemes(rows);
        if (rows.sameAs(sentSettings)) return;
        sentSettings = rows;
        session.setSettings(rows.strings, rows.numbers);
    }

    private void showThemes(SettingRows rows) {
        List<Setting> settings = pageSettings();
        for (int i = 0; i < settings.size(); i++) if (settings.get(i).key().equals("theme")) rows.showAsThemes(i, Appearance.distinctThemes(), Appearance.distinctTheme(config), Appearance.themeColours(config));
    }

    private String pageId() { return page == APPEARANCE ? Appearance.ID : mods.get(page).id(); }

    private List<Setting> pageSettings() {
        if (page == APPEARANCE) return appearance;
        return mods.get(page).available() ? mods.get(page).settings() : Collections.<Setting>emptyList();
    }

    /** Applies everything the player did since the last call. Stops early when an event closes or replaces the session. */
    public void drainEvents() {
        Session source = session;
        if (source == null) return;
        boolean changed = false;
        for (String event; (event = source.pollEvent()) != null;) {
            apply(event.split("\\t", -1));
            if (session != source) return;
            changed = true;
        }
        if (changed) sync();
    }

    private void apply(String[] f) {
        String value = f.length > 1 ? f[1] : "";
        switch (f[0]) {
            case "navigate":
                if (value.equals("done")) host.done();
                else if (value.equals("hud")) host.editHud("");
                return;
            case "page":
                show(value.equals("appearance") ? APPEARANCE : value.equals("profiles") ? PROFILES : value.equals("keys") ? KEYS : value.equals("waypoints") ? WAYPOINTS : LIST);
                return;
            case "profile":
                profile(value, f.length > 2 ? f[2] : "");
                return;
            case "key":
                key(value, f.length > 2 ? f[2] : "");
                return;
            case "waypoint":
                if (waypoints != null) waypoint(value, f);
                return;
            case "setting":
                if (f.length > 2 && hasOptions()) set(value, f[2]);
                return;
            case "reset":
                if (hasOptions()) ModSettings.reset(config, pageId(), pageSettings());
                return;
            default:
        }
        int index = number(value);
        if (index < 0 || index >= mods.size()) return;
        MapleMod mod = mods.get(index);
        switch (f[0]) {
            case "open": show(index); return;
            case "position": host.editHud(mod.id()); return;
            case "enabled": if (f.length > 2) HudLayout.switchMod(mod, Boolean.parseBoolean(f[2]), config, ModRegistry.context()); return;
            case "favorite": if (f.length > 2) mod.setFavorite(config, Boolean.parseBoolean(f[2])); return;
            default:
        }
    }

    private void show(int next) {
        page = next;
        // Maple-UI starts every page without options.
        sentSettings = null;
        sentPage = null;
        listening = -1;
        status = "";
        editing = -1;
        if (next == PROFILES) profileNames = profiles.names();
    }

    private boolean hasOptions() { return page >= 0 || page == APPEARANCE; }

    // ---- profiles ----------------------------------------------------------------------------------------------------------

    private void profile(String action, String argument) {
        try {
            status = act(action, argument);
        } catch (IllegalArgumentException refused) {
            // A share code that cannot be read; the message is meant for the player.
            status = refused.getMessage();
        } catch (IOException failed) {
            status = "That did not work. The profile files could not be read or written.";
        }
        profileNames = profiles.names();
    }

    private String act(String action, String argument) throws IOException {
        switch (action) {
            case "create":
                return profiles.atLimit() ? full() : "Saved your current settings as " + profiles.create(argument) + ".";
            case "import":
                return profiles.atLimit() ? full() : "Imported as " + profiles.importCode(host.clipboard()) + ". Press Load to use it.";
            case "share_current":
                host.copy(profiles.shareCurrent());
                return "Copied a code of your current settings.";
            default:
        }
        int row = number(argument);
        if (row < 0 || row >= profileNames.size()) return status;
        String name = profileNames.get(row);
        switch (action) {
            case "load":
                profiles.apply(name);
                return "Loaded " + name + ".";
            case "save":
                profiles.save(name);
                return "Saved your current settings to " + name + ".";
            case "share":
                host.copy(profiles.share(name));
                return "Copied a code of " + name + ".";
            case "delete":
                profiles.delete(name);
                return "Deleted " + name + ".";
            default:
                return status;
        }
    }

    private static String full() { return "You can keep up to " + ProfileStore.MAX_PROFILES + " profiles."; }

    private static int number(String text) {
        try { return Integer.parseInt(text); } catch (NumberFormatException damaged) { return -1; }
    }

    // ---- waypoints ---------------------------------------------------------------------------------------------------------

    /** A message, whether there is a world, the row being edited with its name and place, then name, detail, colour and state of each waypoint. */
    private void addWaypoints(List<String> values) {
        ModContext m = ModRegistry.context();
        boolean ready = waypoints != null && m.inWorld();
        Waypoint edited = ready ? waypoints.find(m, editing) : null;
        if (edited == null) editing = -1;
        String off = ready && !waypoints.enabled(config) && !waypoints.points(m).isEmpty() ? "Waypoints is switched off, so none are shown in the world." : "";
        values.add(status.isEmpty() ? off : status);
        values.add(ready ? "world" : "");
        values.add(edited == null ? "" : Integer.toString(editing));
        values.add(edited == null ? "" : edited.name);
        values.add(edited == null ? "" : edited.position());
        if (!ready) return;
        for (Waypoint point : waypoints.points(m)) {
            values.add(point.name);
            values.add(waypoints.detail(m, point));
            values.add(ColorValue.hex(point.rgb));
            values.add(point.shown ? "shown" : "hidden");
        }
    }

    private void waypoint(String action, String[] f) {
        ModContext m = ModRegistry.context();
        String first = f.length > 2 ? f[2] : "", second = f.length > 3 ? f[3] : "";
        int row = number(first);
        switch (action) {
            case "add": status = waypoints.add(m, first, second); return;
            case "save":
                status = waypoints.change(m, editing, first, second);
                if (status.startsWith("Changed")) editing = -1;
                return;
            case "cancel": editing = -1; status = ""; return;
            case "edit": editing = row; status = ""; return;
            case "color": waypoints.nextColor(m, row); return;
            case "toggle": waypoints.toggle(m, row); return;
            case "delete": status = waypoints.delete(m, row); editing = -1; return;
            default:
        }
    }

    // ---- key binds ---------------------------------------------------------------------------------------------------------

    private void key(String action, String argument) {
        listening = -1;
        if (action.equals("reset")) {
            keys.reset();
            return;
        }
        int row = number(argument);
        if (row < 0 || row >= keys.count()) return;
        if (action.equals("clear")) keys.clear(row);
        else if (action.equals("listen")) listening = row;
    }

    /** Whether the next key or mouse button belongs to a key bind. The screen then calls one of the three methods below instead of using it. */
    public boolean listening() { return listening >= 0; }

    public void bind(int code) { keys.bind(listening, code); stopListening(); }
    public void unbind() { keys.clear(listening); stopListening(); }
    public void stopListening() { listening = -1; sync(); }


    private void set(String key, String value) {
        for (Setting s : pageSettings()) {
            if (!s.key().equals(key)) continue;
            ModSettings.set(config, pageId(), s, value);
            return;
        }
    }
}
