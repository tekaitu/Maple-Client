package dev.mapleclient.client.nativeui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.cosmetics.CosmeticModel;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.hud.HudEditorModel;
import dev.mapleclient.core.log.CoreLog;
import dev.mapleclient.core.module.ModsScreenModel;
import dev.mapleclient.core.ui.UiClock;
import dev.mapleclient.core.config.DataDir;
import dev.mapleclient.core.runtime.PackagedLibrary;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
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

import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;

/** Optional JNI bridge. Rust owns logical UI state; Minecraft owns input and drawing. */
public final class MapleUiNative {
    private static final int NATIVE_API_VERSION = 14;
    /** Null until someone asks. */
    private static volatile Boolean usable;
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

    /** Whether the library can be used. The first caller loads it; others wait for that, on whichever thread they are. */
    public static boolean available() {
        if (Boolean.getBoolean("maple.ui.native.disable")) return false;
        Boolean known = usable;
        return known != null ? known : load();
    }

    private static synchronized boolean load() {
        if (usable == null) usable = loadLibrary() && compatible();
        return usable;
    }

    private static boolean compatible() {
        try {
            int loadedApiVersion = nativeApiVersion();
            if (loadedApiVersion == NATIVE_API_VERSION) return true;
            logLoadFailure("Maple UI native API version " + loadedApiVersion + " is incompatible with "
                + NATIVE_API_VERSION + "; using the Java fallback", null);
        } catch (LinkageError | RuntimeException error) {
            logLoadFailure("Maple UI native library has no compatible JNI contract; using Java fallback", error);
        }
        return false;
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
        MapleTheme theme = Appearance.theme(config);
        long handle = nativeCreateHudEditor(width, height, scale, HudEditorModel.ids(), HudEditorModel.labels(),
            HudEditorModel.geometry(config, width, height), HudEditorModel.states(config), HudEditorModel.indexOf(selectedId), HudEditorModel.ALL_SCREENS,
            MapleDashboardDesign.palette(theme), HOST_TEXT_MEASURER);
        return handle > 0 ? withLeaf(new Session(handle, width, height, scale)) : null;
    }

    /** Maple-UI asks for the leaf by this number. */
    private static Session withLeaf(Session session) {
        session.registerTexture(1, MapleAssetTextures.mark(), 512, 512);
        return session;
    }

