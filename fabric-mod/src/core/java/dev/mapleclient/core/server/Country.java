package dev.mapleclient.core.server;

import dev.mapleclient.core.render.Colors;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** A country and its flag. */
public final class Country {
    private static final int EDGE = 4;
    private static final Map<String, Country> KNOWN = new ConcurrentHashMap<String, Country>();

    /** Two letters, ISO 3166. */
    public final String code;
    public final String name;
    /** ARGB, row by row. */
    public final int[] flag;
    public final int flagWidth, flagHeight;

    private Country(String code, BufferedImage flag) {
        this.code = code;
        this.name = new Locale("", code).getDisplayCountry(Locale.ENGLISH);
        flagWidth = flag.getWidth();
        flagHeight = flag.getHeight();
        this.flag = flag.getRGB(0, 0, flagWidth, flagHeight, null, 0, flagWidth);
        // A light edge, or a black stripe would disappear in front of the dark list.
        for (int y = 0; y < flagHeight; y++) for (int x = 0; x < flagWidth; x++) {
            boolean edge = x < EDGE || y < EDGE || x >= flagWidth - EDGE || y >= flagHeight - EDGE;
            if (edge) this.flag[y * flagWidth + x] = Colors.mix(this.flag[y * flagWidth + x], 0xFFFFFFFF, 0.25f);
        }
    }

    /** Null when there is no such country or no flag for it. Reads a file the first time. */
    static Country of(String code) {
        if (code == null || !code.matches("[A-Z]{2}")) return null;
        Country known = KNOWN.get(code);
        if (known != null) return known;
        try (InputStream in = Country.class.getResourceAsStream("/assets/maple_core/textures/flags/" + code.toLowerCase(Locale.ROOT) + ".png")) {
            BufferedImage image = in == null ? null : ImageIO.read(in);
            if (image == null) return null;
            known = new Country(code, image);
            KNOWN.put(code, known);
            return known;
        } catch (IOException unreadable) {
            return null;
        }
    }
}
