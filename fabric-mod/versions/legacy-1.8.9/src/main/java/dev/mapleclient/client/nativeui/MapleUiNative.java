package dev.mapleclient.client.nativeui;

import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Java 8 host shim for the same versioned Maple-UI JNI contract used by modern Minecraft. */
public final class MapleUiNative {
    private static final int API_VERSION = 3;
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
        String resource = "/natives/" + platformDirectory() + "/" + libraryFileName();
        InputStream input = MapleUiNative.class.getResourceAsStream(resource);
        if (input == null) {
            System.loadLibrary("maple_ui_ffi");
            return;
        }
        try (InputStream source = input) {
            Path extracted = Files.createTempFile("maple-ui-legacy-", libraryFileName());
            Files.copy(source, extracted, StandardCopyOption.REPLACE_EXISTING);
            extracted.toFile().deleteOnExit();
            System.load(extracted.toAbsolutePath().toString());
        } catch (IOException error) {
            throw new UnsatisfiedLinkError("Could not extract packaged Maple-UI native library: " + error);
        }
    }

    private static String platformDirectory() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String platform = os.contains("win") ? "windows" : os.contains("mac") ? "macos" : "linux";
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if ("amd64".equals(arch) || "x86_64".equals(arch)) arch = "x86_64";
        else if ("aarch64".equals(arch) || "arm64".equals(arch)) arch = "aarch64";
        return platform + "-" + arch;
    }

    private static String libraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("win") ? "maple_ui_ffi.dll"
            : os.contains("mac") ? "libmaple_ui_ffi.dylib" : "libmaple_ui_ffi.so";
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

    @FunctionalInterface
    public interface HostTextMeasurer {
        float[] measure(String text, float fontSize, int weight);
    }

    public static final class Session {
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

        public void close() {
            long current = handle;
            handle = 0;
            if (current != 0) nativeDestroy(current);
        }
    }

    private static native int nativeApiVersion();
    private static native long nativeCreateDashboard(int width, int height, float scale, boolean inWorld,
        String heroTitle, String heroDescription, String primaryAction, String runtimeLabel, String account,
        int enabled, int total, int unread, String[] featuredRows, String[] actionRows, int[] actionIds,
        int[] actionIcons, int[] actionEnabled, float[] geometry, int[] palette, HostTextMeasurer textMeasurer);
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
