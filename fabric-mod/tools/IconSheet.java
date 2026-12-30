import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Paint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Draws every Maple icon and leaf the game and the launcher ship from the vector files in {@code tools/icons}. Needs only a JDK:
 * {@code java tools/IconSheet.java} from {@code fabric-mod}.
 *
 * <p>Reads the small part of SVG those files use: circles, and paths made of absolute M, L, H, V, C, A and Z commands.
 */
public final class IconSheet {
    private static final int COLUMNS = 8, UNITS = 24, CELL = 128;
    private static final double STROKE = 2, SOFT = .24;
    private static final int MOD_COLUMNS = 10, MOD_UNITS = 48, MOD_PIXELS = 256;
    private static final double MOD_STROKE = 2.5, MOD_SOFT = .14, MOD_HAZE = .3, MARGIN = 6;
    private static final int LOGO = 512;
    /** The sizes in pixels in which the launcher has every icon: 16, 20, 24 and 32 at 100, 125, 150 and 200 percent. */
    private static final int[] LAUNCHER_SIZES = {16, 20, 24, 25, 30, 32, 36, 40, 48, 64};
    private static final int LAUNCHER_COLUMNS = 16;
    /** The smallest size at which the two inks of a large icon can be told apart. */
    private static final int LAUNCHER_LARGE = 20;
    /** Heights in pixels in which the marks beside names are drawn: 9 GUI units at every GUI scale, and steps between for nametags. */
    private static final int[] MARKS = {9, 12, 15, 18, 22, 27, 36, 45, 64};
    private static final Pattern NUMBER = Pattern.compile("-?(?:\\d+\\.?\\d*|\\.\\d+)");
    private static final Pattern COMMAND = Pattern.compile("([MLHVCAZ])([^MLHVCAZ]*)");
    private static final Pattern RANK = Pattern.compile("[A-Z_]+\\(\"[a-z_]+\", \"[^\"]+\", 0xFF([0-9A-F]{6}), '(\\\\uE[0-9A-F]{3})'");

