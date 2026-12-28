package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.settings.SettingRows;

import java.util.Collections;
import java.util.List;

/**
 * The HUD editor's side of the conversation with Maple-UI, shared by every Minecraft version. Maple-UI draws the editor and reports
 * what the player did as text events; this class applies them to the widgets and the config, and reports the result back. Screens
 * only forward input, draw the frame and open other screens.
 */
public final class HudEditorModel {
    /** The Maple-UI session, as far as the editor needs it. */
    public interface Session {
        void syncHudWidget(int index, float x, float y, float width, float height, int state);
        void setHudSettings(String[] rows, int[] ranges);
        /** The next event, or null when there is none. */
        String pollHudEvent();
    }

    /** Opens another screen: {@code settings}, {@code social}, {@code cosmetics} or {@code done}. */
    public interface Navigator { void open(String destination); }

    /** Screens the version can open from the editor's toolbar; buttons for the others are not shown. Must match Maple-UI. */
    public static final int SETTINGS_SCREEN = 1, SOCIAL_SCREEN = 2, COSMETICS_SCREEN = 4;
    public static final int ALL_SCREENS = SETTINGS_SCREEN | SOCIAL_SCREEN | COSMETICS_SCREEN;

    private final MapleConfig config;
    private final Navigator navigator;
    private Session session;
    private int screenWidth, screenHeight;
    private final HudPlaces places = new HudPlaces();
    /** How the widgets stood before the one that is being resized, or null. */
    private HudPlaces resizing;
    /** Linked widgets move one after the other. The session hears about them once all have arrived. */
    private boolean movedGroup;
    /** What the last layout replaced. */
    private HudPresets.Snapshot beforeLayout;
    /** What giving every widget the same look replaced. */
    private HudLook beforeLook;
    private String selected;
    private SettingRows sentSettings;

    public HudEditorModel(MapleConfig config, String selectedId, Navigator navigator) {
        this.config = config;
        this.navigator = navigator;
        selected = selectedId == null ? "" : selectedId;
    }

    /** Starts talking to a session, or stops when it is null. */
    public void attach(Session next, int width, int height) {
        session = next;
        sentSettings = null;
        resize(width, height);
        if (next != null && !selected.isEmpty()) syncSettings();
    }

    public void resize(int width, int height) { screenWidth = width; screenHeight = height; }

    /** Repositions every widget after the screen changed size. */
    public void resizeWidgets(int width, int height) {
        if (width == screenWidth && height == screenHeight) return;
        resize(width, height);
        syncWidgets();
    }

    private void syncWidgets() { for (int i = 0; i < elements().size(); i++) syncWidget(i); }

    public String selectedId() { return selected; }
    public HudElement selectedElement() { return selected.isEmpty() ? null : HudElementRegistry.find(selected).orElse(null); }

    // ---- what the session is created with ---------------------------------------------------------------------------------

    private static List<HudElement> elements() { return HudElementRegistry.all(); }

    public static String[] ids() {
        String[] out = new String[elements().size()];
        for (int i = 0; i < out.length; i++) out[i] = elements().get(i).id();
        return out;
    }

    public static String[] labels() {
        String[] out = new String[elements().size()];
        for (int i = 0; i < out.length; i++) out[i] = elements().get(i).label();
        return out;
    }

    /** x, y, width and height of every widget. */
    public static float[] geometry(MapleConfig config, int width, int height) {
        HudPlaces places = new HudPlaces().update(elements(), config, width, height);
        float[] out = new float[elements().size() * 4];
        for (int i = 0; i < elements().size(); i++) {
            HudElement e = elements().get(i);
            out[i * 4] = places.x(i);
            out[i * 4 + 1] = places.y(i);
            out[i * 4 + 2] = e.width();
            out[i * 4 + 3] = e.height();
        }
        return out;
    }

    public static int[] states(MapleConfig config) {
        int[] out = new int[elements().size()];
        for (int i = 0; i < out.length; i++) out[i] = state(elements().get(i), config);
        return out;
    }

    public static int indexOf(String id) {
        for (int i = 0; i < elements().size(); i++) if (elements().get(i).id().equals(id)) return i;
        return -1;
    }

    /** 1 enabled, 2 removed, 4 locked, 8 resizable; from bit 8 on the group of linked widgets it moves with, or 0. */
    private static int state(HudElement e, MapleConfig config) {
        return (e.enabled(config) ? 1 : 0) | (e.removed(config) ? 2 : 0) | (HudLayout.isLocked(e, config) ? 4 : 0) | (scaleOf(e) != null ? 8 : 0)
            | HudLinks.group(e, elements(), config) << 8;
    }

    private static Setting scaleOf(HudElement e) {
        if (!(e instanceof MapleMod)) return null;
        for (Setting s : ((MapleMod) e).settings()) if (s.key().equals("scale") && s.kind() == Setting.Kind.SLIDER) return s;
        return null;
    }

    // ---- to Maple-UI ----------------------------------------------------------------------------------------------------------

    private void syncWidget(int index) {
        if (session == null) return;
        HudElement e = elements().get(index);
        places.update(elements(), config, screenWidth, screenHeight);
        session.syncHudWidget(index, places.x(index), places.y(index), e.width(), e.height(), state(e, config));
    }

    /** Sends the selected widget's options, unless they are what was sent last. */
    public void syncSettings() {
        if (session == null) return;
        HudElement element = selectedElement();
        List<Setting> settings = element instanceof MapleMod ? ((MapleMod) element).settings() : Collections.<Setting>emptyList();
        SettingRows rows = new SettingRows(config, selected, settings);
        if (rows.sameAs(sentSettings)) return;
        sentSettings = rows;
        session.setHudSettings(rows.strings, rows.numbers);
    }

