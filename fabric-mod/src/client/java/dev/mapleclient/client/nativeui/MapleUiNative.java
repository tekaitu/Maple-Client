package dev.mapleclient.client.nativeui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.hud.HudLayout;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.log.CoreLog;
import dev.mapleclient.core.ui.UiClock;
import dev.mapleclient.core.ui.UiFrame;
import dev.mapleclient.core.ui.UiType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Optional JNI bridge. Rust owns logical UI state; Minecraft owns input and drawing. */
public final class MapleUiNative {
    private static final int NATIVE_API_VERSION = 3;
    private static final AtomicBoolean LOAD_ATTEMPTED = new AtomicBoolean();
    private static volatile boolean loaded;
    private static volatile boolean apiVerified;
    private static volatile boolean apiCompatible;
    private static volatile boolean loadWarningLogged;

    record TextureSpec(Identifier id, int width, int height) { }

    /** Host callback contract passed to Rust. It contains no Minecraft types. */
    @FunctionalInterface
    public interface HostTextMeasurer {
        /** Returns measured advance and line height in logical UI units. */
        float[] measure(String text, float fontSize, int weight);
    }

    /** Host-specific content rendered at a framework-owned logical rectangle. */
    @FunctionalInterface
    public interface HostWidgetRenderer {
        void render(GuiGraphics graphics, int hostId, float x, float y, float width, float height, int flags);
    }

    private static final HostTextMeasurer HOST_TEXT_MEASURER = (text, fontSize, weight) -> {
        Font font = Minecraft.getInstance().font;
        Component value = mapleText(text, fontSize, weight);
        // Maple's three packaged typefaces are already tuned to the same 9px GUI line box.
        // Rust font sizes select the semantic face; scaling those faces again made the native
        // dashboard smaller/larger than the Java fallback and invalidated clipping measurements.
        return new float[] {font.width(value), font.lineHeight};
    };

    private MapleUiNative() { }

    public static boolean available() {
        if (Boolean.getBoolean("maple.ui.native.disable")) return false;
        if (LOAD_ATTEMPTED.compareAndSet(false, true)) loadLibrary();
        if (!loaded) return false;
        if (!apiVerified) {
            synchronized (MapleUiNative.class) {
                if (!apiVerified) {
                    try {
                        int loadedApiVersion = nativeApiVersion();
                        apiCompatible = loadedApiVersion == NATIVE_API_VERSION;
                        if (!apiCompatible) {
                            logLoadFailure("Maple UI native API version " + loadedApiVersion + " is incompatible with "
                                + NATIVE_API_VERSION + "; using the Java fallback", null);
                        }
                    } catch (LinkageError | RuntimeException error) {
                        logLoadFailure("Maple UI native library has no compatible JNI contract; using Java fallback", error);
                    } finally {
                        apiVerified = true;
                    }
                }
            }
        }
        return apiCompatible;
    }

    public static Session create(int width, int height, float scale) {
        if (!available()) return null;
        long handle = nativeCreate(width, height, scale, HOST_TEXT_MEASURER);
        return handle > 0 ? new Session(handle, width, height, scale) : null;
    }

    /** Creates the production dashboard tree from the current live Maple session snapshot. */
    public static Session createDashboard(int width, int height, float scale, boolean inWorld,
                                          String heroTitle, String heroDescription, String primaryAction,
                                          String runtimeLabel, String account,
                                          int enabled, int total, int unread,
                                          List<String> featuredRows, List<MapleDashboardDesign.Action> quickActions,
                                          float[] geometry, int[] palette) {
        if (!available()) return null;
        String[] actionRows = new String[quickActions.size() * 2];
        int[] actionIds = new int[quickActions.size()];
        int[] actionIcons = new int[quickActions.size()];
        int[] actionEnabled = new int[quickActions.size()];
        for (int i = 0; i < quickActions.size(); i++) {
            MapleDashboardDesign.Action action = quickActions.get(i);
            actionRows[i * 2] = action.title();
            actionRows[i * 2 + 1] = action.description();
            actionIds[i] = action.id();
            actionIcons[i] = action.icon();
            actionEnabled[i] = action.enabled() ? 1 : 0;
        }
        long handle = nativeCreateDashboard(width, height, scale, inWorld, heroTitle, heroDescription,
            primaryAction, runtimeLabel, account, enabled, total,
            unread, featuredRows.toArray(String[]::new), actionRows, actionIds, actionIcons,
            actionEnabled, geometry, palette, HOST_TEXT_MEASURER);
        return handle > 0 ? new Session(handle, width, height, scale) : null;
    }

