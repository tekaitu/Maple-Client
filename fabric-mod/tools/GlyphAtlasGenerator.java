import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders the canonical vector glyph definitions in make_glyphs.py directly at 1x, 2x and 4x.
 * Requires only JDK 21; no Python runtime or image library is needed.
 */
public final class GlyphAtlasGenerator {
    private static final int CELL = 64;
    private static final int GRID = 8;
    private static final double STROKE = 1.95;
    private static final Pattern NAME = Pattern.compile("^    if name == \\x22([^\\x22]+)\\x22:\\s*$", Pattern.MULTILINE);
    private static final Pattern NAMES = Pattern.compile("NAMES = \\[([\\s\\S]*?)\\n\\]", Pattern.MULTILINE);
    private static final Pattern TOKEN = Pattern.compile("[MLCZ]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)");

    private GlyphAtlasGenerator() { }

    public static void main(String[] args) throws Exception {
        Path script = Path.of(args.length > 0 ? args[0] : "fabric-mod/tools/make_glyphs.py");
        Path output = Path.of(args.length > 1 ? args[1] : "fabric-mod/src/main/resources/assets/maple_core/textures/gui");
        String source = Files.readString(script);
        List<String> names = readNames(source);
        if (names.size() != 64) throw new IllegalStateException("Expected 64 glyph names; got " + names.size());
        Files.createDirectories(output);
        for (int density : new int[] {1, 2, 4}) {
            BufferedImage atlas = new BufferedImage(GRID * CELL * density, GRID * CELL * density, BufferedImage.TYPE_INT_ARGB);
            for (int index = 0; index < names.size(); index++) {
                BufferedImage cell = renderGlyph(source, names.get(index), CELL * density);
                Graphics2D g = atlas.createGraphics();
                g.drawImage(cell, (index % GRID) * CELL * density, (index / GRID) * CELL * density, null);
                g.dispose();
            }
            String filename = density == 1 ? "glyphs.png" : "glyphs-" + density + "x.png";
            Path target = output.resolve(filename);
            if (!ImageIO.write(atlas, "png", target.toFile())) throw new IOException("PNG writer unavailable");
            System.out.printf(Locale.ROOT, "wrote %s %dx%d (%d bytes)%n", target, atlas.getWidth(), atlas.getHeight(), Files.size(target));
        }
    }

    private static List<String> readNames(String source) {
        Matcher block = NAMES.matcher(source);
        if (!block.find()) throw new IllegalArgumentException("Could not find canonical NAMES list");
        Matcher item = Pattern.compile("\\\"([a-z0-9_]+)\\\"").matcher(block.group(1));
        List<String> names = new ArrayList<>();
        while (item.find()) names.add(item.group(1));
        return names;
    }

    private static BufferedImage renderGlyph(String source, String name, int cellSize) {
        String block = iconBlock(source, name);
        List<DrawCommand> commands = name.equals("settings") ? settingsCommands() : readCommands(block);
        int expectedCommands = countShapeCalls(block);
        if (commands.size() != expectedCommands) {
            throw new IllegalStateException(name + " rendered " + commands.size() + " of " + expectedCommands + " vector primitives");
        }
        int supersample = 4;
        int largeSize = cellSize * supersample;
        BufferedImage large = new BufferedImage(largeSize, largeSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = large.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double scale = largeSize / 24d;
        g.scale(scale, scale);
        for (DrawCommand command : commands) command.draw(g);
        g.dispose();

        BufferedImage result = new BufferedImage(cellSize, cellSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D down = result.createGraphics();
        down.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        down.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        down.drawImage(large, 0, 0, cellSize, cellSize, null);
        down.dispose();
        return result;
    }

    private static String iconBlock(String source, String name) {
        Matcher matcher = NAME.matcher(source);
        int start = -1, end = source.length();
        while (matcher.find()) {
            if (start >= 0) { end = matcher.start(); break; }
            if (matcher.group(1).equals(name)) start = matcher.end();
        }
        if (start < 0) throw new IllegalArgumentException("Missing icon definition: " + name);
        int raise = source.indexOf("    raise ValueError", start);
        if (raise >= 0) end = Math.min(end, raise);
        return source.substring(start, end);
    }

    private static List<DrawCommand> readCommands(String block) {
        List<DrawCommand> commands = new ArrayList<>();
        Matcher call = Pattern.compile("\\b(path|line|circle|rrect)\\s*\\(").matcher(block);
        int cursor = 0;
        while (call.find(cursor)) {
            int open = block.indexOf('(', call.start());
            int close = matchingParen(block, open);
            List<String> args = splitArguments(block.substring(open + 1, close));
            String fn = call.group(1);
            boolean filled = hasTrue(args, "fill");
            double stroke = keywordNumber(args, "sw", STROKE);
            if (fn.equals("path")) {
                String path = stringValue(args.getFirst());
                commands.add(new PathCommand(path, filled, stroke));
            } else if (fn.equals("line")) {
                commands.add(new LineCommand(number(args.get(0)), number(args.get(1)), number(args.get(2)), number(args.get(3)), stroke));
            } else if (fn.equals("circle")) {
                commands.add(new CircleCommand(number(args.get(0)), number(args.get(1)), number(args.get(2)), filled, stroke));
            } else if (fn.equals("rrect")) {
                commands.add(new RoundRectCommand(number(args.get(0)), number(args.get(1)), number(args.get(2)), number(args.get(3)), number(args.get(4)), filled, stroke));
            }
            cursor = close + 1;
        }
        if (commands.isEmpty()) throw new IllegalArgumentException("No vector drawing calls found in glyph block");
        return commands;
    }

    private static int countShapeCalls(String block) {
        Matcher call = Pattern.compile("\\b(path|line|circle|rrect)\\s*\\(").matcher(block);
        int count = 0;
        while (call.find()) count++;
        return count;
    }

    private static List<DrawCommand> settingsCommands() {
        List<DrawCommand> commands = new ArrayList<>();
        commands.add(new CircleCommand(12, 12, 3, false, 1.85));
        Path2D.Double gear = new Path2D.Double();
        double cx = 12, cy = 12, outer = 9, inner = 6.7;
        for (int tooth = 0; tooth < 8; tooth++) {
            double base = tooth * (2 * Math.PI / 8) - Math.PI / 2;
            double[][] points = {{-.21, inner}, {-.11, outer}, {.11, outer}, {.21, inner}};
            for (int i = 0; i < points.length; i++) {
                double a = base + points[i][0], r = points[i][1];
                double x = cx + r * Math.cos(a), y = cy + r * Math.sin(a);
                if (tooth == 0 && i == 0) gear.moveTo(x, y); else gear.lineTo(x, y);
            }
        }
        gear.closePath();
        commands.add(new PathCommand(gear, false, 1.75));
        return commands;
    }

    private static int matchingParen(String text, int open) {
        int depth = 0;
        boolean quoted = false, escaped = false;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '(') depth++;
            else if (c == ')' && --depth == 0) return i;
        }
        throw new IllegalArgumentException("Unclosed vector call");
    }