    private IconSheet() { }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : ".");
        Path textures = root.resolve("src/main/resources/assets/maple_core/textures");
        write(icons(root.resolve("tools/icons/icons.svg")), textures.resolve("gui/icons.png"));
        modIcons(root.resolve("tools/icons"), textures.resolve("gui/mods"));
        launcher(root.resolve("tools/icons"), root.resolve("../src/assets/icons"));

        Element logo = read(root.resolve("tools/icons/maple-leaf.svg"));
        Shape leaf = path(((Element) logo.getElementsByTagName("path").item(0)).getAttribute("d"));
        double[] box = numbers(logo.getAttribute("viewBox"));
        write(leaf(leaf, box, LOGO, 0, gradient(logo)), textures.resolve("gui/maple-mark.png"));

        // The marks beside names: the same leaf in the colour of each rank.
        Matcher rank = RANK.matcher(Files.readString(root.resolve("src/core/java/dev/mapleclient/core/identity/MapleRank.java")));
        List<Color> colors = new ArrayList<>();
        StringBuilder characters = new StringBuilder();
        while (rank.find()) {
            colors.add(new Color(Integer.parseInt(rank.group(1), 16)));
            characters.append(rank.group(2));
        }
        if (colors.isEmpty()) throw new IOException("Found no ranks in MapleRank.java");
        for (int size : MARKS) {
            BufferedImage sheet = new BufferedImage(colors.size() * size, size, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < colors.size(); i++) mark(sheet, i * size, size, leaf, box, colors.get(i));
            write(sheet, textures.resolve("font/marks_" + size + ".png"));
            Files.writeString(textures.resolveSibling("font").resolve("marks_" + size + ".json"), """
                {
                  "providers": [
                    { "type": "bitmap", "file": "maple_core:font/marks_%d.png", "ascent": 8, "height": 9, "chars": ["%s"] },
                    { "type": "space", "advances": { " ": 1 } }
                  ]
                }
                """.formatted(size, characters));
        }
    }

    /** One mark, drawn large and averaged down, so that a small one is as smooth as a large one. */
    private static void mark(BufferedImage sheet, int left, int size, Shape leaf, double[] box, Color color) {
        int times = Math.max(4, 256 / size), large = size * times;
        BufferedImage image = leaf(leaf, box, large, large / 24.0, shaded(color, box));
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            long a = 0, r = 0, gr = 0, b = 0;
            for (int v = 0; v < times; v++) for (int u = 0; u < times; u++) {
                int p = image.getRGB(x * times + u, y * times + v), alpha = p >>> 24;
                a += alpha;
                r += alpha * (p >> 16 & 255);
                gr += alpha * (p >> 8 & 255);
                b += alpha * (p & 255);
            }
            int alpha = (int) Math.round(a / (double) (times * times));
            // Minecraft measures a glyph up to its last column that is not empty. This makes every mark equally wide at every size.
            if (x == size - 1 && y == size / 2) alpha = Math.max(1, alpha);
            if (a == 0) sheet.setRGB(left + x, y, alpha << 24 | color.getRGB() & 0xFFFFFF);
            else sheet.setRGB(left + x, y, alpha << 24 | (int) (r / a) << 16 | (int) (gr / a) << 8 | (int) (b / a));
        }
    }

    /** The colour with the light of the logo's gradient: a little brighter at the top, a little darker at the bottom. */
    private static Paint shaded(Color color, double[] box) {
        return new LinearGradientPaint(new Point2D.Double(0, box[1]), new Point2D.Double(0, box[1] + box[3]), new float[] {0, .5f, 1},
            new Color[] {blend(color, 255, .16), color, blend(color, 0, .1)});
    }

    private static Color blend(Color color, int to, double part) {
        return new Color((int) Math.round(color.getRed() + (to - color.getRed()) * part), (int) Math.round(color.getGreen() + (to - color.getGreen()) * part),
            (int) Math.round(color.getBlue() + (to - color.getBlue()) * part));
    }

    /**
     * One sheet per size for the launcher, with every icon drawn for exactly that many pixels: the small icons, those only the
     * launcher needs, and then the two inks of each large icon, one behind the other. Beside them goes the list of where each is.
     */
    private static void launcher(Path source, Path target) throws Exception {
        List<String> small = new ArrayList<>(), large = new ArrayList<>();
        List<BufferedImage> pictures = new ArrayList<>();
        for (String file : new String[] {"icons.svg", "launcher-icons.svg"}) {
            BufferedImage sheet = icons(source.resolve(file));
            NodeList groups = read(source.resolve(file)).getElementsByTagName("g");
            for (int i = 0; i < groups.getLength(); i++) {
                small.add(((Element) groups.item(i)).getAttribute("id"));
                pictures.add(sheet.getSubimage(i % COLUMNS * CELL, i / COLUMNS * CELL, CELL, CELL));
            }
        }
        for (String file : new String[] {"mod-icons.svg", "launcher-large.svg"}) {
            NodeList groups = read(source.resolve(file)).getElementsByTagName("g");
            for (int i = 0; i < groups.getLength(); i++) {
                large.add(((Element) groups.item(i)).getAttribute("id"));
                BufferedImage both = modIcon((Element) groups.item(i));
                for (int ink = 16; ink >= 8; ink -= 8) {
                    BufferedImage one = new BufferedImage(MOD_PIXELS, MOD_PIXELS, BufferedImage.TYPE_INT_ARGB);
                    for (int p = 0; p < MOD_PIXELS * MOD_PIXELS; p++) {
                        one.setRGB(p % MOD_PIXELS, p / MOD_PIXELS, (both.getRGB(p % MOD_PIXELS, p / MOD_PIXELS) >> ink & 255) << 24 | 0xFFFFFF);
                    }
                    pictures.add(one);
                }
            }
        }
        Files.createDirectories(target);
        for (int size : LAUNCHER_SIZES) {
            int count = size < LAUNCHER_LARGE ? small.size() : pictures.size();
            BufferedImage sheet = new BufferedImage(LAUNCHER_COLUMNS * size, (count + LAUNCHER_COLUMNS - 1) / LAUNCHER_COLUMNS * size, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < count; i++) average(pictures.get(i), sheet, i % LAUNCHER_COLUMNS * size, i / LAUNCHER_COLUMNS * size, size);
            write(sheet, target.resolve("icons-" + size + ".png"));
        }
        StringBuilder list = new StringBuilder("// Written by fabric-mod/tools/IconSheet.java. The order is that of the pictures on each sheet.\n");
        list.append("export const COLUMNS = ").append(LAUNCHER_COLUMNS).append(";\n\n");
        for (boolean first : new boolean[] {true, false}) {
            list.append(first ? "/** Icons in one colour. */\nexport const SMALL_ICONS = [\n" : "\n/** Icons in two colours, with two pictures each: the lines, then the details. */\nexport const LARGE_ICONS = [\n");
            for (String name : first ? small : large) list.append("  \"").append(name).append("\",\n");
            list.append("] as const;\n");
        }
        Files.writeString(target.resolve("sheet.ts"), list);
    }

    /** Draws the opacity of a white picture at an exact size, each pixel as the average of what it covers. */
    private static void average(BufferedImage from, BufferedImage to, int left, int top, int size) {
        double by = from.getWidth() / (double) size;
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            double sum = 0;
            for (int v = (int) (y * by); v < (y + 1) * by && v < from.getHeight(); v++) {
                double high = Math.min(v + 1, (y + 1) * by) - Math.max(v, y * by);
                for (int u = (int) (x * by); u < (x + 1) * by && u < from.getWidth(); u++) {
                    sum += (from.getRGB(u, v) >>> 24) * high * (Math.min(u + 1, (x + 1) * by) - Math.max(u, x * by));
                }
            }
            to.setRGB(left + x, top + y, (int) Math.round(sum / (by * by)) << 24 | 0xFFFFFF);
        }
    }

    private static BufferedImage icons(Path source) throws Exception {
        NodeList groups = read(source).getElementsByTagName("g");
        int rows = (groups.getLength() + COLUMNS - 1) / COLUMNS;
        BufferedImage sheet = new BufferedImage(COLUMNS * CELL, rows * CELL, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < groups.getLength(); i++) {
            Graphics2D g = smooth(sheet.createGraphics());
            g.clipRect(i % COLUMNS * CELL, i / COLUMNS * CELL, CELL, CELL);
            g.translate(i % COLUMNS * CELL, i / COLUMNS * CELL);
            g.scale(CELL / (double) UNITS, CELL / (double) UNITS);
            NodeList shapes = ((Element) groups.item(i)).getElementsByTagName("*");
            for (int s = 0; s < shapes.getLength(); s++) {
                Element shape = (Element) shapes.item(s);
                Shape outline = shape.getTagName().equals("circle") ? circle(shape) : path(shape.getAttribute("d"));
                switch (shape.getAttribute("class")) {
                    case "soft" -> {
                        g.setColor(new Color(1f, 1f, 1f, (float) SOFT));
                        g.fill(outline);
                    }
                    case "solid" -> {
                        g.setColor(Color.WHITE);
                        g.fill(outline);
                    }
                    default -> {
                        String width = shape.getAttribute("stroke-width");
                        g.setColor(Color.WHITE);
                        g.setStroke(new BasicStroke((float) (width.isEmpty() ? STROKE : Double.parseDouble(width)),
                            BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.draw(outline);
                    }
                }
            }
            g.dispose();
        }
        return sheet;
    }

    /**
     * One picture for each large icon, named by the number of the small icon with the same id. Red holds how much of a pixel the
     * text colour covers, green how much the accent covers. Together they never cover more than the whole pixel, so the game can
     * draw them on top of each other in any order.
     */
    private static void modIcons(Path source, Path target) throws Exception {
        List<String> numbers = new ArrayList<>();
        NodeList small = read(source.resolve("icons.svg")).getElementsByTagName("g");
        for (int i = 0; i < small.getLength(); i++) numbers.add(((Element) small.item(i)).getAttribute("id"));
        Files.createDirectories(target);
        NodeList groups = read(source.resolve("mod-icons.svg")).getElementsByTagName("g");
        for (int i = 0; i < groups.getLength(); i++) {
            Element group = (Element) groups.item(i);
            int number = numbers.indexOf(group.getAttribute("id"));
            if (number < 0) throw new IOException("No small icon is called " + group.getAttribute("id"));
            String place = "translate(" + i % MOD_COLUMNS * MOD_UNITS + " " + i / MOD_COLUMNS * MOD_UNITS + ")";
            if (!group.getAttribute("transform").equals(place)) throw new IOException(group.getAttribute("id") + " belongs at " + place);
            write(modIcon(group), target.resolve(number + ".png"));
        }
    }

    private static BufferedImage modIcon(Element group) {
        double[][] inks = new double[2][MOD_PIXELS * MOD_PIXELS];
        NodeList shapes = group.getElementsByTagName("*");
        for (int s = 0; s < shapes.getLength(); s++) {
            Element shape = (Element) shapes.item(s);
            Shape outline = shape.getTagName().equals("circle") ? circle(shape) : path(shape.getAttribute("d"));
            String width = shape.getAttribute("stroke-width");
            Shape line = new BasicStroke((float) (width.isEmpty() ? MOD_STROKE : Double.parseDouble(width)),
                BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(outline);
            switch (shape.getAttribute("class")) {
                case "" -> cover(inks, line, 0, 1);
                case "body" -> { cover(inks, outline, 0, MOD_SOFT); cover(inks, line, 0, 1); }
                case "soft" -> cover(inks, outline, 0, MOD_SOFT);
                case "solid" -> cover(inks, outline, 0, 1);
                case "lit" -> { cover(inks, outline, 1, 1); cover(inks, line, 0, 1); }
                case "tint" -> { cover(inks, outline, 1, MOD_HAZE); cover(inks, line, 0, 1); }
                case "haze" -> cover(inks, outline, 1, MOD_HAZE);
                case "tone" -> cover(inks, outline, 1, 1);
                case "glow" -> cover(inks, line, 1, 1);
                case "gap", "mark" -> cover(inks, line, -1, 1);
                case "hole" -> cover(inks, outline, -1, 1);
                case "cut" -> {
                    cover(inks, outline, -1, 1);
                    cover(inks, new BasicStroke((float) MARGIN, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(outline), -1, 1);
                }
                default -> throw new IllegalArgumentException("Unknown class " + shape.getAttribute("class") + " in " + group.getAttribute("id"));
            }
        }
        BufferedImage image = new BufferedImage(MOD_PIXELS, MOD_PIXELS, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < inks[0].length; i++) {
            image.setRGB(i % MOD_PIXELS, i / MOD_PIXELS, (int) Math.round(inks[0][i] * 255) << 16 | (int) Math.round(inks[1][i] * 255) << 8);
        }
        return image;
    }

    /** Lays a shape over everything drawn before, in one of the two inks or, with -1, as a hole. */
    private static void cover(double[][] inks, Shape shape, int ink, double strength) {
        BufferedImage mask = new BufferedImage(MOD_PIXELS, MOD_PIXELS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(mask.createGraphics());
        g.scale(MOD_PIXELS / (double) MOD_UNITS, MOD_PIXELS / (double) MOD_UNITS);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.dispose();
        for (int i = 0; i < inks[0].length; i++) {
            double alpha = (mask.getRGB(i % MOD_PIXELS, i / MOD_PIXELS) >>> 24) / 255.0 * strength;
            for (int k = 0; k < 2; k++) inks[k][i] = inks[k][i] * (1 - alpha) + (k == ink ? alpha : 0);
        }
    }

    /** The leaf in a square image; {@code margin} is the space kept free around the view box, in pixels. */
    private static BufferedImage leaf(Shape leaf, double[] box, int size, double margin, Paint paint) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(image.createGraphics());
        double scale = (size - 2 * margin) / box[2];
        g.translate(margin, margin);
        g.scale(scale, scale);
        g.translate(-box[0], -box[1]);
        g.setPaint(paint);
        g.fill(leaf);
        g.dispose();
        return image;
    }

    private static Paint gradient(Element svg) {
        Element gradient = (Element) svg.getElementsByTagName("linearGradient").item(0);
        NodeList stops = gradient.getElementsByTagName("stop");
        float[] offsets = new float[stops.getLength()];
        Color[] colors = new Color[offsets.length];
        for (int i = 0; i < offsets.length; i++) {
            offsets[i] = Float.parseFloat(((Element) stops.item(i)).getAttribute("offset"));
            colors[i] = Color.decode(((Element) stops.item(i)).getAttribute("stop-color"));
        }
        return new LinearGradientPaint(
            new Point2D.Double(number(gradient, "x1"), number(gradient, "y1")),
            new Point2D.Double(number(gradient, "x2"), number(gradient, "y2")), offsets, colors);
    }

    private static Shape circle(Element circle) {
        double r = number(circle, "r");
        return new Ellipse2D.Double(number(circle, "cx") - r, number(circle, "cy") - r, 2 * r, 2 * r);
    }

    private static Shape path(String d) {
        Path2D.Double path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        Matcher command = COMMAND.matcher(d);
        double x = 0, y = 0;
        int end = 0;
        while (command.find()) {
            if (command.start() != end) throw new IllegalArgumentException("Unsupported path command in " + d);
            end = command.end();
            double[] n = numbers(command.group(2));
            char type = command.group(1).charAt(0);
            int step = switch (type) { case 'M', 'L' -> 2; case 'H', 'V' -> 1; case 'C' -> 6; case 'A' -> 7; default -> 0; };
            if (step == 0) {
                path.closePath();
                x = path.getCurrentPoint().getX();
                y = path.getCurrentPoint().getY();
                continue;
            }
            if (n.length == 0 || n.length % step != 0) throw new IllegalArgumentException("Bad numbers after " + type + " in " + d);
            for (int i = 0; i < n.length; i += step) {
                double toX = type == 'V' ? x : type == 'H' ? n[i] : n[i + step - 2];
                double toY = type == 'H' ? y : n[i + step - 1];
                switch (type) {
                    case 'M' -> { if (i == 0) path.moveTo(toX, toY); else path.lineTo(toX, toY); }
                    case 'C' -> path.curveTo(n[i], n[i + 1], n[i + 2], n[i + 3], toX, toY);
                    case 'A' -> path.append(arc(x, y, n[i], n[i + 1], n[i + 2], n[i + 3] != 0, n[i + 4] != 0, toX, toY), true);
                    default -> path.lineTo(toX, toY);
                }
                x = toX;
                y = toY;
            }
        }
        if (end != d.length()) throw new IllegalArgumentException("Unsupported path data in " + d);
        return path;
    }

    /** An SVG arc given by its end points, as in the SVG specification, appendix B.2.4. */
    private static Shape arc(double x0, double y0, double rx, double ry, double degrees, boolean large, boolean sweep, double x1, double y1) {
        double turn = Math.toRadians(degrees), cos = Math.cos(turn), sin = Math.sin(turn);
        double hx = (x0 - x1) / 2, hy = (y0 - y1) / 2;
        double px = cos * hx + sin * hy, py = -sin * hx + cos * hy;
        double grow = Math.sqrt(px * px / (rx * rx) + py * py / (ry * ry));
        if (grow > 1) { rx *= grow; ry *= grow; }
        double under = rx * rx * py * py + ry * ry * px * px;
        double root = Math.sqrt(Math.max(0, (rx * rx * ry * ry - under) / under)) * (large == sweep ? -1 : 1);
        double cx = root * rx * py / ry, cy = -root * ry * px / rx;
        double from = Math.atan2((py - cy) / ry, (px - cx) / rx), to = Math.atan2((-py - cy) / ry, (-px - cx) / rx);
        double extent = Math.toDegrees(to - from);
        if (sweep && extent < 0) extent += 360;
        if (!sweep && extent > 0) extent -= 360;
        AffineTransform place = AffineTransform.getTranslateInstance((x0 + x1) / 2, (y0 + y1) / 2);
        place.rotate(turn);
        place.translate(cx, cy);
        // Arc2D counts angles the other way round.
        return place.createTransformedShape(new Arc2D.Double(-rx, -ry, 2 * rx, 2 * ry, -Math.toDegrees(from), -extent, Arc2D.OPEN));
    }

    private static Graphics2D smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static Element read(Path svg) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.toFile()).getDocumentElement();
    }

    private static double number(Element element, String attribute) { return Double.parseDouble(element.getAttribute(attribute)); }

    private static double[] numbers(String text) { return NUMBER.matcher(text).results().mapToDouble(m -> Double.parseDouble(m.group())).toArray(); }

    private static void write(BufferedImage image, Path target) throws IOException {
        if (!ImageIO.write(image, "png", target.toFile())) throw new IOException("PNG writer unavailable");
        System.out.printf("%s %dx%d, %d bytes%n", target.getFileName(), image.getWidth(), image.getHeight(), Files.size(target));
    }
}
