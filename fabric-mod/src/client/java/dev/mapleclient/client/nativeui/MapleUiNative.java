package dev.mapleclient.client.nativeui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.ui.Gfx;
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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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

    private record TextureSpec(Identifier id, int width, int height) { }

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

    /** Paints the versioned primitive buffer using Minecraft's current GUI pipeline. */
    public static void draw(GuiGraphics graphics, Font font, byte[] frame) {
        draw(graphics, font, frame, null, Map.of(), null);
    }

    private static void draw(GuiGraphics graphics, Font font, byte[] frame, MapleUiBlurRenderer blurRenderer,
                             Map<Integer, TextureSpec> textures, HostWidgetRenderer hostWidgets) {
        if (frame == null || frame.length < Integer.BYTES) return;
        ByteBuffer buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        int count = buffer.getInt();
        if (count < 0 || count > 4096) return;
        int clips = 0;
        try {
            for (int index = 0; index < count; index++) {
                int kind = Byte.toUnsignedInt(buffer.get());
                switch (kind) {
                    case 1 -> {
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        float radius = buffer.getFloat();
                        int fill = buffer.getInt();
                        int border = buffer.getInt();
                        Gfx.fillRound(graphics, x, y, width, height, radius, fill);
                        if (border != 0) Gfx.strokeRound(graphics, x, y, width, height, radius, 0.5f, border);
                    }
                    case 2 -> {
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        int color = buffer.getInt();
                        int align = Byte.toUnsignedInt(buffer.get());
                        int size = Byte.toUnsignedInt(buffer.get());
                        int length = buffer.getInt();
                        if (length < 0 || length > buffer.remaining() || align > 2 || size > 2) {
                            throw new IllegalArgumentException("Invalid Maple UI text command");
                        }
                        byte[] bytes = new byte[length];
                        buffer.get(bytes);
                        String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                        Component component = switch (size) {
                            case 0 -> MapleUi.small(text);
                            case 1 -> MapleUi.body(text);
                            default -> MapleUi.heading(text);
                        };
                        // GUI logical units are already scaled by Minecraft. Keep text rasterization native to Minecraft.
                        int tx = Math.round(x);
                        int ty = Math.round(y);
                        if (align == 1) graphics.drawCenteredString(font, component, tx, ty, color);
                        else graphics.drawString(font, component, align == 2 ? tx - font.width(component) : tx, ty, color, false);
                    }
                    case 3 -> {
                        int x = Math.round(buffer.getFloat());
                        int y = Math.round(buffer.getFloat());
                        int width = Math.max(0, Math.round(buffer.getFloat()));
                        int height = Math.max(0, Math.round(buffer.getFloat()));
                        graphics.enableScissor(x, y, x + width, y + height);
                        clips++;
                    }
                    case 4 -> {
                        if (clips > 0) {
                            graphics.disableScissor();
                            clips--;
                        }
                    }
                    case 5 -> {
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        int color = buffer.getInt();
                        float fontSize = buffer.getFloat();
                        float lineHeight = buffer.getFloat();
                        int align = Byte.toUnsignedInt(buffer.get());
                        int weight = Byte.toUnsignedInt(buffer.get());
                        int length = buffer.getInt();
                        if (length < 0 || length > buffer.remaining() || !Float.isFinite(fontSize) || fontSize < 4 || fontSize > 64 || !Float.isFinite(lineHeight) || align > 2 || weight > 2) {
                            throw new IllegalArgumentException("Invalid Maple UI styled text command");
                        }
                        byte[] bytes = new byte[length];
                        buffer.get(bytes);
                        String value = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                        Component component = mapleText(value, fontSize, weight);
                        int textWidth = font.width(component);
                        float left = align == 1 ? x - textWidth * 0.5f : align == 2 ? x - textWidth : x;
                        int ty = Math.round(y) + (fontSize <= 10.0f ? MapleUi.NUDGE : 0);
                        graphics.drawString(font, component, Math.round(left), ty, color, false);
                        if (weight == 1 && Look.MINECRAFT_FONT) graphics.drawString(font, component, Math.round(left) + 1, ty, color, false);
                    }
                    case 6 -> {
                        int glyph = buffer.getInt();
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        int color = buffer.getInt();
                        if (glyph < 0 || glyph > 63 || !Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0) {
                            throw new IllegalArgumentException("Invalid Maple UI icon command");
                        }
                        dev.mapleclient.client.ui.Glyphs.draw(graphics, glyph, Math.round(x), Math.round(y),
                            Math.max(1, Math.round(Math.min(width, height))), color);
                    }
                    case 7 -> {
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        float radius = buffer.getFloat();
                        float spread = buffer.getFloat();
                        int color = buffer.getInt();
                        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
                            || !Float.isFinite(radius) || !Float.isFinite(spread) || width <= 0 || height <= 0
                            || radius < 0 || spread <= 0 || spread > 64) {
                            throw new IllegalArgumentException("Invalid Maple UI shadow command");
                        }
                        Gfx.shadow(graphics, x, y, width, height, radius, spread, color);
                    }
                    case 8 -> {
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        int start = buffer.getInt();
                        int end = buffer.getInt();
                        int axis = Byte.toUnsignedInt(buffer.get());
                        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
                            || width <= 0 || height <= 0 || axis > 1) {
                            throw new IllegalArgumentException("Invalid Maple UI gradient command");
                        }
                        if (axis == 0) Gfx.horizontalGradient(graphics, x, y, width, height, start, end);
                        else graphics.fillGradient(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height), start, end);
                    }
                    case 9 -> {
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        float radius = buffer.getFloat();
                        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
                            || !Float.isFinite(radius) || width <= 0 || height <= 0 || radius < 0.5f || radius > 32.0f) {
                            throw new IllegalArgumentException("Invalid Maple UI backdrop blur command");
                        }
                        if (blurRenderer != null) blurRenderer.draw(graphics, x, y, width, height, radius);
                    }
                    case 10 -> {
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        int axis = Byte.toUnsignedInt(buffer.get());
                        int stops = Byte.toUnsignedInt(buffer.get());
                        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(width) || !Float.isFinite(height)
                            || width <= 0 || height <= 0 || axis > 1 || stops < 2 || stops > 8
                            || buffer.remaining() < stops * (Float.BYTES + Integer.BYTES)) {
                            throw new IllegalArgumentException("Invalid Maple UI multi-stop gradient command");
                        }
                        float previous = -1.0f;
                        float[] positions = new float[stops];
                        int[] colors = new int[stops];
                        for (int stop = 0; stop < stops; stop++) {
                            positions[stop] = buffer.getFloat();
                            colors[stop] = buffer.getInt();
                            if (!Float.isFinite(positions[stop]) || positions[stop] < previous || positions[stop] < 0 || positions[stop] > 1) {
                                throw new IllegalArgumentException("Invalid Maple UI gradient stop");
                            }
                            previous = positions[stop];
                        }
                        for (int stop = 0; stop < stops - 1; stop++) {
                            float from = positions[stop], to = positions[stop + 1];
                            if (to <= from) continue;
                            if (axis == 0) {
                                float left = x + width * from, right = x + width * to;
                                Gfx.horizontalGradient(graphics, left, y, right - left, height, colors[stop], colors[stop + 1]);
                            } else {
                                graphics.fillGradient(Math.round(x), Math.round(y + height * from),
                                    Math.round(x + width), Math.round(y + height * to), colors[stop], colors[stop + 1]);
                            }
                        }
                    }
                    case 11 -> {
                        if (buffer.remaining() < Integer.BYTES * 6) {
                            throw new IllegalArgumentException("Truncated Maple UI texture command");
                        }
                        int handle = buffer.getInt();
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        int tint = buffer.getInt();
                        if (handle <= 0 || !Float.isFinite(x) || !Float.isFinite(y)
                            || !Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0) {
                            throw new IllegalArgumentException("Invalid Maple UI texture command");
                        }
                        TextureSpec texture = textures.get(handle);
                        if (texture != null) {
                            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, texture.id(),
                                Math.round(x), Math.round(y), 0.0f, 0.0f, Math.round(width), Math.round(height),
                                texture.width(), texture.height(), texture.width(), texture.height(), tint);
                        }
                    }
                    case 12 -> {
                        if (buffer.remaining() < Integer.BYTES * 6) {
                            throw new IllegalArgumentException("Truncated Maple UI host widget command");
                        }
                        int hostId = buffer.getInt();
                        float x = buffer.getFloat();
                        float y = buffer.getFloat();
                        float width = buffer.getFloat();
                        float height = buffer.getFloat();
                        int flags = buffer.getInt();
                        if (hostId < 0 || !Float.isFinite(x) || !Float.isFinite(y)
                            || !Float.isFinite(width) || !Float.isFinite(height)
                            || width <= 0 || height <= 0) {
                            throw new IllegalArgumentException("Invalid Maple UI host widget command");
                        }
                        if (hostWidgets != null) hostWidgets.render(graphics, hostId, x, y, width, height, flags);
                    }
                    default -> throw new IllegalArgumentException("Unknown Maple UI draw command " + kind);
                }
            }
        } catch (RuntimeException error) {
            logLoadFailure("Maple UI returned an invalid draw buffer; skipping this frame", error);
        } finally {
            while (clips-- > 0) graphics.disableScissor();
        }
    }

    private static Component mapleText(String value, float fontSize, int weight) {
        if (weight == 0) return fontSize < 8.0f ? MapleUi.smallRegular(value) : MapleUi.bodyRegular(value);
        Component component = fontSize < 8.0f ? MapleUi.small(value)
            : fontSize > 10.0f ? MapleUi.heading(value) : MapleUi.body(value);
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
            blurRenderer.beginFrame();
            MapleUiNative.draw(graphics, font, frame, blurRenderer, textures, null);
        }
        public void draw(GuiGraphics graphics, Font font, byte[] frame, HostWidgetRenderer hostWidgets) {
            blurRenderer.beginFrame();
            MapleUiNative.draw(graphics, font, frame, blurRenderer, textures, hostWidgets);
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
        public void frame(float deltaSeconds) { if (handle != 0) nativeFrame(handle, deltaSeconds); }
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
