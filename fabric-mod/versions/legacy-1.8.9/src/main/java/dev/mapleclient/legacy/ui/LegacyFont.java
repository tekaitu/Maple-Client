package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.runtime.Background;
import dev.mapleclient.core.ui.UiType;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Rasterizes Maple's Inter faces for Minecraft 1.8.9, whose own font renderer only knows bitmap fonts. Glyphs are drawn at the
 * final pixel size, so text is as sharp as on modern versions at every GUI scale. Uses Java2D off screen only.
 */
final class LegacyFont {
    /** Horizontal sub-pixel positions kept per glyph; without them letter spacing visibly wobbles at small sizes. */
    static final int PHASES = 4;
    private static final FontRenderContext CONTEXT = new FontRenderContext(new AffineTransform(), true, true);

    private static final FutureTask<LegacyFont> READING = new FutureTask<LegacyFont>(
        () -> new LegacyFont(read("inter-regular.ttf"), read("inter-semibold.ttf"), 2));

    private final Font regular;
    private final Font semibold;
    /** Pixels per GUI unit. */
    private final double scale;
    private final Map<UiType, Font> faces = new EnumMap<UiType, Font>(UiType.class);
    private final Map<UiType, Font> fallbacks = new EnumMap<UiType, Font>(UiType.class);
    private final Map<UiType, float[]> asciiAdvances = new EnumMap<UiType, float[]>(UiType.class);

    private LegacyFont(Font regular, Font semibold, double scale) {
        this.regular = regular;
        this.semibold = semibold;
        this.scale = scale;
        for (UiType type : UiType.values()) {
            float pixels = (float) (type.emSize * scale);
            faces.put(type, (type.semibold ? semibold : regular).deriveFont(pixels));
            fallbacks.put(type, new Font(Font.SANS_SERIF, type.semibold ? Font.BOLD : Font.PLAIN, 1).deriveFont(pixels));
            float[] advances = new float[128];
            for (char c = 32; c < 127; c++) advances[c] = measureChar(type, c);
            asciiAdvances.put(type, advances);
        }
    }

    /** Starts to read the faces beside the game. Not on macOS, where Java's fonts and the game's window share system code; there they are read when needed. */
    static void prepare() {
        if (!System.getProperty("os.name", "").startsWith("Mac")) Background.THREADS.execute(READING);
    }

    static LegacyFont load(double scale) throws IOException {
        READING.run(); // Does nothing when it runs or ran already.
        try {
            return READING.get().withScale(scale);
        } catch (ExecutionException failed) {
            throw new IOException(failed.getCause());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IOException(stopped);
        }
    }

    /** The same faces for another size. */
    LegacyFont withScale(double nextScale) { return nextScale == scale ? this : new LegacyFont(regular, semibold, nextScale); }

    private static Font read(String name) throws IOException {
        try (InputStream in = LegacyFont.class.getResourceAsStream("/assets/maple_core/font/" + name)) {
            if (in == null) throw new IOException("Missing bundled font " + name);
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (FontFormatException broken) {
            throw new IOException("Unreadable bundled font " + name, broken);
        }
    }

    /** Whether the text needs shaping or reordering (Arabic, Hebrew, Indic, combining marks) and so must be drawn as one image. */
    static boolean isComplex(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x0300 && c <= 0x036F || c >= 0x0590 && c <= 0x109F || c >= 0x1780 && c <= 0x17FF
                || c >= 0xFB1D && c <= 0xFDFF || c >= 0xFE70 && c <= 0xFEFF || Character.isSurrogate(c)) return true;
        }
        return false;
    }

    /** Advance of the whole string in GUI units. */
    float width(String text, UiType type) {
        if (text.isEmpty()) return 0f;
        if (isComplex(text)) return new TextLayout(text, faceFor(type, text), CONTEXT).getAdvance() / (float) scale;
        float pixels = 0f;
        for (int i = 0; i < text.length(); i++) pixels += advance(type, text.charAt(i));
        return pixels / (float) scale;
    }

    /** Advance of one character in pixels. */
    float advance(UiType type, char c) {
        return c < 128 ? asciiAdvances.get(type)[c] : measureChar(type, c);
    }

    private float measureChar(UiType type, char c) {
        String text = String.valueOf(c);
        return faceFor(type, text).createGlyphVector(CONTEXT, text).getGlyphMetrics(0).getAdvance();
    }

    private Font faceFor(UiType type, String text) {
        Font face = faces.get(type);
        return face.canDisplayUpTo(text) < 0 ? face : fallbacks.get(type);
    }

    LegacyAtlas.Image glyph(UiType type, char c, int phase) {
        String text = String.valueOf(c);
        final GlyphVector glyphs = faceFor(type, text).createGlyphVector(CONTEXT, text);
        final float shift = phase / (float) PHASES;
        return paint(glyphs.getPixelBounds(CONTEXT, shift, 0f), new Painter() {
            @Override public void paint(Graphics2D g) { g.drawGlyphVector(glyphs, shift, 0f); }
        });
    }

    LegacyAtlas.Image run(UiType type, String text) {
        final TextLayout layout = new TextLayout(text, faceFor(type, text), CONTEXT);
        return paint(layout.getPixelBounds(CONTEXT, 0f, 0f), new Painter() {
            @Override public void paint(Graphics2D g) { layout.draw(g, 0f, 0f); }
        });
    }

    private interface Painter { void paint(Graphics2D g); }

    /** Paints white text around the origin into a tight image whose offsets are relative to the baseline start. */
    private static LegacyAtlas.Image paint(Rectangle ink, Painter painter) {
        if (ink.isEmpty()) return new LegacyAtlas.Image(0, 0, 0, 0, new int[0]);
        // One pixel of slack on each side: the reported bounds may exclude the faintest antialiased edge.
        int x = ink.x - 1, y = ink.y - 1;
        int width = Math.min(LegacyAtlas.SIZE, ink.width + 2), height = Math.min(LegacyAtlas.SIZE, ink.height + 2);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setColor(Color.WHITE);
        g.translate(-x, -y);
        painter.paint(g);
        g.dispose();
        return new LegacyAtlas.Image(width, height, x, y, image.getRGB(0, 0, width, height, null, 0, width));
    }
}