    /** Creates the production HUD editor using the live registered Maple elements and current config. */
    public static Session createHudEditor(int width, int height, float scale, String selectedId, MapleConfig config) {
        if (!available()) return null;
        List<HudElement> elements = HudElementRegistry.all();
        String[] ids = new String[elements.size()];
        String[] labels = new String[elements.size()];
        float[] geometry = new float[elements.size() * 4];
        int[] states = new int[elements.size()];
        int selected = -1;
        for (int i = 0; i < elements.size(); i++) {
            HudElement element = elements.get(i);
            ids[i] = element.id();
            labels[i] = element.label();
            geometry[i * 4] = element.x(config, width);
            geometry[i * 4 + 1] = element.y(config, height);
            geometry[i * 4 + 2] = element.width();
            geometry[i * 4 + 3] = element.height();
            boolean resizable = element instanceof MapleMod mod && mod.settings().stream().anyMatch(setting -> setting.key().equals("scale") && setting.kind() == Setting.Kind.SLIDER);
            states[i] = (element.enabled(config) ? 1 : 0) | (element.removed(config) ? 2 : 0)
                | (HudLayout.isLocked(element, config) ? 4 : 0) | (resizable ? 8 : 0);
            if (element.id().equals(selectedId)) selected = i;
        }
        MapleTheme theme = Appearance.theme(config);
        long handle = nativeCreateHudEditor(width, height, scale, ids, labels, geometry, states, selected,
            MapleDashboardDesign.palette(theme), HOST_TEXT_MEASURER);
        if (handle <= 0) return null;
        Session session = new Session(handle, width, height, scale);
        session.registerTexture(1, MapleAssetTextures.mark(), 256, 256);
        return session;
    }

    static Component mapleText(String value, float fontSize, int weight) {
        Component component = switch (UiType.of(fontSize, weight)) {
            case SMALL_REGULAR -> MapleUi.smallRegular(value);
            case BODY_REGULAR -> MapleUi.bodyRegular(value);
            case SMALL -> MapleUi.small(value);
            case BODY -> MapleUi.body(value);
            case HEADING -> MapleUi.heading(value);
        };
        return weight == 2 && Look.MINECRAFT_FONT
            ? component.copy().withStyle(style -> style.withBold(true))
            : component;
    }

    private static synchronized void loadLibrary() {
        if (loaded) return;
        String explicit = System.getProperty("maple.ui.native.path");
        if (explicit != null && !explicit.isBlank()) {
            try {
                System.load(Path.of(explicit).toAbsolutePath().toString());
                loaded = true;
                return;
            } catch (LinkageError | SecurityException error) {
                logLoadFailure("Could not load Maple UI native library from maple.ui.native.path", error);
            }
        }
        String resource = "/natives/" + platformDirectory() + "/" + libraryFileName();
        try (InputStream input = MapleUiNative.class.getResourceAsStream(resource)) {
            if (input == null) {
                try {
                    System.loadLibrary("maple_ui_ffi");
                    loaded = true;
                    return;
                } catch (LinkageError | SecurityException error) {
                    logLoadFailure("Maple UI native library is not packaged; the optional Rust UI demo is unavailable", error);
                    return;
                }
            }
            Path extracted = Files.createTempFile("maple-ui-", libraryFileName());
            Files.copy(input, extracted, StandardCopyOption.REPLACE_EXISTING);
            extracted.toFile().deleteOnExit();
            System.load(extracted.toAbsolutePath().toString());
            loaded = true;
        } catch (IOException | LinkageError | SecurityException error) {
            logLoadFailure("Could not extract or load the Maple UI native library", error);
        }
    }