    /** The Mods screen. {@link ModsScreenModel} fills it. */
    public static Session createModsScreen(int width, int height, float scale, MapleTheme theme) {
        if (!available()) return null;
        long handle = nativeCreateModsScreen(width, height, scale, MapleDashboardDesign.palette(theme), HOST_TEXT_MEASURER);
        return handle > 0 ? withLeaf(new Session(handle, width, height, scale)) : null;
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

    private static boolean loadLibrary() {
        String explicit = System.getProperty("maple.ui.native.path");
        if (explicit != null && !explicit.isBlank()) {
            try {
                System.load(Path.of(explicit).toAbsolutePath().toString());
                return true;
            } catch (LinkageError | SecurityException error) {
                logLoadFailure("Could not load Maple UI native library from maple.ui.native.path", error);
            }
        }
        try {
            Path library = PackagedLibrary.extract(MapleUiNative.class,
                DataDir.configDir(RuntimeEnvironment.gameDirectory()).resolve("native"));
            if (library == null) System.loadLibrary("maple_ui_ffi");
            else System.load(library.toAbsolutePath().toString());
            return true;
        } catch (IOException | LinkageError | SecurityException error) {
            logLoadFailure("Maple UI native library is missing or could not be loaded; using the Java screens", error);
            return false;
        }
    }

    private static void logLoadFailure(String message, Throwable error) {
        if (loadWarningLogged) return;
        loadWarningLogged = true;
        CoreLog.warn(message, error);
    }

    static void logBlurFailure(Throwable error) {
        logLoadFailure("Maple UI region blur failed; affected surfaces will render without blur", error);
    }

    /**
     * Puts a PNG file on the clipboard, which this game's Java can't do for pictures. Takes a moment: call it away from the game's
     * thread.
     *
     * @throws IOException when it is not there or the system refuses it
     */
    public static void copyPicture(Path file) throws IOException {
        if (!available()) throw new IOException("the Maple-UI library is not loaded");
        String problem = nativeCopyPicture(file.toAbsolutePath().toString());
        if (problem != null) throw new IOException(problem);
    }

    /** Package metadata validated by Maple-UI and paired with the rendered geometry. */
    public record RuntimeAttachment(String packageVersion, String cosmeticId, String anchor,
                                    float[] pivot, float[] position, float[] rotationDegrees, float[] scale,
                                    String layer, boolean firstPerson, boolean thirdPerson, boolean multiplayer,
                                    String armorPolicy, int priority, String behavior) { }

    /** The shape of a cosmetic and its picture, which the receiver has to close. */
    public record LoadedCosmetic(CosmeticModel model, NativeImage picture, RuntimeAttachment attachment,
                                 JsonObject preserved) {
        public LoadedCosmetic(CosmeticModel model, NativeImage picture) { this(model, picture, null, null); }
        public LoadedCosmetic(CosmeticModel model, NativeImage picture, RuntimeAttachment attachment) {
            this(model, picture, attachment, null);
        }
    }

    /**
     * Reads the files of a cosmetic. Takes up to some tens of milliseconds: call it away from the game's thread.
     *
     * @param model   a Blockbench file, or null for a cape in Minecraft's own shape
     * @param picture a PNG file, or null for the one inside the model
     * @throws IllegalArgumentException when something is wrong with the files
     * @throws IOException              when the library is not there
     */
    public static LoadedCosmetic loadCosmetic(byte[] model, byte[] picture, String kind) throws IOException {
        if (!available()) throw new IOException("the Maple-UI library is not loaded");
        long id = nativeLoadCosmetic(model, picture, kind == null ? "" : kind);
        if (id == 0) throw new IOException("the cosmetic could not be handed over");
        try {
            CosmeticModel shape = CosmeticModel.of(nativeCosmeticLayout(id), nativeCosmeticCorners(id));
            NativeImage image = new NativeImage(shape.width(), shape.height(), false);
            if (!nativeCosmeticPixels(id, MemoryUtil.memByteBuffer(image.getPointer(), shape.width() * shape.height() * 4))) {
                image.close();
                throw new IOException("the picture could not be handed over");
            }
            return new LoadedCosmetic(shape, image);
        } finally {
            nativeFreeCosmetic(id);
        }
    }

    /** Reads a published Maple runtime model and its PNG atlas; raw Blockbench data is not accepted. */
    public static LoadedCosmetic loadRuntimeCosmetic(byte[] model, byte[] picture) throws IOException {
        if (!available()) throw new IOException("the Maple-UI library is not loaded");
        long id = nativeLoadRuntimeCosmetic(model, picture);
        if (id == 0) throw new IOException("the runtime cosmetic could not be handed over");
        try {
            CosmeticModel shape = CosmeticModel.of(nativeCosmeticLayout(id), nativeCosmeticCorners(id));
            NativeImage image = new NativeImage(shape.width(), shape.height(), false);
            if (!nativeCosmeticPixels(id, MemoryUtil.memByteBuffer(image.getPointer(), shape.width() * shape.height() * 4))) {
                image.close();
                throw new IOException("the runtime texture could not be handed over");
            }
            return new LoadedCosmetic(shape, image);
        } finally {
            nativeFreeCosmetic(id);
        }
    }

    /** Passes the complete published package and its verified model/atlas through Maple-UI FFI. */
    public static LoadedCosmetic loadRuntimePackage(byte[] packageJson, byte[] model, byte[] picture) throws IOException {
        if (!available()) throw new IOException("the Maple-UI library is not loaded");
        long id = nativeLoadRuntimePackage(packageJson, model, picture);
        if (id == 0) throw new IOException("the runtime package could not be handed over");
        try {
            CosmeticModel shape = CosmeticModel.of(nativeCosmeticLayout(id), nativeCosmeticCorners(id));
            NativeImage image = new NativeImage(shape.width(), shape.height(), false);
            if (!nativeCosmeticPixels(id, MemoryUtil.memByteBuffer(image.getPointer(), shape.width() * shape.height() * 4))) {
                image.close();
                throw new IOException("the runtime package texture could not be handed over");
            }
            String metadata = nativeCosmeticRuntimeMetadata(id);
            if (metadata == null || metadata.isBlank()) {
                image.close();
                throw new IOException("Maple-UI did not return validated runtime attachment metadata");
            }
            return new LoadedCosmetic(shape, image, parseRuntimeAttachment(metadata), parsePreservedMetadata(metadata));
        } finally {
            nativeFreeCosmetic(id);
        }
    }

    private static RuntimeAttachment parseRuntimeAttachment(String json) throws IOException {
        try {
            JsonObject value = JsonParser.parseString(json).getAsJsonObject();
            return new RuntimeAttachment(
                value.get("packageVersion").getAsString(), value.get("cosmeticId").getAsString(),
                value.get("anchor").getAsString(), vector(value.getAsJsonArray("pivot")),
                vector(value.getAsJsonArray("position")), vector(value.getAsJsonArray("rotationDegrees")),
                vector(value.getAsJsonArray("scale")), value.get("layer").getAsString(),
                value.get("firstPerson").getAsBoolean(), value.get("thirdPerson").getAsBoolean(),
                value.get("multiplayer").getAsBoolean(), value.get("armorPolicy").getAsString(),
                value.get("priority").getAsInt(), value.get("behavior").getAsString()
            );
        } catch (RuntimeException error) {
            throw new IOException("Maple-UI returned malformed runtime attachment metadata", error);
        }
    }

    private static JsonObject parsePreservedMetadata(String json) throws IOException {
        try {
            JsonObject value = JsonParser.parseString(json).getAsJsonObject();
            JsonElement preserved = value.get("preserved");
            if (preserved == null || !preserved.isJsonObject()) {
                throw new IOException("Maple-UI did not retain runtime hierarchy metadata");
            }
            return JsonParser.parseString(preserved.getAsJsonObject().toString()).getAsJsonObject();
        } catch (RuntimeException error) {
            throw new IOException("Maple-UI returned malformed preserved runtime metadata", error);
        }
    }

    private static float[] vector(JsonArray values) throws IOException {
        if (values == null || values.size() != 3) throw new IOException("Maple-UI returned an invalid runtime vector");
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            JsonElement item = values.get(i);
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isNumber()) throw new IOException("Maple-UI returned a non-numeric runtime vector");
            out[i] = item.getAsFloat();
            if (!Float.isFinite(out[i])) throw new IOException("Maple-UI returned a non-finite runtime vector");
        }
        return out;
    }

    /** The next frame of the title background, see {@link dev.mapleclient.core.ui.TitleScene}. Returns the number of quads, 0 without the library. */
    public static int sceneryFrame(float width, float height, float seconds, float pointerX, float pointerY, float[] quads) {
        return available() ? nativeSceneryFrame(width, height, seconds, pointerX, pointerY, quads) : 0;
    }

    private static native long nativeLoadCosmetic(byte[] model, byte[] picture, String kind);
    private static native long nativeLoadRuntimeCosmetic(byte[] model, byte[] picture);
    private static native long nativeLoadRuntimePackage(byte[] packageJson, byte[] model, byte[] picture);
    private static native int[] nativeCosmeticLayout(long cosmetic);
    private static native float[] nativeCosmeticCorners(long cosmetic);
    private static native String nativeCosmeticRuntimeMetadata(long cosmetic);
    private static native boolean nativeCosmeticPixels(long cosmetic, ByteBuffer out);
    private static native void nativeFreeCosmetic(long cosmetic);
    private static native int nativeSceneryFrame(float width, float height, float seconds, float pointerX, float pointerY, float[] quads);
    private static native String nativeCopyPicture(String path);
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
        String[] widgetLabels, float[] geometry, int[] states, int selected, int features, int[] palette,
        HostTextMeasurer textMeasurer);
    private static native long nativeCreateModsScreen(int width, int height, float scale, int[] palette, HostTextMeasurer textMeasurer);
    private static native void nativeModsSetMods(long handle, String[] strings, int[] numbers);
    private static native void nativeModsSetPalette(long handle, int[] palette);
    private static native void nativeModsOpen(long handle, int page);
    private static native void nativeModsSetPageState(long handle, int page, String[] values);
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

    public static final class Session implements AutoCloseable, HudEditorModel.Session, ModsScreenModel.Session {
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
        @Override public String pollHudEvent() { return handle == 0 ? null : nativePollHudEvent(handle); }
        public float[] componentBounds(int componentId) { return handle == 0 ? null : nativeComponentBounds(handle, componentId); }
        public int hudPopup() { return handle == 0 ? 0 : nativeHudPopup(handle); }
        @Override public void syncHudWidget(int index, float x, float y, float widgetWidth, float widgetHeight, int state) {
            if (handle != 0) nativeHudEditorSyncWidget(handle, index, x, y, widgetWidth, widgetHeight, state);
        }
        @Override public void setHudSettings(String[] rows, int[] ranges) {
            if (handle != 0) nativeHudEditorSetSettings(handle, rows, ranges);
        }
        @Override public String pollEvent() { return pollHudEvent(); }
        @Override public void setMods(String[] strings, int[] numbers) { if (handle != 0) nativeModsSetMods(handle, strings, numbers); }
        @Override public void setSettings(String[] strings, int[] numbers) { setHudSettings(strings, numbers); }
        @Override public void setPalette(int[] palette) { if (handle != 0) nativeModsSetPalette(handle, palette); }
        @Override public void openPage(int page) { if (handle != 0) nativeModsOpen(handle, page); }
        @Override public void setPageState(int page, String[] values) { if (handle != 0) nativeModsSetPageState(handle, page, values); }
        public String narration() { return handle == 0 ? "" : nativeNarration(handle); }
        public String selectedText() { return handle == 0 ? null : nativeSelectedText(handle); }
        public boolean cutSelection() { return handle != 0 && nativeCutSelection(handle); }

        @Override public void close() {
            long previous = handle;
            handle = 0;
            textures.clear();
            if (previous != 0) nativeDestroy(previous);
            blurRenderer.close();
        }
    }
}