    // ---- from Maple-UI --------------------------------------------------------------------------------------------------------

    /** Applies everything the player did since the last call. Stops early when an event closes or replaces the session. */
    public void drainEvents() {
        Session source = session;
        if (source == null) return;
        for (String event; (event = source.pollHudEvent()) != null;) {
            apply(event.split("\\t", -1));
            if (session != source) return;
        }
        if (movedGroup) syncWidgets();
        movedGroup = false;
    }

    private void apply(String[] f) {
        if (f[0].equals("navigate")) {
            if (f.length > 1) navigator.open(f[1]);
            return;
        }
        if (f[0].equals("setting")) {
            if (f.length > 2) applySetting(f[1], f[2]);
            return;
        }
        if (f[0].equals("layout")) {
            if (f.length > 1) applyLayout(f[1]);
            return;
        }
        if (f[0].equals("look-undo")) {
            if (beforeLook == null) return;
            beforeLook.restore(config);
            beforeLook = null;
            syncSettings();
            syncWidgets();
            return;
        }
        int index = f.length > 1 ? Integer.parseInt(f[1]) : -1;
        if (index < 0 || index >= elements().size()) return;
        HudElement e = elements().get(index);
        if (!f[0].equals("move")) resizing = null;
        switch (f[0]) {
            case "select":
                selected = e.id();
                syncSettings();
                return;
            case "move":
                if (f.length < 6) return;
                int x = Math.round(Float.parseFloat(f[2])), y = Math.round(Float.parseFloat(f[3]));
                HudPlaces beside = resizing != null && resizing.isResizing(index) ? resizing
                    : HudPlaces.resizing(index, elements(), config, screenWidth, screenHeight);
                if (scale(e, Float.parseFloat(f[4]), Float.parseFloat(f[5])) && HudLinks.group(e, elements(), config) != 0) {
                    // Those it is linked to make room.
                    resizing = beside;
                    resizing.resized(x, y, elements(), config, screenWidth, screenHeight);
                    movedGroup = true;
                    return;
                }
                // The end of a resize can bring the size it already has.
                if (beside == resizing && x == beside.x(index) && y == beside.y(index)) return;
                resizing = null;
                e.setPosition(config, x, y, screenWidth, screenHeight);
                if (HudLinks.group(e, elements(), config) == 0) break;
                movedGroup = true;
                return;
            case "enabled":
                if (f.length < 3) return;
                e.setEnabled(config, Boolean.parseBoolean(f[2]));
                break;
            case "locked":
                if (f.length < 3) return;
                HudLayout.setLocked(e, config, Boolean.parseBoolean(f[2]));
                break;
            case "removed":
                if (f.length < 3) return;
                e.setRemoved(config, Boolean.parseBoolean(f[2]));
                if (e.id().equals(selected)) selected = "";
                unlink(e);
                break;
            case "restore":
                HudLayout.restore(e, config);
                HudLayout.placeFree(e, elements(), config, screenWidth, screenHeight);
                selected = e.id();
                syncSettings();
                break;
            case "link":
                // The widgets it was placed beside.
                for (int i = 2; i < f.length; i++) {
                    int other = Integer.parseInt(f[i]);
                    if (other >= 0 && other < elements().size()) HudLinks.link(e, elements().get(other), elements(), config, screenWidth, screenHeight);
                }
                syncWidgets();
                return;
            case "unlink":
                unlink(e);
                return;
            case "look":
                HudLook replaced = HudLook.apply(e, elements(), config);
                if (replaced != null) beforeLook = replaced;
                syncWidgets();
                return;
            case "reset-position":
                unlink(e);
                HudLayout.resetPosition(e, config, screenWidth, screenHeight);
                break;
            case "reset-options":
                if (!(e instanceof MapleMod)) return;
                ModSettings.reset(config, e.id(), ((MapleMod) e).settings());
                syncSettings();
                break;
            default:
                return;
        }
        syncWidget(index);
    }

    /** Also tells the editor about the widgets that stay behind, which may no longer be linked to anything. */
    private void unlink(HudElement e) {
        if (HudLinks.group(e, elements(), config) == 0) return;
        HudLinks.unlink(e, elements(), config);
        syncWidgets();
    }

    private void applyLayout(String name) {
        if (name.equals("undo")) {
            if (beforeLayout == null) return;
            beforeLayout.restore(elements(), config);
            beforeLayout = null;
        } else {
            HudPresets.Snapshot before = new HudPresets.Snapshot(elements(), config);
            if (!HudPresets.apply(name, elements(), config, screenWidth, screenHeight)) return;
            beforeLayout = before;
        }
        selected = "";
        syncWidgets();
    }

    private void applySetting(String key, String value) {
        HudElement e = selectedElement();
        if (!(e instanceof MapleMod)) return;
        for (Setting s : ((MapleMod) e).settings()) {
            if (!s.key().equals(key)) continue;
            ModSettings.set(config, e.id(), s, value);
            syncSettings();
            if (HudLinks.group(e, elements(), config) == 0) syncWidget(indexOf(e.id()));
            else syncWidgets();
            return;
        }
    }

    /** Dragging a resize handle asks for a size; the widget's scale option is what can provide it. */
    private boolean scale(HudElement e, float width, float height) {
        Setting scale = scaleOf(e);
        if (scale == null) return false;
        float ratio = Math.min(width / Math.max(1, e.width()), height / Math.max(1, e.height()));
        if (Float.isNaN(ratio) || Float.isInfinite(ratio) || ratio <= 0 || Math.abs(ratio - 1f) <= 0.012f) return false;
        int current = ModSettings.number(config, e.id(), ((MapleMod) e).settings(), scale.key());
        ModSettings.set(config, e.id(), scale, Integer.toString(Math.round(current * ratio)));
        return true;
    }
}
