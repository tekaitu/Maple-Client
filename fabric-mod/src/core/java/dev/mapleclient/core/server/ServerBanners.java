package dev.mapleclient.core.server;

import dev.mapleclient.core.render.ImageScaler;
import dev.mapleclient.core.runtime.Download;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * Banners in the server list. {@link #of} never waits: a banner is downloaded, checked, cut and darkened on another thread, and the file is
 * kept for a day. Without a usable banner the row looks like any other.
 */
final class ServerBanners {
    static final long KEEP = 24 * 60 * 60 * 1000L, TRY_AGAIN = 10 * 60 * 1000L, FORGET = 30 * KEEP;
    static final int MAX_BYTES = 2 * 1024 * 1024, MAX_WIDTH = 4096, MAX_HEIGHT = 2048;
    private static final int MIN_WIDTH = 64, MIN_HEIGHT = 16;
    /** How much of the picture's brightness stays. Minecraft writes descriptions in gray, which needs a dark ground. */
    private static final double BRIGHTNESS = 0.5;

    private static final class Entry {
        volatile ServerBanner banner;
        volatile int width, height;
        volatile long until;
        volatile boolean working;
    }

    private final Path folder;
    private final Download download;
    private final Executor threads;
    private final ServerCountries.Clock clock;
    private final Map<String, Entry> entries = new ConcurrentHashMap<String, Entry>();

    ServerBanners(Path folder, Download download, Executor threads, ServerCountries.Clock clock) {
        this.folder = folder;
        this.download = download;
        this.threads = threads;
        this.clock = clock;
    }

    /** The banner for a row of this many screen pixels, or null while there is none. After a change of size the old one is given until the new one is ready. */
    ServerBanner of(final String url, final int width, final int height) {
        if (width < 1 || height < 1) return null;
        Entry entry = entries.get(url);
        if (entry == null) entries.put(url, entry = new Entry());
        boolean resized = entry.banner != null && (entry.width != width || entry.height != height);
        if (!entry.working && (resized || clock.millis() >= entry.until)) {
            entry.working = true;
            final Entry wanted = entry;
            threads.execute(new Runnable() {
                @Override public void run() { prepare(url, width, height, wanted); }
            });
        }
        return entry.banner;
    }

    private void prepare(String url, int width, int height, Entry entry) {
        long now = clock.millis();
        try {
            Path file = folder.resolve(name(url));
            boolean kept = Files.isRegularFile(file);
            long until = kept ? Files.getLastModifiedTime(file).toMillis() + KEEP : 0;
            BufferedImage image = null;
            if (until <= now) {
                try {
                    byte[] bytes = download.get(url, MAX_BYTES);
                    image = decode(bytes);
                    store(file, bytes, now);
                    until = now + KEEP;
                } catch (IOException | RuntimeException failed) {
                    // An older copy is better than none.
                    until = now + TRY_AGAIN;
                }
            }
            if (image == null && kept) image = decode(Files.readAllBytes(file));
            entry.banner = image == null ? null : cut(image, width, height);
            entry.width = width;
            entry.height = height;
            entry.until = until;
        } catch (IOException | RuntimeException | LinkageError unusable) {
            entry.banner = null;
            entry.until = now + TRY_AGAIN;
        } finally {
            entry.working = false;
        }
    }

    /** PNG or JPEG of a sensible size. The size is checked before the pixels are read, so that a small file can't ask for a huge picture. */
    static BufferedImage decode(byte[] bytes) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("Not a picture");
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg")) throw new IOException("Neither PNG nor JPEG: " + format);
                reader.setInput(in);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < MIN_WIDTH || height < MIN_HEIGHT || width > MAX_WIDTH || height > MAX_HEIGHT) throw new IOException("Unusable size " + width + " x " + height);
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    /** Fills the row with the middle of the picture, without stretching it. */
    static ServerBanner cut(BufferedImage image, int width, int height) {
        int w = image.getWidth(), h = image.getHeight();
        if ((long) w * height > (long) h * width) w = Math.max(1, (int) ((long) h * width / height));
        else h = Math.max(1, (int) ((long) w * height / width));
        int[] argb = image.getRGB((image.getWidth() - w) / 2, (image.getHeight() - h) / 2, w, h, null, 0, w);
        argb = ImageScaler.resize(argb, w, h, width, height);
        for (int i = 0; i < argb.length; i++) {
            int color = argb[i];
            argb[i] = color & 0xFF000000 | dark(color >> 16) << 16 | dark(color >> 8) << 8 | dark(color);
        }
        return new ServerBanner(argb, width, height);
    }

    private static int dark(int channel) { return (int) Math.round((channel & 0xFF) * BRIGHTNESS); }

    private void store(Path file, byte[] bytes, long now) throws IOException {
        Files.createDirectories(folder);
        File[] files = folder.toFile().listFiles();
        if (files != null) for (File old : files) if (old.lastModified() < now - FORGET) Files.deleteIfExists(old.toPath());
        Path next = folder.resolve(file.getFileName() + ".tmp");
        Files.write(next, bytes);
        Files.setLastModifiedTime(next, FileTime.fromMillis(now));
        Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String name(String url) {
        try {
            StringBuilder name = new StringBuilder();
            for (byte part : MessageDigest.getInstance("SHA-256").digest(url.getBytes("UTF-8"))) name.append(String.format("%02x", part & 0xFF));
            return name.substring(0, 32);
        } catch (NoSuchAlgorithmException | java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
