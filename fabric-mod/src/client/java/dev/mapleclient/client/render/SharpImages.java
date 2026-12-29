package dev.mapleclient.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.FilterMode;
import dev.mapleclient.core.render.IconSheet;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.identity.NameMarks;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.ImageScaler;
import dev.mapleclient.core.render.ModIcons;
import dev.mapleclient.core.render.ShelfPacker;
import dev.mapleclient.core.runtime.Background;
import dev.mapleclient.core.server.Country;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.concurrent.CompletableFuture;

/**
 * Maple's icons and leaf, and the flags of the server list, on Minecraft 1.21.11. Minecraft samples GUI textures without smoothing, so an image drawn smaller than its
 * file looks jagged. Each one is therefore rasterized once per on-screen size and drawn pixel for pixel from one shared texture.
 *
 * <p>Render thread only.
 */
public final class SharpImages {
    /** The logo in its own colors. */
    public static final Identifier LOGO = Identifier.fromNamespaceAndPath("maple_core", "textures/gui/maple-mark.png");
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("maple_core", "generated/images");
    /** The texture starts small and grows once: only the large icons of all mods at GUI scale 3 or more need the room. */
    private static final int SMALL = 1024, LARGE = 2048, MAX_PIXELS = 512;
    /** Image numbers after the last icon. */
    private static final int LEAF = Icons.COUNT, MARKS = Icons.COUNT + 1, FLAGS = MARKS + NameMarks.COUNT;
    private static final int MARK_PIXELS = 64;

    private static final Long2ObjectOpenHashMap<Region> REGIONS = new Long2ObjectOpenHashMap<>();
    private static int size = SMALL;
    private static ShelfPacker packer = new ShelfPacker(SMALL);
    private static GpuImage texture;
    private static CompletableFuture<Files> reading;
    private static IconSheet icons;
    private static int[] leaf;
    private static int leafWidth;
    private static int[] marks;
    private static final ModIcons MOD_ICONS = new ModIcons();
    private static boolean unreadable, clearing;

    private record Region(int x, int y) { }

    private record Files(IconSheet icons, int[] leaf, int leafWidth, int[] marks) { }

    private SharpImages() { }

    public static void icon(GuiGraphics g, int icon, float x, float y, float size, int argb) {
        if (icon >= 0 && icon < Icons.COUNT || ModIcons.isLarge(icon)) draw(g, icon, x, y, size, argb);
    }

    /** The logo in its own colors; {@code tint} is white unless it fades. */
    public static void logo(GuiGraphics g, float x, float y, float size, int tint) { draw(g, LEAF, x, y, size, tint); }

    /** The leaf a player with this rank has beside the name. */
    public static void mark(GuiGraphics g, MapleRank rank, float x, float y, float size) { draw(g, MARKS + rank.ordinal(), x, y, size, -1); }

    /** @return its width, which follows from the height */
    public static float flag(GuiGraphics g, Country country, float x, float y, float height) {
        float width = height * country.flagWidth / country.flagHeight;
        draw(g, FLAGS + (country.code.charAt(0) - 'A') * 26 + country.code.charAt(1) - 'A', country, x, y, width, height, -1);
        return width;
    }

    private static void draw(GuiGraphics g, int image, float x, float y, float size, int argb) { draw(g, image, null, x, y, size, size, argb); }

