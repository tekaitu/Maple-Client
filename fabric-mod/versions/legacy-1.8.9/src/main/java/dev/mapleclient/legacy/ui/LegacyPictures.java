package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.render.IconSheet;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.ImageScaler;
import dev.mapleclient.core.runtime.Background;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CompletableFuture;

/** Maple's icons and leaf on 1.8.9. The files are read beside the game while it starts, so that the first menu does not have to wait for them. */
public final class LegacyPictures {
    private static final CompletableFuture<IconSheet> ICONS = CompletableFuture.supplyAsync(() -> {
        BufferedImage sheet = read(IconSheet.PATH, Icons.COLUMNS, Icons.ROWS);
        return new IconSheet(pixels(sheet), sheet.getWidth(), sheet.getHeight());
    }, Background.THREADS);
    private static final CompletableFuture<BufferedImage> MARK =
        CompletableFuture.supplyAsync(() -> read("textures/gui/maple-mark.png", 1, 1), Background.THREADS);

    private LegacyPictures() { }

    /** Loading this class starts the reading of the pictures. */
    public static void prepare() { LegacyFont.prepare(); }

    static IconSheet icons() { return ICONS.join(); }

    /** The leaf as a square of this many pixels. */
    static int[] mark(int size) {
        BufferedImage mark = MARK.join();
        return ImageScaler.resize(pixels(mark), mark.getWidth(), mark.getHeight(), size, size);
    }

    private static int[] pixels(BufferedImage image) {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }

    /** Read from the jar: without Fabric API, 1.8.9 does not expose mod assets through the resource manager. */
    private static BufferedImage read(String path, int emptyWidth, int emptyHeight) {
        String asset = "/assets/maple_core/" + path;
        try (InputStream in = LegacyPictures.class.getResourceAsStream(asset)) {
            BufferedImage image = in == null ? null : ImageIO.read(in);
            if (image != null) return image;
        } catch (IOException unreadable) {
            System.err.println("[Maple UI] Could not read " + asset + ": " + unreadable);
        }
        return new BufferedImage(emptyWidth, emptyHeight, BufferedImage.TYPE_INT_ARGB);
    }
}
