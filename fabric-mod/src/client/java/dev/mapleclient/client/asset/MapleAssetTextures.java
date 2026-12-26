package dev.mapleclient.client.asset;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.core.asset.AssetDensity;
import dev.mapleclient.core.identity.MapleRank;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** Verified external art and decoded server icons, registered with the texture manager on the render thread. */
public final class MapleAssetTextures {
    private static final String NS = "maple_core";
    private static final int MAX_SERVER_ICONS = 64;
    private static final int MAX_SERVER_ICON_BYTES = 64 * 1024;
    private static final int[] ICON_DENSITIES = {1, 2, 4};
    private static final Map<String, String> FALLBACKS = Map.ofEntries(
        Map.entry("maple-mark", "external/icons/maple-mark.png"),
        Map.entry("maple-icons", "external/icons/ui-symbols.png"),
        Map.entry("maple-icons-2x", "external/icons/ui-symbols-2x.png"),
        Map.entry("maple-icons-4x", "external/icons/ui-symbols-4x.png"),
        Map.entry("main-menu-ambient", "external/backgrounds/main-menu-ambient.png"),
        Map.entry("dashboard-ambient", "external/backgrounds/dashboard-ambient.png"),
        Map.entry("glass-panel-frame", "external/textures/glass-panel-frame.png"),
        Map.entry("button-states", "external/textures/button-states.png"),
        Map.entry("loading-ring", "external/animations/loading-ring.png"),
        Map.entry("empty-library", "external/illustrations/empty-library.png"),
        Map.entry("featured-card", "external/illustrations/featured-card.png"),
        Map.entry("empty-servers", "external/illustrations/empty-servers.png"),
        Map.entry("empty-social", "external/illustrations/empty-social.png")
    );
    private static final Map<String, Identifier> TEXTURES = new LinkedHashMap<>();
    private static final Map<String, Identifier> SERVER_ICONS = new LinkedHashMap<>(32, 0.75f, true);
    private static final java.util.Set<String> UNAVAILABLE_ICON_VARIANTS = new java.util.HashSet<>();
    private static volatile AssetManager currentAssets;
    private static String activeIconVariant;
    private static String activeGlyphVariant;
    private static String unavailableGlyphVariant;
    private static int cachedGlyphDensity = -1;
    private static int resolvedGlyphDensity = 1;
    private static boolean lifecycleRegistered;
    private MapleAssetTextures() { }

    /** Registers cleanup with Minecraft's resource manager, without depending on Fabric API. */
    public static void registerLifecycle() {
        if (lifecycleRegistered) return;
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        if (!client.isSameThread()) {
            client.execute(MapleAssetTextures::registerLifecycle);
            return;
        }
        ResourceManager resourceManager = client.getResourceManager();
        if (!(resourceManager instanceof ReloadableResourceManager reloadable)) {
            LoggerFactory.getLogger("Maple Assets").warn("Minecraft resource manager does not support reload listeners; dynamic Maple assets will use bundled resources.");
            return;
        }
        lifecycleRegistered = true;
        ResourceManagerReloadListener listener = manager -> {
            releaseAll(client);
            dev.mapleclient.client.render.CornerTextures.clearAll(client);
            AssetManager assets = currentAssets;
            if (assets != null) load(assets);
        };
        reloadable.registerReloadListener(listener);
    }

    public static void load(AssetManager assets) {
        currentAssets = assets;
        registerLifecycle();
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        if (!client.isSameThread()) { client.execute(() -> load(assets)); return; }
        for (var entry : FALLBACKS.entrySet()) {
            if (isDensityIcon(entry.getKey())) continue;
            if (TEXTURES.containsKey(entry.getKey())) continue;
            var path = assets == null ? null : assets.installed(entry.getKey());
            if (path == null) continue;
            try (InputStream input = Files.newInputStream(path)) {
                NativeImage image = NativeImage.read(input);
                if (image.getWidth() > 4096 || image.getHeight() > 4096) {
                    image.close();
                    throw new IllegalArgumentException("Maple visual asset exceeds 4096 x 4096 pixels");
                }
                Identifier id = Identifier.fromNamespaceAndPath(NS, "dynamic-assets/" + entry.getKey());
                client.getTextureManager().register(id, new DynamicTexture(() -> "Maple " + entry.getKey(), image));
                TEXTURES.put(entry.getKey(), id);
            } catch (Exception e) {
                LoggerFactory.getLogger("Maple Assets").warn("Could not register Maple visual asset {}; bundled fallback will be used.", entry.getKey(), e);
            }
        }
    }

