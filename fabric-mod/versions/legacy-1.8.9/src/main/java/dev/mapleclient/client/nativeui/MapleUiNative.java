package dev.mapleclient.client.nativeui;

import dev.mapleclient.core.config.DataDir;
import dev.mapleclient.core.runtime.PackagedLibrary;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudEditorModel;
import dev.mapleclient.core.module.ModsScreenModel;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Java 8 host shim for the same versioned Maple-UI JNI contract used by modern Minecraft. */
public final class MapleUiNative {
    private static final int API_VERSION = 11;
    private static final AtomicBoolean LOAD_ATTEMPTED = new AtomicBoolean();
    private static volatile boolean loaded;
    private static volatile boolean compatible;

    private MapleUiNative() { }

    public static boolean available() {
        if (Boolean.getBoolean("maple.ui.native.disable")) return false;
        if (LOAD_ATTEMPTED.compareAndSet(false, true)) {
            try {
                String path = System.getProperty("maple.ui.native.path");
                if (path != null && !path.trim().isEmpty()) {
                    System.load(path);
                } else {
                    loadPackagedOrSystemLibrary();
                }
                loaded = true;
            } catch (LinkageError | SecurityException error) {
                System.err.println("[Maple UI] Native library unavailable on legacy adapter; Dashboard cannot be opened: " + error);
                loaded = false;
            }
        }
        if (!loaded) return false;
        try {
            int nativeVersion = nativeApiVersion();
            compatible = nativeVersion == API_VERSION;
            if (!compatible) {
                System.err.println("[Maple UI] Native API " + nativeVersion + " is incompatible with " + API_VERSION
                    + "; legacy Dashboard is unavailable.");
            }
        } catch (LinkageError error) {
            compatible = false;
            System.err.println("[Maple UI] Native JNI contract is incomplete on legacy adapter: " + error);
        }
        return compatible;
    }

    private static void loadPackagedOrSystemLibrary() {
        Path library;
        try {
            library = PackagedLibrary.extract(MapleUiNative.class,
                DataDir.configDir(RuntimeEnvironment.gameDirectory()).resolve("native"));
        } catch (IOException error) {
            throw new UnsatisfiedLinkError("Could not extract the packaged Maple-UI library: " + error);
        }
        if (library == null) System.loadLibrary("maple_ui_ffi");
        else System.load(library.toAbsolutePath().toString());
    }

    public static Session createDashboard(int width, int height, float scale, boolean inWorld,
                                          String heroTitle, String heroDescription, String primaryAction,
                                          String runtimeLabel, String account, int enabled, int total, int unread,
                                          List<String> featuredRows, List<MapleDashboardDesign.Action> actions,
                                          MapleDashboardDesign.Layout layout, MapleTheme theme,
                                          HostTextMeasurer textMeasurer) {
        if (!available()) return null;
        String[] featured = featuredRows.toArray(new String[featuredRows.size()]);
        String[] actionRows = new String[actions.size() * 2];
        int[] actionIds = new int[actions.size()];
        int[] actionIcons = new int[actions.size()];
        int[] actionEnabled = new int[actions.size()];
        for (int i = 0; i < actions.size(); i++) {
            MapleDashboardDesign.Action action = actions.get(i);
            actionRows[i * 2] = action.title();
            actionRows[i * 2 + 1] = action.description();
            actionIds[i] = action.id();
            actionIcons[i] = action.icon();
            actionEnabled[i] = action.enabled() ? 1 : 0;
        }
        long handle = nativeCreateDashboard(width, height, scale, inWorld, heroTitle, heroDescription,
            primaryAction, runtimeLabel, account, enabled, total, unread, featured, actionRows,
            actionIds, actionIcons, actionEnabled, layout.nativeGeometry(), MapleDashboardDesign.palette(theme), textMeasurer);
        return handle > 0 ? new Session(handle, width, height, scale) : null;
    }

    /** The HUD editor for the registered widgets. {@code screens} are the {@link HudEditorModel} screens this version can open. */
    public static Session createHudEditor(int width, int height, float scale, String selectedId, MapleConfig config, int screens,
                                          MapleTheme theme, HostTextMeasurer textMeasurer) {
        if (!available()) return null;
        long handle = nativeCreateHudEditor(width, height, scale, HudEditorModel.ids(), HudEditorModel.labels(),
            HudEditorModel.geometry(config, width, height), HudEditorModel.states(config), HudEditorModel.indexOf(selectedId), screens,
            MapleDashboardDesign.palette(theme), textMeasurer);
        return handle > 0 ? new Session(handle, width, height, scale) : null;
    }

    /** The Mods screen. {@link dev.mapleclient.core.module.ModsScreenModel} fills it. */
    public static Session createModsScreen(int width, int height, float scale, MapleTheme theme, HostTextMeasurer textMeasurer) {
        if (!available()) return null;
        long handle = nativeCreateModsScreen(width, height, scale, MapleDashboardDesign.palette(theme), textMeasurer);
        return handle > 0 ? new Session(handle, width, height, scale) : null;
    }

    @FunctionalInterface
    public interface HostTextMeasurer {
        float[] measure(String text, float fontSize, int weight);
    }

    public static final class Session implements HudEditorModel.Session, ModsScreenModel.Session {
        private long handle;
        private int width;
        private int height;
        private float scale;

        private Session(long handle, int width, int height, float scale) {
            this.handle = handle;
            this.width = width;
            this.height = height;
            this.scale = scale;
        }

