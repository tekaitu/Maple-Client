package dev.mapleclient.core.render;

import dev.mapleclient.core.runtime.Background;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * The large icons of the mods, for the cards and settings of the Mods screen. Each has two inks: lines in the text colour and
 * details in the accent colour. An ink is an image with a number of its own, so whoever draws picks both colours.
 *
 * <p>Reading and scaling one takes milliseconds, so {@link Background} does it. An icon appears one or two frames after it is first
 * asked for.
 */
public final class ModIcons {
    /** Added to a number of {@link Icons} for the lines and for the details of its large icon. Maple-UI uses the same numbers. */
    public static final int LINES = 1000, DETAILS = 2000;
    private static final int[] MISSING = new int[0];

    private static final class Picture {
        /** Red is the coverage of the lines, green that of the details. Null until it is read. */
        volatile int[] pixels;
        boolean linesTaken, detailsTaken;
    }

    private final ConcurrentHashMap<Long, Picture> pictures = new ConcurrentHashMap<Long, Picture>();
    private final Executor work;

    public ModIcons() { this(Background.THREADS); }

    ModIcons(Executor work) { this.work = work; }

    public static boolean isLarge(int number) { return icon(number) >= 0 && icon(number) < Icons.COUNT; }

    /** The number in {@link Icons} that a large icon belongs to. */
    public static int icon(int number) { return number >= DETAILS ? number - DETAILS : number - LINES; }

    /**
     * White ARGB pixels at exactly the size they are shown at, for the caller to keep.
     *
     * @return null while the icon is being read, and an empty array if there is none
     */
    public int[] image(int number, final int size) {
        final int icon = icon(number);
        long key = (long) icon << 32 | size;
        Picture known = pictures.get(key);
        if (known == null) {
            final Picture asked = new Picture();
            pictures.put(key, asked);
            work.execute(new Runnable() {
                @Override public void run() { asked.pixels = read(icon, size); }
            });
            known = asked;
        }
        int[] both = known.pixels;
        if (both == null || both == MISSING) return both;
        boolean details = number >= DETAILS;
        if (details) known.detailsTaken = true; else known.linesTaken = true;
        if (known.linesTaken && known.detailsTaken) pictures.remove(key);
        int[] ink = new int[both.length];
        for (int i = 0; i < ink.length; i++) ink[i] = (both[i] >> (details ? 8 : 16) & 0xFF) << 24 | 0xFFFFFF;
        return ink;
    }

    static int[] read(int icon, int size) {
        try (InputStream in = ModIcons.class.getResourceAsStream("/assets/maple_core/textures/gui/mods/" + icon + ".png")) {
            BufferedImage image = in == null ? null : ImageIO.read(in);
            if (image == null) return MISSING;
            int width = image.getWidth(), height = image.getHeight();
            return ImageScaler.resize(image.getRGB(0, 0, width, height, null, 0, width), width, height, size, size);
        } catch (IOException | RuntimeException unreadable) {
            System.err.println("[Maple UI] Could not read the large icon " + icon + ": " + unreadable);
            return MISSING;
        }
    }
}