    private static List<String> splitArguments(String text) {
        List<String> result = new ArrayList<>();
        int depth = 0, start = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (c == ',' && depth == 0) { result.add(text.substring(start, i).trim()); start = i + 1; }
        }
        if (start < text.length()) result.add(text.substring(start).trim());
        return result;
    }

    private static boolean hasTrue(List<String> args, String key) {
        for (String arg : args) if (arg.startsWith(key + "=") && arg.substring(key.length() + 1).trim().equals("True")) return true;
        return false;
    }

    private static double keywordNumber(List<String> args, String key, double fallback) {
        for (String arg : args) if (arg.startsWith(key + "=")) return number(arg.substring(key.length() + 1));
        return fallback;
    }

    private static String stringValue(String source) {
        String s = source.trim();
        if (s.length() < 2 || s.charAt(0) != '"' || s.charAt(s.length() - 1) != '"') throw new IllegalArgumentException("Expected string: " + source);
        return s.substring(1, s.length() - 1);
    }

    private static double number(String source) { return Double.parseDouble(source.trim()); }

    private interface DrawCommand { void draw(Graphics2D g); }

    private static BasicStroke stroke(double width) { return new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); }

    private static final class PathCommand implements DrawCommand {
        private final Path2D path;
        private final boolean fill;
        private final double width;
        PathCommand(String source, boolean fill, double width) { this(parsePath(source), fill, width); }
        PathCommand(Path2D path, boolean fill, double width) { this.path = path; this.fill = fill; this.width = width; }
        @Override public void draw(Graphics2D g) {
            if (fill) g.fill(path); else { g.setStroke(stroke(width)); g.draw(path); }
        }
        private static Path2D parsePath(String source) {
            Matcher token = TOKEN.matcher(source);
            List<String> parts = new ArrayList<>();
            while (token.find()) parts.add(token.group());
            Path2D.Double path = new Path2D.Double();
            int i = 0;
            while (i < parts.size()) {
                String cmd = parts.get(i++);
                switch (cmd) {
                    case "M" -> path.moveTo(number(parts.get(i++)), number(parts.get(i++)));
                    case "L" -> path.lineTo(number(parts.get(i++)), number(parts.get(i++)));
                    case "C" -> path.curveTo(number(parts.get(i++)), number(parts.get(i++)), number(parts.get(i++)), number(parts.get(i++)), number(parts.get(i++)), number(parts.get(i++)));
                    case "Z" -> path.closePath();
                    default -> throw new IllegalArgumentException("Unsupported path command " + cmd + " in " + source);
                }
            }
            return path;
        }
    }

    private record LineCommand(double x1, double y1, double x2, double y2, double width) implements DrawCommand {
        @Override public void draw(Graphics2D g) { g.setStroke(stroke(width)); g.draw(new java.awt.geom.Line2D.Double(x1, y1, x2, y2)); }
    }

    private record CircleCommand(double x, double y, double radius, boolean fill, double width) implements DrawCommand {
        @Override public void draw(Graphics2D g) {
            var shape = new java.awt.geom.Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2);
            if (fill) g.fill(shape); else { g.setStroke(stroke(width)); g.draw(shape); }
        }
    }

    private record RoundRectCommand(double x, double y, double w, double h, double radius, boolean fill, double width) implements DrawCommand {
        @Override public void draw(Graphics2D g) {
            var shape = new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, radius * 2, radius * 2);
            if (fill) g.fill(shape); else { g.setStroke(stroke(width)); g.draw(shape); }
        }
    }
}