        public void resizeIfNeeded(int nextWidth, int nextHeight, float nextScale) {
            if (handle == 0 || (width == nextWidth && height == nextHeight && Float.compare(scale, nextScale) == 0)) return;
            width = nextWidth;
            height = nextHeight;
            scale = nextScale;
            nativeResize(handle, width, height, scale);
        }

        public byte[] render(float mouseX, float mouseY) {
            if (handle == 0) return null;
            return nativeRender(handle, mouseX, mouseY);
        }

        public void frame(float deltaSeconds) {
            if (handle != 0) nativeFrame(handle, deltaSeconds);
        }

        public boolean mouse(double x, double y, int button, boolean pressed) {
            return handle != 0 && nativeMouse(handle, x, y, button, pressed);
        }

        public void pointerMoved(double x, double y) {
            if (handle != 0) nativePointerMove(handle, x, y);
        }

        public boolean scroll(double x, double y, double deltaX, double deltaY) {
            return handle != 0 && nativeScroll(handle, x, y, deltaX, deltaY);
        }

        public boolean key(int key, boolean pressed, boolean shift, boolean control, boolean alt) {
            return handle != 0 && nativeKeyWithModifiers(handle, key, pressed, shift, control, alt, false);
        }

        public boolean text(String value) {
            return handle != 0 && value != null && nativeText(handle, value);
        }

        public int pollAction() {
            return handle == 0 ? -1 : nativePollAction(handle);
        }

        /** Text selected in the focused field, or null. */
        public String selectedText() { return handle == 0 ? null : nativeSelectedText(handle); }
        public boolean cutSelection() { return handle != 0 && nativeCutSelection(handle); }

        /** 0 when the HUD editor shows no panel, 1 for the widget list, 2 for a widget's settings. */
        public int hudPopup() { return handle == 0 ? 0 : nativeHudPopup(handle); }
        @Override public String pollEvent() { return pollHudEvent(); }
        @Override public void setMods(String[] strings, int[] numbers) { if (handle != 0) nativeModsSetMods(handle, strings, numbers); }
        @Override public void setSettings(String[] strings, int[] numbers) { setHudSettings(strings, numbers); }
        @Override public void setPalette(int[] palette) { if (handle != 0) nativeModsSetPalette(handle, palette); }
        @Override public void openPage(int page) { if (handle != 0) nativeModsOpen(handle, page); }
        @Override public void setPageState(int page, String[] values) { if (handle != 0) nativeModsSetPageState(handle, page, values); }
        @Override public String pollHudEvent() { return handle == 0 ? null : nativePollHudEvent(handle); }
        @Override public void syncHudWidget(int index, float x, float y, float width, float height, int state) {
            if (handle != 0) nativeHudEditorSyncWidget(handle, index, x, y, width, height, state);
        }
        @Override public void setHudSettings(String[] rows, int[] ranges) {
            if (handle != 0) nativeHudEditorSetSettings(handle, rows, ranges);
        }

        public void close() {
            long current = handle;
            handle = 0;
            if (current != 0) nativeDestroy(current);
        }
    }

    /** The next frame of the title background, see {@link dev.mapleclient.core.ui.TitleScene}. Returns the number of quads, 0 without the library. */
    public static int sceneryFrame(float width, float height, float seconds, float pointerX, float pointerY, float[] quads) {
        return available() ? nativeSceneryFrame(width, height, seconds, pointerX, pointerY, quads) : 0;
    }

    private static native int nativeSceneryFrame(float width, float height, float seconds, float pointerX, float pointerY, float[] quads);
    private static native int nativeApiVersion();
    private static native long nativeCreateDashboard(int width, int height, float scale, boolean inWorld,
        String heroTitle, String heroDescription, String primaryAction, String runtimeLabel, String account,
        int enabled, int total, int unread, String[] featuredRows, String[] actionRows, int[] actionIds,
        int[] actionIcons, int[] actionEnabled, float[] geometry, int[] palette, HostTextMeasurer textMeasurer);
    private static native long nativeCreateModsScreen(int width, int height, float scale, int[] palette, HostTextMeasurer textMeasurer);
    private static native void nativeModsSetMods(long handle, String[] strings, int[] numbers);
    private static native void nativeModsSetPalette(long handle, int[] palette);
    private static native void nativeModsOpen(long handle, int page);
    private static native void nativeModsSetPageState(long handle, int page, String[] values);
    private static native long nativeCreateHudEditor(int width, int height, float scale, String[] widgetIds,
        String[] widgetLabels, float[] geometry, int[] states, int selected, int features, int[] palette,
        HostTextMeasurer textMeasurer);
    private static native void nativeHudEditorSyncWidget(long handle, int index, float x, float y,
        float width, float height, int state);
    private static native void nativeHudEditorSetSettings(long handle, String[] rows, int[] ranges);
    private static native String nativePollHudEvent(long handle);
    private static native int nativeHudPopup(long handle);
    private static native String nativeSelectedText(long handle);
    private static native boolean nativeCutSelection(long handle);
    private static native void nativeDestroy(long handle);
    private static native void nativeResize(long handle, int width, int height, float scale);
    private static native byte[] nativeRender(long handle, float mouseX, float mouseY);
    private static native boolean nativeMouse(long handle, double x, double y, int button, boolean pressed);
    private static native void nativePointerMove(long handle, double x, double y);
    private static native boolean nativeScroll(long handle, double x, double y, double deltaX, double deltaY);
    private static native boolean nativeText(long handle, String text);
    private static native boolean nativeKeyWithModifiers(long handle, int key, boolean pressed,
        boolean shift, boolean control, boolean alt, boolean meta);
    private static native void nativeFrame(long handle, float deltaSeconds);
    private static native int nativePollAction(long handle);
}