    public static Identifier fallbackId(String assetId) {
        String fallback = FALLBACKS.get(assetId);
        if (fallback != null) return Identifier.fromNamespaceAndPath(NS, fallback);
        return Identifier.fromNamespaceAndPath(NS, "textures/gui/maple-mark.png");
    }

    public static Identifier texture(String assetId) {
        Identifier dynamic = TEXTURES.get(assetId);
        if (dynamic != null) return dynamic;
        return fallbackId(assetId);
    }

    /** Selects the smallest bundled/downloaded icon atlas that covers the current framebuffer density. */
    public static int iconDensity() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getWindow() == null) return 1;
        var window = client.getWindow();
        double ratio = AssetDensity.pixelRatio(window.getScreenWidth(), window.getScreenHeight(),
            window.getGuiScaledWidth(), window.getGuiScaledHeight());
        return AssetDensity.choose(ratio, ICON_DENSITIES);
    }

    private static boolean isDensityIcon(String assetId) {
        return "maple-icons".equals(assetId) || "maple-icons-2x".equals(assetId) || "maple-icons-4x".equals(assetId);
    }

    private static String iconVariant(int density) {
        return density >= 4 ? "maple-icons-4x" : density >= 2 ? "maple-icons-2x" : "maple-icons";
    }

    /** Loads only the selected optional atlas into GPU memory; changing GUI density releases the previous dynamic variant. */
    private static Identifier iconTexture(int density) {
        String key = iconVariant(density);
        if (!key.equals(activeIconVariant)) {
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.isSameThread() && activeIconVariant != null) {
                Identifier previous = TEXTURES.remove(activeIconVariant);
                if (previous != null) client.getTextureManager().release(previous);
            }
            activeIconVariant = key;
        }
        Identifier dynamic = TEXTURES.get(key);
        if (dynamic != null) return dynamic;
        if (UNAVAILABLE_ICON_VARIANTS.contains(key)) return fallbackId(key);

        AssetManager assets = currentAssets;
        Minecraft client = Minecraft.getInstance();
        if (assets == null || client == null || !client.isSameThread()) return fallbackId(key);
        var installed = assets.installed(key);
        if (installed == null) {
            if (assets.snapshot().finished()) UNAVAILABLE_ICON_VARIANTS.add(key);
            return fallbackId(key);
        }
        try (InputStream input = Files.newInputStream(installed)) {
            NativeImage image = NativeImage.read(input);
            if (image.getWidth() > 4096 || image.getHeight() > 4096) {
                image.close();
                throw new IllegalArgumentException("Maple icon atlas exceeds 4096 x 4096 pixels");
            }
            Identifier id = Identifier.fromNamespaceAndPath(NS, "dynamic-assets/" + key);
            client.getTextureManager().register(id, new DynamicTexture(() -> "Maple " + key, image));
            TEXTURES.put(key, id);
            return id;
        } catch (Exception e) {
            UNAVAILABLE_ICON_VARIANTS.add(key);
            LoggerFactory.getLogger("Maple Assets").warn("Could not register Maple icon density variant {}; bundled fallback will be used.", key, e);
            return fallbackId(key);
        }
    }

    /** Computes a bounded, safe cache key for a server favicon (unit-testable without OpenGL). */
    public static String serverIconKey(String address, byte[] iconBytes) {
        if (address == null || iconBytes == null || iconBytes.length == 0) return null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(address.getBytes(StandardCharsets.UTF_8));
            md.update((byte) 0);
            md.update(iconBytes);
            String digest = HexFormat.of().formatHex(md.digest());
            return "server-icons/" + digest.substring(0, 24);
        } catch (Exception e) {
            return null;
        }
    }

    /** Registers or fetches a decoded PNG favicon from Minecraft's {@code servers.dat}, or returns null safely on invalid data. */
    public static Identifier serverIcon(String address, byte[] iconBytes) {
        String key = serverIconKey(address, iconBytes);
        if (key == null || iconBytes.length > MAX_SERVER_ICON_BYTES) return null;
        Identifier cached = SERVER_ICONS.get(key);
        if (cached != null) return cached;
        Minecraft client = Minecraft.getInstance();
        if (client == null || !client.isSameThread()) return null;
        try (NativeImage image = NativeImage.read(new ByteArrayInputStream(iconBytes))) {
            if (image.getWidth() != 64 || image.getHeight() != 64) return null;
            NativeImage copy = new NativeImage(image.getWidth(), image.getHeight(), false);
            copy.copyFrom(image);
            Identifier id = Identifier.fromNamespaceAndPath(NS, key);
            client.getTextureManager().register(id, new DynamicTexture(() -> "Maple server icon", copy));
            if (SERVER_ICONS.size() >= MAX_SERVER_ICONS) {
                var oldest = SERVER_ICONS.entrySet().iterator();
                if (oldest.hasNext()) {
                    Identifier evicted = oldest.next().getValue();
                    oldest.remove();
                    client.getTextureManager().release(evicted);
                }
            }
            SERVER_ICONS.put(key, id);
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    /** Releases all Maple-owned dynamic textures. Must be called on Minecraft's render thread. */
    public static void clear() {
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        if (!client.isSameThread()) { client.execute(MapleAssetTextures::clear); return; }
        releaseAll(client);
        dev.mapleclient.client.render.CornerTextures.clearAll(client);
        currentAssets = null;
    }

    private static void releaseAll(Minecraft client) {
        if (client == null) return;
        for (Identifier id : TEXTURES.values()) client.getTextureManager().release(id);
        for (Identifier id : SERVER_ICONS.values()) client.getTextureManager().release(id);
        TEXTURES.clear();
        SERVER_ICONS.clear();
        UNAVAILABLE_ICON_VARIANTS.clear();
        activeIconVariant = null;
        activeGlyphVariant = null;
        unavailableGlyphVariant = null;
        cachedGlyphDensity = -1;
        resolvedGlyphDensity = 1;
    }

    /** The bundled Maple leaf mark (always available; not part of the downloadable asset set). */
    public static Identifier mark() { return Identifier.fromNamespaceAndPath(NS, "textures/gui/maple-mark.png"); }

    public static void drawBackdrop(GuiGraphics g, int width, int height) {
        drawCover(g, texture("main-menu-ambient"), width, height, 2048, 1152);
    }

    public static void drawDashboardAmbient(GuiGraphics g, int width, int height) {
        drawCover(g, texture("dashboard-ambient"), width, height, 1600, 900);
    }

    /** One density-selected cell of the Maple icon sheet (16 glyphs by four authored palette rows). */
    public static void drawIcon(GuiGraphics g, int x, int y, int size, int kind, int color) {
        int icon = Math.floorMod(kind, 16);
        int density = iconDensity();
        int cell = 64 * density;
        Gfx.region(g, iconTexture(density), x, y, size, size, icon * cell, 0, cell, cell,
            ICONS_WIDTH * density, 256 * density, color);
    }

    /** Draws one Maple glyph from the currently selected vector-rendered density atlas. */
    public static void drawGlyph(GuiGraphics g, int glyph, int x, int y, int size, int color) {
        int density = glyphDensity();
        int cell = 64 * density;
        int index = Math.floorMod(glyph, 64);
        Gfx.region(g, glyphTexture(density), x, y, size, size, (index % 8) * cell, (index / 8) * cell, cell, cell,
            512 * density, 512 * density, color);
    }

    /** Current selected density for the bundled 64-glyph atlas. */
    public static int glyphDensity() { return glyphDensity(iconDensity()); }

    private static int glyphDensity(int requested) {
        if (cachedGlyphDensity == requested) {
            selectGlyphVariant(resolvedGlyphDensity);
            return resolvedGlyphDensity;
        }
        Minecraft client = Minecraft.getInstance();
        int density = requested >= 4 ? 4 : requested >= 2 ? 2 : 1;
        if (client != null) {
            while (density > 1 && client.getResourceManager().getResource(glyphResource(density)).isEmpty()) {
                density = density == 4 ? 2 : 1;
            }
        }
        cachedGlyphDensity = requested;
        resolvedGlyphDensity = density;
        selectGlyphVariant(density);
        return density;
    }

    private static Identifier glyphResource(int density) {
        String suffix = density >= 4 ? "-4x" : density >= 2 ? "-2x" : "";
        return Identifier.fromNamespaceAndPath(NS, "textures/gui/glyphs" + suffix + ".png");
    }

    /** Keeps one uploaded glyph atlas at a time. Resource reload and shutdown share releaseAll(). */
    private static Identifier glyphTexture(int density) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || !client.isSameThread()) return glyphResource(density);
        String variant = "glyphs-" + density + "x";
        selectGlyphVariant(density);
        if (variant.equals(unavailableGlyphVariant)) return glyphResource(density);
        Identifier existing = TEXTURES.get("glyph-atlas");
        if (existing != null) return existing;

        Identifier resource = glyphResource(density);
        try (InputStream input = client.getResourceManager().open(resource)) {
            NativeImage image = NativeImage.read(input);
            int expected = 512 * density;
            if (image.getWidth() != expected || image.getHeight() != expected) {
                image.close();
                throw new IllegalArgumentException("Maple glyph atlas has invalid dimensions; expected " + expected + " x " + expected);
            }
            Identifier dynamic = Identifier.fromNamespaceAndPath(NS, "dynamic-assets/glyph-atlas-" + density + "x");
            client.getTextureManager().register(dynamic, new DynamicTexture(() -> "Maple glyph atlas " + density + "x", image));
            TEXTURES.put("glyph-atlas", dynamic);
            return dynamic;
        } catch (Exception e) {
            unavailableGlyphVariant = variant;
            LoggerFactory.getLogger("Maple Assets").warn("Could not upload Maple glyph atlas at {}x; using the bundled resource directly.", density, e);
            return resource;
        }
    }

    private static void selectGlyphVariant(int density) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || !client.isSameThread()) return;
        String variant = "glyphs-" + density + "x";
        if (variant.equals(activeGlyphVariant)) return;
        Identifier previous = TEXTURES.remove("glyph-atlas");
        if (previous != null) client.getTextureManager().release(previous);
        activeGlyphVariant = variant;
    }

    public static void drawLoadingFrame(GuiGraphics g, int x, int y, int size, long frame) {
        int index = Math.floorMod((int) frame, 8);
        Gfx.region(g, texture("loading-ring"), x, y, size, size, index * 64, 0, 64, 64, 512, 64, 0xFFFFFFFF);
    }

    public static void drawEmptyLibrary(GuiGraphics g, int x, int y, int width, int height) {
        Gfx.region(g, texture("empty-library"), x, y, width, height, 0, 0, 640, 384, 640, 384, 0xFFFFFFFF);
    }

    public static void drawFeaturedCard(GuiGraphics g, int x, int y, int width, int height) {
        Gfx.region(g, texture("featured-card"), x, y, width, height, 0, 0, 640, 360, 640, 360, 0xFFFFFFFF);
    }

    public static void drawEmptyServers(GuiGraphics g, int x, int y, int width, int height) {
        Gfx.region(g, texture("empty-servers"), x, y, width, height, 0, 0, 256, 256, 256, 256, 0xFFFFFFFF);
    }

    public static void drawEmptySocial(GuiGraphics g, int x, int y, int width, int height) {
        Gfx.region(g, texture("empty-social"), x, y, width, height, 0, 0, 320, 200, 320, 200, 0xFFFFFFFF);
    }

    public static void drawMark(GuiGraphics g, int x, int y, int width, int height, int color) {
        // The supplied Maple mark keeps its original color and proportions in every theme.
        Gfx.region(g, mark(), x, y, width, height, 0, 0, 256, 256, 256, 256, 0xFFFFFFFF);
    }

    /** One of Maple's original 64px vector-style UI glyphs, used consistently for wardrobe categories. */
    public static void drawWardrobeIcon(GuiGraphics g, int category, int x, int y, int size, int color) {
        int[] glyphs = {
            dev.mapleclient.core.render.Icons.COSMETICS,
            dev.mapleclient.core.render.Icons.SPARKLES,
            dev.mapleclient.core.render.Icons.CUBE,
            dev.mapleclient.core.render.Icons.HEART,
            dev.mapleclient.core.render.Icons.CHAT
        };
        int glyph = glyphs[Math.floorMod(category, glyphs.length)];
        drawGlyph(g, glyph, x, y, size, color);
    }

    public static void drawRankLeaf(GuiGraphics g, MapleRank rank, int x, int y, int size) {
        MapleRank safe = rank == null ? MapleRank.REGULAR : rank;
        Identifier tex = Identifier.fromNamespaceAndPath(NS, safe.texturePath());
        Gfx.region(g, tex, x, y, size, size, 0, 0, 32, 32, 32, 32, 0xFFFFFFFF);
    }

    private static final int ICONS_WIDTH = 1024;

    /** Fills the whole area with the image, cropping the overflow evenly (like CSS background-size: cover). */
    private static void drawCover(GuiGraphics g, Identifier texture, int width, int height, int tw, int th) {
        if (width <= 0 || height <= 0) return;
        float imageAspect = (float) tw / th, viewAspect = (float) width / height;
        int u = 0, v = 0, uw = tw, vh = th;
        if (viewAspect > imageAspect) { vh = Math.round(tw / viewAspect); v = (th - vh) / 2; }
        else { uw = Math.round(th * viewAspect); u = (tw - uw) / 2; }
        Gfx.region(g, texture, 0, 0, width, height, u, v, uw, vh, tw, th, 0xFFFFFFFF);
    }
}
