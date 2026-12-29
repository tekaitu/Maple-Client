package dev.mapleclient.client.asset;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.FilterMode;
import dev.mapleclient.client.render.GlintColor;
import dev.mapleclient.client.render.GpuImage;
import dev.mapleclient.client.render.SharpImages;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.runtime.Background;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Verified external art. It is read beside the game and lives on the graphics card only. */
public final class MapleAssetTextures {
    private static final String NS = "maple_core";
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
    /** The pictures that Maple draws today. The published pack holds more, for older versions. */
    private static final List<String> DRAWN = List.of("main-menu-ambient", "dashboard-ambient", "loading-ring", "empty-social");
    private static final Map<String, Identifier> TEXTURES = new LinkedHashMap<>();
    private static final Set<String> ASKED = new HashSet<>();
    /** Counts how often everything was released. */
    private static int generation;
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
        // The downloaded pictures do not come from resource packs, so they stay.
        ResourceManagerReloadListener listener = manager -> {
            dev.mapleclient.client.render.CornerTextures.clearAll(client);
            releaseGenerated(client);
            SharpImages.prepare();
        };
        reloadable.registerReloadListener(listener);
    }

    /** Reads the downloaded pictures that Maple draws, beside the game. Until one is ready, the picture inside the mod takes its place. */
    public static void load(AssetManager assets) {
        registerLifecycle();
        Minecraft client = Minecraft.getInstance();
        if (client == null || assets == null) return;
        if (!client.isSameThread()) { client.execute(() -> load(assets)); return; }
        int asked = generation;
        for (String id : DRAWN) {
            var path = ASKED.contains(id) ? null : assets.installed(id);
            if (path == null) continue;
            ASKED.add(id);
            Background.THREADS.execute(() -> {
                NativeImage image = read(id, path);
                if (image != null) client.execute(() -> show(client, id, image, asked));
            });
        }
    }

    private static NativeImage read(String id, Path path) {
        try (InputStream input = Files.newInputStream(path)) {
            NativeImage image = NativeImage.read(input);
            if (image.getWidth() <= 4096 && image.getHeight() <= 4096) return image;
            image.close();
            throw new IllegalArgumentException("Maple visual asset exceeds 4096 x 4096 pixels");
        } catch (Exception e) {
            LoggerFactory.getLogger("Maple Assets").warn("Could not read Maple visual asset {}; bundled fallback will be used.", id, e);
            return null;
        }
    }

    private static void show(Minecraft client, String id, NativeImage image, int asked) {
        try (image) {
            // Everything was released while the picture was read.
            if (asked != generation) return;
            Identifier name = Identifier.fromNamespaceAndPath(NS, "dynamic-assets/" + id);
            GpuImage texture = new GpuImage("Maple " + id, image.getWidth(), image.getHeight(), FilterMode.NEAREST);
            texture.write(image, 0, 0);
            client.getTextureManager().register(name, texture);
            TEXTURES.put(id, name);
        }
    }

    public static Identifier fallbackId(String assetId) {
        String fallback = FALLBACKS.get(assetId);
        if (fallback != null) return Identifier.fromNamespaceAndPath(NS, fallback);
        return mark();
    }

    public static Identifier texture(String assetId) {
        Identifier dynamic = TEXTURES.get(assetId);
        if (dynamic != null) return dynamic;
        return fallbackId(assetId);
    }

    /** Releases all Maple-owned dynamic textures. Must be called on Minecraft's render thread. */
    public static void clear() {
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        if (!client.isSameThread()) { client.execute(MapleAssetTextures::clear); return; }
        generation++;
        for (Identifier id : TEXTURES.values()) client.getTextureManager().release(id);
        TEXTURES.clear();
        ASKED.clear();
        dev.mapleclient.client.render.CornerTextures.clearAll(client);
        releaseGenerated(client);
    }

    private static void releaseGenerated(Minecraft client) {
        SharpImages.release(client);
        dev.mapleclient.client.render.SceneRenderer.release();
        GlintColor.release();
    }

    /** The bundled Maple leaf mark (always available; not part of the downloadable asset set). */
    public static Identifier mark() { return SharpImages.LOGO; }

    public static void drawBackdrop(GuiGraphics g, int width, int height) {
        drawCover(g, texture("main-menu-ambient"), width, height, 2048, 1152);
    }

    public static void drawDashboardAmbient(GuiGraphics g, int width, int height) {
        drawCover(g, texture("dashboard-ambient"), width, height, 1600, 900);
    }

    /** Draws one of Maple's icons. */
    public static void drawGlyph(GuiGraphics g, int glyph, int x, int y, int size, int color) { SharpImages.icon(g, glyph, x, y, size, color); }

    public static void drawLoadingFrame(GuiGraphics g, int x, int y, int size, long frame) {
        int index = Math.floorMod((int) frame, 8);
        Gfx.region(g, texture("loading-ring"), x, y, size, size, index * 64, 0, 64, 64, 512, 64, 0xFFFFFFFF);
    }

    public static void drawEmptySocial(GuiGraphics g, int x, int y, int width, int height) {
        Gfx.region(g, texture("empty-social"), x, y, width, height, 0, 0, 320, 200, 320, 200, 0xFFFFFFFF);
    }

    public static void drawMark(GuiGraphics g, int x, int y, int width, int height, int color) {
        // The logo keeps its own colors and proportions in every theme.
        int size = Math.min(width, height);
        SharpImages.logo(g, x + (width - size) / 2f, y + (height - size) / 2f, size, 0xFFFFFFFF);
    }

    public static void drawRankLeaf(GuiGraphics g, MapleRank rank, int x, int y, int size) {
        SharpImages.leaf(g, x, y, size, (rank == null ? MapleRank.REGULAR : rank).argb());
    }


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