    private static void draw(GuiGraphics g, int image, Country country, float x, float y, float width, float height, int argb) {
        float size = Math.max(width, height);
        if (size <= 0) return;
        var pose = g.pose();
        int guiScale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        float scale = guiScale * (float) Math.hypot(pose.m00(), pose.m01());
        int pixels = Math.min(MAX_PIXELS, Math.max(1, Math.round(size * scale)));
        int w = width < size ? Math.max(1, Math.round(width / size * pixels)) : pixels, h = height < size ? Math.max(1, Math.round(height / size * pixels)) : pixels;
        Region region = region(image, country, pixels, w, h);
        if (region == null) return;
        pose.pushMatrix();
        pose.translate(x, y);
        // Start on a whole pixel and cover a whole number of them, so that every texel lands on exactly one pixel.
        pose.m20 = Math.round(pose.m20 * guiScale) / (float) guiScale;
        pose.m21 = Math.round(pose.m21 * guiScale) / (float) guiScale;
        float unit = Math.round(size * scale) > MAX_PIXELS ? size / pixels : 1 / scale;
        pose.scale(unit, unit);
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, 0, 0, region.x, region.y, w, h, w, h, SharpImages.size, SharpImages.size, argb);
        pose.popMatrix();
    }

    private static Region region(int image, Country country, int pixels, int w, int h) {
        long key = (long) image << 32 | pixels;
        Region known = REGIONS.get(key);
        if (known != null || unreadable || clearing) return known;
        if (!load()) return null;
        int[] large = ModIcons.isLarge(image) ? MOD_ICONS.image(image, pixels) : null;
        if (large == null && ModIcons.isLarge(image)) return null;
        if (!packer.place(w, h)) {
            // What this frame already drew still needs the texture, so it grows or is emptied before the next one.
            clearing = true;
            Minecraft client = Minecraft.getInstance();
            client.schedule(client.wrapRunnable(SharpImages::makeRoom));
            return null;
        }
        Region region = new Region(packer.x(), packer.y());
        upload(region, w, h, country != null ? ImageScaler.resize(country.flag, country.flagWidth, country.flagHeight, w, h)
            : large != null ? large.length > 0 ? large : icons.image(image < ModIcons.DETAILS ? ModIcons.icon(image) : -1, pixels)
            : image < Icons.COUNT ? icons.image(image, pixels) : image >= MARKS && image < FLAGS ? mark(image - MARKS, pixels) : ImageScaler.resize(leaf, leafWidth, leafWidth, pixels, pixels));
        REGIONS.put(key, region);
        return region;
    }

    private static int[] mark(int mark, int pixels) {
        int[] own = new int[MARK_PIXELS * MARK_PIXELS];
        for (int y = 0; y < MARK_PIXELS; y++) System.arraycopy(marks, (y * NameMarks.COUNT + mark) * MARK_PIXELS, own, y * MARK_PIXELS, MARK_PIXELS);
        return ImageScaler.resize(own, MARK_PIXELS, MARK_PIXELS, pixels, pixels);
    }

    private static void upload(Region region, int w, int h, int[] argb) {
        try (NativeImage image = new NativeImage(w, h, false)) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) image.setPixel(x, y, argb[y * w + x]);
            texture.write(image, region.x, region.y);
        }
    }

    /** Starts to read the files beside the game, so that the first icon does not have to wait for them. */
    public static void prepare() {
        if (reading == null) reading = CompletableFuture.supplyAsync(SharpImages::readFiles, Background.THREADS);
    }

    private static Files readFiles() {
        try (NativeImage sheet = read(Identifier.fromNamespaceAndPath("maple_core", IconSheet.PATH)); NativeImage mark = read(LOGO);
             NativeImage marks = read(Identifier.fromNamespaceAndPath("maple_core", "textures/font/marks_" + MARK_PIXELS + ".png"))) {
            if (mark.getWidth() != mark.getHeight()) throw new IllegalArgumentException("The Maple logo is not square");
            if (marks.getWidth() != NameMarks.COUNT * MARK_PIXELS || marks.getHeight() != MARK_PIXELS) throw new IllegalArgumentException("The marks don't match the ranks");
            return new Files(new IconSheet(sheet.getPixels(), sheet.getWidth(), sheet.getHeight()), mark.getPixels(), mark.getWidth(), marks.getPixels());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static boolean load() {
        if (texture != null) return true;
        try {
            prepare();
            Files files = reading.join();
            icons = files.icons;
            leaf = files.leaf;
            leafWidth = files.leafWidth;
            marks = files.marks;
            create();
            return true;
        } catch (Exception e) {
            unreadable = true;
            LoggerFactory.getLogger("Maple UI").warn("Could not read Maple's icons; they stay hidden until resources reload.", e);
            return false;
        }
    }

    private static NativeImage read(Identifier id) throws java.io.IOException {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(id)) { return NativeImage.read(in); }
    }

    private static void create() {
        texture = new GpuImage("Maple icons", size, size, FilterMode.NEAREST);
        packer = new ShelfPacker(size);
        // Closes the texture it replaces.
        Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
    }

    private static void makeRoom() {
        forget();
        if (texture == null || size == LARGE) return;
        size = LARGE;
        create();
    }

    private static void forget() {
        REGIONS.clear();
        packer.clear();
        clearing = false;
    }

    /** Releases the texture on resource reload or shutdown; the next draw starts again from the files. */
    public static void release(Minecraft client) {
        forget();
        if (texture != null) client.getTextureManager().release(TEXTURE);
        texture = null;
        size = SMALL;
        reading = null;
        icons = null;
        leaf = null;
        marks = null;
        unreadable = false;
    }
}