    private static String platformDirectory() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String platform = os.contains("win") ? "windows" : os.contains("mac") ? "macos" : "linux";
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (arch.equals("amd64") || arch.equals("x86_64")) arch = "x86_64";
        else if (arch.equals("aarch64") || arch.equals("arm64")) arch = "aarch64";
        return platform + "-" + arch;
    }

    private static String libraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("win") ? "maple_ui_ffi.dll" : os.contains("mac") ? "libmaple_ui_ffi.dylib" : "libmaple_ui_ffi.so";
    }

    private static void logLoadFailure(String message, Throwable error) {
        if (loadWarningLogged) return;
        loadWarningLogged = true;
        CoreLog.warn(message, error);
    }

    static void logBlurFailure(Throwable error) {
        logLoadFailure("Maple UI region blur failed; affected surfaces will render without blur", error);
    }

    private static native int nativeApiVersion();
    private static native long nativeCreate(int width, int height, float scale, HostTextMeasurer textMeasurer);
    private static native long nativeCreateDashboard(int width, int height, float scale, boolean inWorld,
                                                      String heroTitle, String heroDescription, String primaryAction,
                                                      String runtimeLabel, String account,
                                                      int enabled, int total, int unread,
                                                      String[] featuredRows, String[] actionRows, int[] actionIds,
                                                      int[] actionIcons, int[] actionEnabled,
                                                      float[] geometry, int[] palette,
                                                      HostTextMeasurer textMeasurer);
    private static native long nativeCreateHudEditor(int width, int height, float scale, String[] widgetIds,
        String[] widgetLabels, float[] geometry, int[] states, int selected, int[] palette,
        HostTextMeasurer textMeasurer);
    private static native void nativeHudEditorSyncWidget(long handle, int index, float x, float y,
        float width, float height, int state);
    private static native void nativeHudEditorSetSettings(long handle, String[] rows, int[] ranges);
    private static native String nativePollHudEvent(long handle);
    private static native float[] nativeComponentBounds(long handle, int componentId);
    private static native int nativeHudPopup(long handle);
    private static native void nativeDestroy(long handle);
    private static native void nativeResize(long handle, int width, int height, float scale);
    private static native byte[] nativeRender(long handle, float mouseX, float mouseY);
    private static native boolean nativeMouse(long handle, double x, double y, int button, boolean pressed);
    private static native void nativePointerMove(long handle, double x, double y);
    private static native boolean nativeScroll(long handle, double x, double y, double deltaX, double deltaY);
    private static native boolean nativeText(long handle, String text);
    private static native boolean nativeCompositionUpdate(long handle, String text, int cursor);
    private static native boolean nativeCompositionCommit(long handle, String text);
    private static native boolean nativeCompositionCancel(long handle);
    private static native boolean nativeKey(long handle, int key, boolean pressed, boolean shift);
    private static native boolean nativeKeyWithModifiers(long handle, int key, boolean pressed,
        boolean shift, boolean control, boolean alt, boolean meta);
    private static native String nativeSelectedText(long handle);
    private static native boolean nativeCutSelection(long handle);
    private static native String nativeNarration(long handle);
    private static native void nativeFrame(long handle, float deltaSeconds);
    private static native boolean nativeFocused(long handle);
    private static native float nativeScrollOffset(long handle);
    private static native int nativeActivationCount(long handle);
    private static native int nativePollAction(long handle);

    public static final class Session implements AutoCloseable {
        private long handle;
        private int width;
        private int height;
        private float scale;
        private final MapleUiBlurRenderer blurRenderer = new MapleUiBlurRenderer();
        private final UiFrame retained = new UiFrame();
        private final UiClock clock = new UiClock();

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

        public byte[] render(float mouseX, float mouseY) { return handle == 0 ? null : nativeRender(handle, mouseX, mouseY); }
        public void draw(GuiGraphics graphics, Font font, byte[] frame) {
            draw(graphics, font, frame, null);
        }
        public void draw(GuiGraphics graphics, Font font, byte[] frame, HostWidgetRenderer hostWidgets) {
            try {
                retained.update(frame);
            } catch (IllegalArgumentException malformed) {
                logLoadFailure("Maple UI returned an invalid draw buffer; skipping this frame", malformed);
                return;
            }
            blurRenderer.beginFrame();
            retained.draw(new McUiFrameHost(graphics, font, blurRenderer, textures, hostWidgets));
        }
        private final Map<Integer, TextureSpec> textures = new ConcurrentHashMap<>();
        /** Registers a host texture reference. The session stores no GPU ownership and releases the reference on close. */
        public void registerTexture(int handle, Identifier id, int width, int height) {
            if (this.handle == 0) throw new IllegalStateException("Maple UI session is closed");
            if (handle <= 0 || width <= 0 || height <= 0 || width > 8192 || height > 8192) {
                throw new IllegalArgumentException("Texture handle and dimensions must be positive and bounded");
            }
            textures.put(handle, new TextureSpec(java.util.Objects.requireNonNull(id), width, height));
        }
        public boolean mouse(double x, double y, int button, boolean pressed) { return handle != 0 && nativeMouse(handle, x, y, button, pressed); }
        public void pointerMoved(double x, double y) { if (handle != 0) nativePointerMove(handle, x, y); }
        public boolean scroll(double x, double y, double deltaX, double deltaY) { return handle != 0 && nativeScroll(handle, x, y, deltaX, deltaY); }
        public boolean text(String value) { return handle != 0 && nativeText(handle, value); }
        /** Host IME preedit hook. Minecraft 1.21.11 exposes committed characters but no preedit callback. */
        public boolean compositionUpdate(String value, int cursor) {
            return handle != 0 && nativeCompositionUpdate(handle, value, cursor);
        }
        public boolean compositionCommit(String value) { return handle != 0 && nativeCompositionCommit(handle, value); }
        public boolean compositionCancel() { return handle != 0 && nativeCompositionCancel(handle); }
        public boolean key(int key, boolean pressed, boolean shift) { return handle != 0 && nativeKey(handle, key, pressed, shift); }
        public boolean key(net.minecraft.client.input.KeyEvent event, boolean pressed) {
            if (handle == 0) return false;
            int modifiers = event.modifiers();
            boolean shift = (modifiers & dev.mapleclient.core.input.Keys.MOD_SHIFT) != 0;
            boolean control = (modifiers & dev.mapleclient.core.input.Keys.MOD_CONTROL) != 0;
            boolean alt = (modifiers & dev.mapleclient.core.input.Keys.MOD_ALT) != 0;
            boolean meta = (modifiers & dev.mapleclient.core.input.Keys.MOD_SUPER) != 0;
            if (pressed && (control || meta)) {
                if (event.key() == 67 || event.key() == 88) {
                    String selection = nativeSelectedText(handle);
                    if (selection != null) {
                        Minecraft.getInstance().keyboardHandler.setClipboard(selection);
                        if (event.key() == 88) nativeCutSelection(handle);
                        return true;
                    }
                } else if (event.key() == 86) {
                    return nativeText(handle, Minecraft.getInstance().keyboardHandler.getClipboard());
                }
            }
            return nativeKeyWithModifiers(handle, event.key(), pressed, shift, control, alt, meta);
        }
        /** Advances UI animation by the real time since the previous call. Minecraft's own screen delta is in ticks. */
        public void frame() { if (handle != 0) nativeFrame(handle, clock.step(System.nanoTime())); }
        public boolean focused() { return handle != 0 && nativeFocused(handle); }
        public float scrollOffset() { return handle == 0 ? 0.0f : nativeScrollOffset(handle); }
        public int activationCount() { return handle == 0 ? 0 : nativeActivationCount(handle); }
        public int pollAction() { return handle == 0 ? -1 : nativePollAction(handle); }
        public String pollHudEvent() { return handle == 0 ? null : nativePollHudEvent(handle); }
        public float[] componentBounds(int componentId) { return handle == 0 ? null : nativeComponentBounds(handle, componentId); }
        public int hudPopup() { return handle == 0 ? 0 : nativeHudPopup(handle); }
        public void syncHudWidget(int index, float x, float y, float widgetWidth, float widgetHeight, int state) {
            if (handle != 0) nativeHudEditorSyncWidget(handle, index, x, y, widgetWidth, widgetHeight, state);
        }
        public void setHudSettings(String[] rows, int[] ranges) {
            if (handle != 0) nativeHudEditorSetSettings(handle, rows, ranges);
        }
        public String narration() { return handle == 0 ? "" : nativeNarration(handle); }
        public String selectedText() { return handle == 0 ? null : nativeSelectedText(handle); }
        public boolean cutSelection() { return handle != 0 && nativeCutSelection(handle); }

        @Override public void close() {
            long previous = handle;
            handle = 0;
            textures.clear();
            if (previous != 0 && loaded) nativeDestroy(previous);
            blurRenderer.close();
        }
    }
}
