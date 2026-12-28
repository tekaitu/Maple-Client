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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Draws every Maple icon and leaf the game ships from the two vector files in {@code tools/icons}. Needs only a JDK:
 * {@code java tools/IconSheet.java} from {@code fabric-mod}.
 *
 * <p>Reads the small part of SVG those files use: circles, and paths made of absolute M, L, H, V, C, A and Z commands.
 */
public final class IconSheet {
    private static final int COLUMNS = 8, UNITS = 24, CELL = 128;
    private static final double STROKE = 2, SOFT = .24;
    private static final int LOGO = 512, RANK_LEAF = 32, BRAND_LEAF = 64;
    private static final Pattern NUMBER = Pattern.compile("-?(?:\\d+\\.?\\d*|\\.\\d+)");
    private static final Pattern COMMAND = Pattern.compile("([MLHVCAZ])([^MLHVCAZ]*)");
    private static final Pattern RANK = Pattern.compile("\", 0xFF([0-9A-F]{6}), '\\\\uE\\d{3}', \"([a-z_]+\\.png)\"");

    private IconSheet() { }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : ".");
        Path textures = root.resolve("src/main/resources/assets/maple_core/textures");
        write(icons(root.resolve("tools/icons/icons.svg")), textures.resolve("gui/icons.png"));

        Element logo = read(root.resolve("tools/icons/maple-leaf.svg"));
        Shape leaf = path(((Element) logo.getElementsByTagName("path").item(0)).getAttribute("d"));
        double[] box = numbers(logo.getAttribute("viewBox"));
        write(leaf(leaf, box, LOGO, 0, gradient(logo)), textures.resolve("gui/maple-mark.png"));

        write(leaf(leaf, box, BRAND_LEAF, 4, Color.WHITE), textures.resolve("font/maple_brand.png"));

        Matcher rank = RANK.matcher(Files.readString(root.resolve("src/core/java/dev/mapleclient/core/identity/MapleRank.java")));
        int ranks = 0;
        for (; rank.find(); ranks++) {
            Color color = new Color(Integer.parseInt(rank.group(1), 16));
            write(leaf(leaf, box, RANK_LEAF, 1.5, color), textures.resolve("font/" + rank.group(2)));
        }
        if (ranks == 0) throw new IOException("Found no rank leaves in MapleRank.java");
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
