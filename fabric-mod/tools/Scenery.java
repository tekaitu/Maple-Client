import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Draws the background of Maple's title screen: a world of blocks at sunset, with maple trees around a lake. Everything in it is made
 * here from numbers, so no picture or texture of another game is used. Needs only a JDK:
 * {@code java tools/Scenery.java [folder] [width] [samples]} from {@code fabric-mod}. The shipped size takes a while, so try a change
 * with a width of 480 and 16 samples first.
 *
 * <p>It follows light through the world, as a path tracer does. The world is cut by distance into layers with transparency, which the
 * game moves by different amounts. Each layer is complete behind the ones before it.
 */
public final class Scenery {
    private static final int SX = 640, SY = 144, SZ = 384, WATER = 14, CX = SX / 2;
    private static final int AIR = 0, GRASS = 1, DIRT = 2, STONE = 3, SAND = 4, LOG = 5, PLANK = 6, ROOF = 7, GLASS = 8, LANTERN = 9, SNOW = 10,
        SPRUCE = 11, LEAF = 12, LEAVES = 8, FENCE = LEAF + LEAVES, FLOWER = FENCE + 1;
    /** Reds, oranges and golds of the maple leaves, as linear light. */
    private static final double[][] LEAF_COLOR = {
        {.60, .085, .022}, {.70, .14, .022}, {.76, .20, .028}, {.78, .27, .035}, {.76, .34, .05}, {.50, .06, .028}, {.80, .40, .08}, {.68, .17, .028}};

    private final byte[] world = new byte[SX * SY * SZ];
    private final int[] ground = new int[SX * SZ];

    private static final double[] SUN = unit(-.36, .165, 1);
    private static final double[] SUNLIGHT = {13.5, 6.1, 2.1};
    private static final double EYE_X = CX + .5, EYE_Y = WATER + 9.2, EYE_Z = 3, TILT = .035;
    /** Half the width of the picture at distance 1. */
    private static final double LENS = .86;
    /** Where the layers start and end, in blocks from the viewer. They overlap, so no gap opens when they move. The last one reaches the sky. */
    static final double[] FROM = {0, 20, 88}, TO = {34, 118, 1e9};
    static final String[] NAMES = {"near", "middle", "far"};

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "src/main/resources/assets/maple_core/textures/gui/scenery");
        int width = args.length > 1 ? Integer.parseInt(args[1]) : 1920, samples = args.length > 2 ? Integer.parseInt(args[2]) : 170;
        Files.createDirectories(out);
        sprites(out);
        Scenery scene = new Scenery();
        for (int layer = 0; layer < NAMES.length; layer++) {
            long start = System.nanoTime();
            scene.layer(layer, width, width * 9 / 16, samples, out);
            System.out.printf("%s: %.0f s%n", NAMES[layer], (System.nanoTime() - start) / 1e9);
        }
    }

    // ---- the world --------------------------------------------------------------------------------------------------------------

    private Scenery() {
        for (int z = 0; z < SZ; z++) for (int x = 0; x < SX; x++) {
            int h = (int) Math.round(height(x, z));
            ground[z * SX + x] = h;
            double bare = noise(x * .06, z * .06, 5);
            for (int y = 0; y <= h; y++) {
                int block = y < h - 3 ? STONE : y < h ? DIRT : GRASS;
                if (h <= WATER + 1 && y >= h - 2) block = SAND;
                if (h > WATER + 34 + bare * 14) block = h > WATER + 58 + bare * 16 && y == h ? SNOW : STONE;
                set(x, y, z, block);
            }
        }
        Random random = new Random(7);
        // The trees that frame the picture, then a forest that gets thinner uphill.
        maple(CX - 25, 28, 13, 8, 0, random);
        maple(CX + 27, 26, 14, 8, 7, random);
        maple(CX - 41, 46, 10, 6.4, 2, random);
        maple(CX + 44, 45, 10, 6.2, 1, random);
        cabin(CX + 25, 74);
        dock(CX + 17, 64);
        for (int i = 0; i < 12000; i++) {
            int x = 5 + random.nextInt(SX - 10), z = 34 + random.nextInt(SZ - 42), h = ground[z * SX + x];
            if (h <= WATER + 1 || h > WATER + 44 || get(x, h, z) != GRASS || !free(x, h + 1, z, z < 120 ? 4 : 3)) continue;
            if (Math.abs(x - (CX + 31)) < 13 && Math.abs(z - 72) < 14) continue;
            if (noise(x * .035, z * .035, 9) < .34 + (h - WATER) * .006) continue;
            if (noise(x * .05, z * .05, 21) > .60 && z > 70) spruce(x, z, 7 + random.nextInt(6), random);
            else maple(x, z, 5 + random.nextInt(4), 3 + random.nextDouble() * 1.9, random.nextInt(LEAVES), random);
        }
        // Fallen leaves and flowers.
        for (int z = 8; z < 150; z++) for (int x = 1; x < SX - 1; x++) {
            int h = ground[z * SX + x];
            if (get(x, h, z) == GRASS && get(x, h + 1, z) == AIR && random.nextInt(11) == 0) set(x, h + 1, z, FLOWER);
        }
    }

    /** A valley with a lake in it, open towards the sun, with hills and then mountains behind. */
    private static double height(int x, int z) {
        double middle = CX + 10 * Math.sin(z * .017 + .6) - 4, half = 21 + 17 * smooth(20, 95, z) + 9 * noise(z * .05, 3.3, 1) + 40 * smooth(100, 175, z) - 62 * smooth(168, 215, z);
        double off = Math.abs(x - middle) - half;
        double shore = WATER - 5 + 7.2 * smooth(-7, 5, off) + 5 * smooth(4, 26, off) + 17 * smooth(18, 95, off) * (.45 + noise(x * .02, z * .02, 2));
        double rough = (noise(x * .045, z * .045, 3) - .5) * 7 + (noise(x * .13, z * .13, 4) - .5) * 2.4;
        double hills = shore + rough * smooth(0, 16, off);
        double ridge = 1 - Math.abs(2 * noise(x * .0165 + 3, z * .012, 6) - 1);
        double far = smooth(205, 310, z) * (12 + 62 * ridge * ridge + 16 * noise(x * .05, z * .05, 8) + 5 * noise(x * .16, z * .16, 9));
        double notch = 1 - .72 * Math.exp(-Math.pow((x - CX + z * .36) / 40, 2));
        return Math.min(SY - 8, Math.max(2, hills + far * notch));
    }

    private void maple(int x, int z, int trunk, double size, int tone, Random random) {
        int base = ground[z * SX + x] + 1, thick = size > 6 ? 2 : 1;
        for (int y = 0; y < trunk + 2; y++) for (int a = 0; a < thick; a++) for (int b = 0; b < thick; b++) set(x + a, base + y, z + b, LOG);
        int blobs = size > 6 ? 9 : 3 + random.nextInt(3);
        for (int i = 0; i < blobs; i++) {
            double angle = i * 2.399 + random.nextDouble(), reach = i == 0 ? 0 : size * (.45 + .35 * random.nextDouble());
            double bx = x + Math.cos(angle) * reach, bz = z + Math.sin(angle) * reach, by = base + trunk + (i == 0 ? size * .45 : size * (random.nextDouble() * .55 - .1));
            double r = size * (i == 0 ? .72 : .50 + .16 * random.nextDouble());
            if (size > 6) for (double t = 0; t < 1; t += .08)
                set((int) (x + (bx - x) * t), (int) (base + trunk - 3 + (by - base - trunk + 3) * t), (int) (z + (bz - z) * t), LOG);
            for (int dy = (int) -r; dy <= r; dy++) for (int dz = (int) -r - 1; dz <= r + 1; dz++) for (int dx = (int) -r - 1; dx <= r + 1; dx++) {
                double d = Math.sqrt(dx * dx + dy * dy * 1.7 + dz * dz) / r;
                if (d > 1 || d > .72 && random.nextInt(100) < 34) continue;
                int px = (int) Math.round(bx) + dx, py = (int) Math.round(by) + dy, pz = (int) Math.round(bz) + dz;
                // Neighbours share a colour, with a second one in patches.
                int shade = (tone + (noise(px * .4 + pz * .4, py * .5, 40) > .56 ? 1 : 0) + (random.nextInt(9) == 0 ? 2 : 0)) % LEAVES;
                if (get(px, py, pz) == AIR) set(px, py, pz, LEAF + shade);
            }
        }
    }

    private void spruce(int x, int z, int tall, Random random) {
        int base = ground[z * SX + x] + 1;
        for (int y = 0; y < tall; y++) set(x, base + y, z, LOG);
        for (int y = 2; y <= tall + 1; y++) {
            double r = (tall + 1.6 - y) * .42 * (y % 2 == 0 ? 1 : .62);
            for (int dz = -4; dz <= 4; dz++) for (int dx = -4; dx <= 4; dx++)
                if (dx * dx + dz * dz <= r * r + .2 && get(x + dx, base + y, z + dz) == AIR && random.nextInt(12) > 0) set(x + dx, base + y, z + dz, SPRUCE);
        }
    }

    /** A cabin with light in its windows, facing the viewer. */
    private void cabin(int x, int z) {
        int floor = WATER + 3;
        for (int dz = -3; dz <= 9; dz++) for (int dx = -3; dx <= 11; dx++) {
            for (int y = floor; y < SY; y++) set(x + dx, y, z + dz, AIR);
            for (int y = floor - 6; y < floor; y++) set(x + dx, y, z + dz, y == floor - 1 ? GRASS : DIRT);
            ground[(z + dz) * SX + x + dx] = floor - 1;
        }
        for (int y = 0; y < 5; y++) for (int dz = 0; dz <= 6; dz++) for (int dx = 0; dx <= 8; dx++) {
            boolean edge = dx == 0 || dx == 8 || dz == 0 || dz == 6, corner = (dx == 0 || dx == 8) && (dz == 0 || dz == 6);
            if (!edge) continue;
            boolean window = (y == 2 || y == 3) && (dz == 0 && (dx == 2 || dx == 6) || dx == 8 && (dz == 2 || dz == 4));
            boolean door = dz == 0 && dx == 4 && y < 3;
            set(x + dx, floor + y, z + dz, door ? AIR : window ? GLASS : corner ? LOG : PLANK);
        }
        for (int step = 0; step <= 5; step++) for (int dx = -1 + step; dx <= 9 - step; dx++) for (int dz = -1; dz <= 7; dz++) {
            boolean edge = dx == -1 + step || dx == 9 - step;
            if (edge) set(x + dx, floor + 5 + step, z + dz, ROOF);
            else if (dz == 0 || dz == 6) set(x + dx, floor + 5 + step, z + dz, PLANK);
        }
        set(x + 4, floor + 1, z + 3, LANTERN);
        set(x + 4, floor + 7, z, GLASS);
        for (int y = 6; y < 13; y++) set(x + 7, floor + y, z + 4, STONE);
    }

    private void dock(int x, int z) {
        for (int i = 0; i < 13; i++) for (int w = 0; w < 3; w++) {
            set(x + i - 6, WATER + 1, z + w, PLANK);
            if (i % 5 == 0 && w != 1) for (int y = WATER - 5; y <= WATER; y++) set(x + i - 6, y, z + w, LOG);
        }
        for (int i : new int[] {-1, 6}) {
            set(x + i, WATER + 2, z + 2, FENCE);
            set(x + i, WATER + 3, z + 2, FENCE);
            set(x + i, WATER + 4, z + 2, LANTERN);
        }
    }

    private boolean free(int x, int y, int z, int r) {
        for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) if (get(x + dx, y + 1, z + dz) == LOG) return false;
        return true;
    }

    private int get(int x, int y, int z) { return x < 0 || y < 0 || z < 0 || x >= SX || y >= SY || z >= SZ ? AIR : world[(y * SZ + z) * SX + x]; }
    private void set(int x, int y, int z, int block) { if (x >= 0 && y >= 0 && z >= 0 && x < SX && y < SY && z < SZ) world[(y * SZ + z) * SX + x] = (byte) block; }

    // ---- light ------------------------------------------------------------------------------------------------------------------

    /** What one ray met. */
    private static final class Hit {
        int block, x, y, z, axis, sign;
        double t;
    }

    /** The first block, or the surface of the lake as {@link #AIR}, between two distances. */
    private boolean hit(double ox, double oy, double oz, double dx, double dy, double dz, double from, double to, boolean lake, Hit h) {
        double enter = from, leave = to;
        int axis = -1;
        double[] o = {ox, oy, oz}, d = {dx, dy, dz};
        int[] size = {SX, SY, SZ};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-12) { if (o[i] < 0 || o[i] >= size[i]) return false; continue; }
            double a = -o[i] / d[i], b = (size[i] - o[i]) / d[i];
            if (Math.min(a, b) > enter) { enter = Math.min(a, b); axis = i; }
            leave = Math.min(leave, Math.max(a, b));
        }
        double water = lake && dy < 0 ? (WATER + .88 - oy) / dy : Double.MAX_VALUE;
        if (water < from) water = Double.MAX_VALUE;
        if (enter < leave) {
            double e = enter + 1e-7;
            int x = clamp((int) Math.floor(ox + dx * e), SX), y = clamp((int) Math.floor(oy + dy * e), SY), z = clamp((int) Math.floor(oz + dz * e), SZ);
            int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
            double ix = 1 / Math.abs(dx), iy = 1 / Math.abs(dy), iz = 1 / Math.abs(dz);
            double tx = dx == 0 ? 1e30 : ((dx > 0 ? x + 1 : x) - ox) / dx, ty = dy == 0 ? 1e30 : ((dy > 0 ? y + 1 : y) - oy) / dy, tz = dz == 0 ? 1e30 : ((dz > 0 ? z + 1 : z) - oz) / dz;
            double t = enter;
            while (true) {
                if (t > water) break;
                int block = world[(y * SZ + z) * SX + x];
                if (block != AIR && (axis >= 0 || t > from) && solid(block, x, y, z, ox + dx * t, oy + dy * t, oz + dz * t, axis)) {
                    h.block = block; h.x = x; h.y = y; h.z = z; h.axis = Math.max(0, axis); h.t = t;
                    h.sign = axis == 0 ? -stepX : axis == 1 ? -stepY : -stepZ;
                    return true;
                }
                if (tx < ty && tx < tz) { t = tx; tx += ix; x += stepX; axis = 0; }
                else if (ty < tz) { t = ty; ty += iy; y += stepY; axis = 1; }
                else { t = tz; tz += iz; z += stepZ; axis = 2; }
                if (t >= leave || x < 0 || y < 0 || z < 0 || x >= SX || y >= SY || z >= SZ) break;
            }
        }
        if (water >= to) return false;
        h.block = AIR; h.t = water; h.axis = 1; h.sign = 1;
        return true;
    }

    /** Leaves have holes, and flowers fill only a part of their block. */
    private static boolean solid(int block, int x, int y, int z, double px, double py, double pz, int axis) {
        if (block < SPRUCE) return true;
        double u = axis == 0 ? pz - z : px - x, v = axis == 1 ? pz - z : py - y;
        int tu = clamp((int) (u * 16), 16), tv = clamp((int) (v * 16), 16);
        if (block == FENCE) return tu >= 6 && tu < 10;
        if (block == FLOWER) return axis != 1 && tv < 5 && hash(tu + x * 16, tv, z * 7 + x) % 100 < 46 - tv * 6;
        return hash(tu + x * 31, tv + y * 17, z * 13 + axis) % 100 >= 20;
    }

    private static void texture(Hit h, double px, double py, double pz, double[] c) {
        double u = h.axis == 0 ? pz - h.z : px - h.x, v = h.axis == 1 ? pz - h.z : py - h.y;
        int tu = clamp((int) (u * 16), 16), tv = clamp((int) (v * 16), 16);
        double grain = hash(tu + h.x * 16, tv + h.y * 16, h.z * 3 + h.axis) % 256 / 255.0, wide = hash(tu / 3 + h.x * 7, tv / 3 + h.y * 7, h.z + 91) % 256 / 255.0;
        double light = .78 + .30 * grain + .14 * wide;
        int block = h.block;
        if (block == GRASS && h.axis != 1 && tv < 12 - hash(tu + h.x * 16, 5, h.z) % 4) block = DIRT;
        switch (block) {
            case GRASS -> set(c, .24, .235, .045);
            case DIRT -> set(c, .22, .125, .070);
            case STONE -> set(c, .215, .20, .205);
            case SAND -> set(c, .60, .46, .29);
            case LOG -> { set(c, .15, .095, .060); if (tu % 4 == 0) light *= .62; }
            case PLANK -> { set(c, .42, .245, .12); if (tv % 4 == 0) light *= .60; }
            case ROOF -> { set(c, .17, .075, .050); if ((tv + tu / 8) % 4 == 0) light *= .65; }
            case SNOW -> set(c, .44, .40, .46);
            case SPRUCE -> set(c, .035, .085, .048);
            case FENCE -> set(c, .25, .145, .075);
            case FLOWER -> { double[] l = LEAF_COLOR[hash(h.x, 3, h.z) % LEAVES]; set(c, l[0], l[1], l[2]); }
            default -> { double[] l = LEAF_COLOR[clamp(block - LEAF, LEAVES)]; set(c, l[0], l[1], l[2]); light = .55 + .6 * grain; }
        }
        for (int i = 0; i < 3; i++) c[i] *= light;
    }

    private static void sky(double dx, double dy, double dz, boolean sun, double[] c) {
        double up = Math.max(0, dy), toward = Math.max(0, dx * SUN[0] + dy * SUN[1] + dz * SUN[2]);
        double low = Math.exp(-up * 7.5), mid = Math.exp(-up * 2.6);
        for (int i = 0; i < 3; i++) {
            double zenith = i == 0 ? .026 : i == 1 ? .036 : .105, rose = i == 0 ? .30 : i == 1 ? .10 : .155, gold = i == 0 ? 1.15 : i == 1 ? .43 : .14;
            c[i] = zenith * (1 - mid) + rose * (mid - low * .8) + gold * low * (.45 + .75 * toward * toward);
            double tint = i == 0 ? 1 : i == 1 ? .48 : .15;
            c[i] += tint * (1.15 * Math.pow(toward, 14) + 2.6 * Math.pow(toward, 110));
            if (sun && square(dx, dy, dz)) c[i] += i == 0 ? 30 : i == 1 ? 18 : 7;
        }
    }

    /** The sun of a block world has corners. */
    private static boolean square(double dx, double dy, double dz) {
        return dz > 0 && Math.abs(dx / dz - SUN[0] / SUN[2]) < .032 && Math.abs(dy / dz - SUN[1] / SUN[2]) < .032;
    }

    /** Flat clouds of large blocks, high above the lake. */
    private static double cloud(double dx, double dy, double dz) {
        if (dy < .02) return 0;
        double t = 150 / dy, x = Math.floor((dx * t + 400) / 15), z = Math.floor((dz * t) / 15);
        double n = noise(x * .13, z * .24, 11) * .7 + noise(x * .5, z * .6, 12) * .3;
        return n > .56 ? .42 * smooth(.02, .10, dy) * (1 - smooth(1300, 2600, t)) : 0;
    }

    private static double haze(double t) { return Math.exp(-Math.max(0, t - 12) * .0027); }

    private final class Tracer {
        final Random random;
        final Hit hit = new Hit(), blocked = new Hit();
        final double[] color = new double[3], tmp = new double[3], through = new double[3];
        boolean opaque;

        Tracer(long seed) { random = new Random(seed); }

        /** Light that arrives along a ray. {@code from} and {@code to} limit where the first block may be. */
        double[] trace(double ox, double oy, double oz, double dx, double dy, double dz, double from, double to) {
            set(color, 0, 0, 0);
            set(through, 1, 1, 1);
            opaque = true;
            for (int bounce = 0; bounce < 4; bounce++) {
                boolean found = hit(ox, oy, oz, dx, dy, dz, bounce == 0 ? from : 1e-4, bounce == 0 ? to : 1e9, true, hit);
                if (bounce == 0 && !found && to < 1e8) { opaque = false; return color; }
                double t = found ? hit.t : 1e4;
                if (bounce < 2) air(ox, oy, oz, dx, dy, dz, Math.min(t, 420));
                if (!found) {
                    sky(dx, dy, dz, bounce == 0 || bounce == 1 && mirrored, tmp);
                    double cloud = cloud(dx, dy, dz), toward = Math.max(0, dx * SUN[0] + dy * SUN[1] + dz * SUN[2]);
                    for (int i = 0; i < 3; i++) {
                        double lit = (i == 0 ? .46 : i == 1 ? .20 : .22) + (i == 0 ? 1.3 : i == 1 ? .62 : .24) * toward * toward * toward;
                        color[i] += through[i] * (tmp[i] * (1 - cloud) + lit * cloud);
                    }
                    return color;
                }
                double px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
                mirrored = false;
                if (hit.block == AIR) {
                    // The lake: a mirror with ripples, less so when looked at from above.
                    double scale = 1 / (1 + t * .012), wave = .030 * scale + .006;
                    double nx = (noise(px * 1.1, pz * 2.6, 31) - .5) * 2 * wave + (noise(px * 4.1, pz * 7.7, 32) - .5) * wave, nz = (noise(px * .9, pz * 2.9, 33) - .5) * 3 * wave;
                    double nl = 1 / Math.sqrt(nx * nx + 1 + nz * nz), dot = (dx * nx + dy + dz * nz) * nl;
                    double fresnel = .04 + .96 * Math.pow(1 - Math.min(1, Math.abs(dot)), 4.2);
                    if (random.nextDouble() > fresnel) {
                        for (int i = 0; i < 3; i++) color[i] += through[i] * (i == 0 ? .020 : i == 1 ? .040 : .062);
                        return color;
                    }
                    dx -= 2 * dot * nx * nl; dy -= 2 * dot * nl; dz -= 2 * dot * nz * nl;
                    if (dy < .001) dy = .001;
                    ox = px; oy = py + 1e-4; oz = pz;
                    mirrored = true;
                    continue;
                }
                if (hit.block == GLASS || hit.block == LANTERN) {
                    double glow = hit.block == GLASS ? 3.1 : 6.5;
                    double u = (hit.axis == 0 ? pz - hit.z : px - hit.x) * 16, v = (py - hit.y) * 16;
                    if (hit.block == GLASS && (u < 1 || u > 15 || v < 1 || v > 15 || Math.abs(u - 8) < .5)) glow *= .12;
                    color[0] += through[0] * glow; color[1] += through[1] * glow * .52; color[2] += through[2] * glow * .15;
                    return color;
                }
                texture(hit, px, py, pz, tmp);
                boolean leaf = hit.block >= SPRUCE && hit.block != FENCE;
                for (int i = 0; i < 3; i++) through[i] *= tmp[i];
                double nx = hit.axis == 0 ? hit.sign : 0, ny = hit.axis == 1 ? hit.sign : 0, nz = hit.axis == 2 ? hit.sign : 0;
                ox = px + nx * 1e-4; oy = py + ny * 1e-4; oz = pz + nz * 1e-4;
                // Light of the sun. Leaves let some of it through, which is what makes them glow against it.
                double sx = SUN[0] + (random.nextDouble() - .5) * .03, sy = SUN[1] + (random.nextDouble() - .5) * .03, sz = SUN[2];
                double facing = nx * sx + ny * sy + nz * sz;
                double got = leaf ? .19 + .45 * Math.max(0, facing) : Math.max(0, facing);
                if (got > 0) {
                    double free = leaf ? reach(px + sx * .02, py + sy * .02, pz + sz * .02, sx, sy, sz) : reach(ox, oy, oz, sx, sy, sz);
                    for (int i = 0; i < 3; i++) color[i] += through[i] * got * free * SUNLIGHT[i] * .55;
                }
                if (bounce == 3 || Math.max(through[0], Math.max(through[1], through[2])) < .01) return color;
                // On in a direction that matte surfaces prefer.
                double a = random.nextDouble() * Math.PI * 2, r2 = random.nextDouble(), r = Math.sqrt(r2), up = Math.sqrt(1 - r2), ca = Math.cos(a) * r, sa = Math.sin(a) * r;
                if (hit.axis == 0) { dx = nx * up; dy = ca; dz = sa; } else if (hit.axis == 1) { dx = ca; dy = ny * up; dz = sa; } else { dx = ca; dy = sa; dz = nz * up; }
            }
            return color;
        }
        private boolean mirrored;

        /** How much light passes: leaves dim it, everything else stops it. */
        private double reach(double x, double y, double z, double dx, double dy, double dz) {
            double light = 1, from = 1e-3;
            for (int i = 0; i < 7; i++) {
                if (!hit(x, y, z, dx, dy, dz, from, 1e9, false, blocked)) return light;
                if (blocked.block < SPRUCE || blocked.block == FENCE) return 0;
                light *= .58;
                from = blocked.t + .35;
            }
            return 0;
        }

        /** Warm air between the viewer and what is seen, brighter where the sun gets through. */
        private void air(double ox, double oy, double oz, double dx, double dy, double dz, double t) {
            double toward = Math.max(0, dx * SUN[0] + dy * SUN[1] + dz * SUN[2]), keep = haze(t);
            double at = Math.sqrt(random.nextDouble()) * t;
            double free = reach(ox + dx * at, oy + dy * at, oz + dz * at, SUN[0], SUN[1], SUN[2]);
            double shine = free * (.20 + .95 * Math.pow(toward, 12) + 1.9 * Math.pow(toward, 70));
            double[] calm = {.20, .105, .15}, warm = {1.0, .46, .16};
            for (int i = 0; i < 3; i++) {
                color[i] += through[i] * (1 - keep) * (calm[i] + warm[i] * shine);
                through[i] *= keep;
            }
        }
    }

    // ---- pictures --------------------------------------------------------------------------------------------------------------

    private void layer(int index, int width, int height, int samples, Path out) throws Exception {
        float[] light = new float[width * height * 3], cover = new float[width * height];
        double from = FROM[index], to = TO[index];
        double cosTilt = Math.cos(TILT), sinTilt = Math.sin(TILT);
        IntStream.range(0, height).parallel().forEach(row -> {
            Tracer tracer = new Tracer(row * 7919L + index);
            for (int column = 0; column < width; column++) {
                double r = 0, g = 0, b = 0;
                int seen = 0;
                for (int s = 0; s < samples; s++) {
                    double px = (column + (s % 8 + tracer.random.nextDouble()) / 8) / width * 2 - 1, py = 1 - (row + tracer.random.nextDouble()) / height * 2;
                    double vx = px * LENS, vy = py * LENS * height / width + .02;
                    double dy = vy * cosTilt + sinTilt, dz = cosTilt - vy * sinTilt, l = 1 / Math.sqrt(vx * vx + dy * dy + dz * dz);
                    // The cuts are flat, across the line of sight.
                    double near = from / (dz * l), end = to / (dz * l);
                    double[] c = tracer.trace(EYE_X, EYE_Y, EYE_Z, vx * l, dy * l, dz * l, near, end);
                    if (!tracer.opaque) continue;
                    seen++;
                    // Keeps single bright paths from leaving specks.
                    r += Math.min(c[0], 9); g += Math.min(c[1], 9); b += Math.min(c[2], 9);
                }
                int at = row * width + column;
                cover[at] = (float) seen / samples;
                if (seen > 0) { light[at * 3] = (float) (r / seen); light[at * 3 + 1] = (float) (g / seen); light[at * 3 + 2] = (float) (b / seen); }
            }
        });
        BufferedImage picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), mask = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        boolean clear = to < 1e8;
        if (clear) spread(light, cover, width, height);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int at = y * width + x;
            picture.setRGB(x, y, tone(light[at * 3]) << 16 | tone(light[at * 3 + 1]) << 8 | tone(light[at * 3 + 2]));
            mask.getRaster().setSample(x, y, 0, Math.round(cover[at] * 255));
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam quality = writer.getDefaultWriteParam();
        quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        quality.setCompressionQuality(.86f);
        Path target = out.resolve(NAMES[index] + ".jpg");
        Files.deleteIfExists(target); // The stream would leave the end of a longer file.
        try (var file = ImageIO.createImageOutputStream(target.toFile())) {
            writer.setOutput(file);
            writer.write(null, new IIOImage(picture, null, null), quality);
        }
        if (clear) ImageIO.write(mask, "png", out.resolve(NAMES[index] + "-mask.png").toFile());
    }

    /** Continues the colours of a layer into its clear parts, so that no other colour shows at its edges. */
    private static void spread(float[] light, float[] cover, int width, int height) {
        if (width < 2 || height < 2) return;
        int w = (width + 1) / 2, h = (height + 1) / 2;
        float[] small = new float[w * h * 3], weight = new float[w * h];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int at = y * width + x, to = y / 2 * w + x / 2;
            for (int i = 0; i < 3; i++) small[to * 3 + i] += light[at * 3 + i] * cover[at];
            weight[to] += cover[at];
        }
        for (int i = 0; i < weight.length; i++) if (weight[i] > 0) { for (int k = 0; k < 3; k++) small[i * 3 + k] /= weight[i]; weight[i] = Math.min(1, weight[i]); }
        float[] kept = weight.clone();
        spread(small, weight, w, h);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int at = y * width + x;
            if (cover[at] > 0) continue;
            int from = y / 2 * w + x / 2;
            for (int i = 0; i < 3; i++) light[at * 3 + i] = small[from * 3 + i];
        }
        System.arraycopy(kept, 0, weight, 0, kept.length);
    }

    private static int tone(double light) {
        double x = light * .72, y = x * (2.51 * x + .03) / (x * (2.43 * x + .59) + .14);
        return (int) Math.round(255 * Math.pow(Math.min(1, Math.max(0, y)), 1 / 2.2));
    }

    // ---- what moves in front of it -----------------------------------------------------------------------------------------------

    private static final String[] MAPLE_LEAF = {
        "........#.......",
        ".......###......",
        "..#....###...#..",
        "..##..#####.##..",
        "..############..",
        ".#..#########..#",
        ".##############.",
        "..#############.",
        "...###########..",
        ".....#######....",
        "...###########..",
        "....###.#.###...",
        ".......##.......",
        ".......#........",
        "......##........",
        ".....##........."};
    private static final String[] ROUND_LEAF = {
        "................",
        "..........###...",
        ".......#######..",
        ".....#########..",
        "....##########..",
        "...###########..",
        "...###########..",
        "..###########...",
        "..###########...",
        "..##########....",
        "..#########.....",
        "...######.......",
        "..##............",
        ".##.............",
        "................",
        "................"};

    /** Four square pictures in a row: three leaves with visible pixels, as in a block world, and a soft round light. */
    private static void sprites(Path out) throws Exception {
        int cell = 64, dot = cell / 16;
        BufferedImage image = new BufferedImage(cell * 4, cell, BufferedImage.TYPE_INT_ARGB);
        int[] colors = {0xD9480F, 0xF08C1A, 0xA8240C};
        for (int leaf = 0; leaf < 3; leaf++) {
            String[] shape = leaf == 1 ? ROUND_LEAF : MAPLE_LEAF;
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                if (shape[y].charAt(x) != '#') continue;
                boolean edge = y == 15 || x == 15 || shape[y + 1].charAt(x) != '#' || shape[y].charAt(x + 1) != '#', vein = x == 8 || Math.abs(x - 8) == Math.abs(y - 9);
                double light = (edge ? .72 : vein ? 1.22 : 1) * (.93 + .14 * (hash(x, y, leaf) % 100) / 100);
                int color = 0xFF;
                for (int shift = 16; shift >= 0; shift -= 8) color = color << 8 | (int) Math.min(255, (colors[leaf] >> shift & 0xFF) * light);
                for (int i = 0; i < dot * dot; i++) image.setRGB(leaf * cell + x * dot + i % dot, y * dot + i / dot, color);
            }
        }
        for (int y = 0; y < cell; y++) for (int x = 0; x < cell; x++) {
            double r = Math.hypot(x + .5 - cell / 2.0, y + .5 - cell / 2.0) / (cell / 2.0 - 1), core = Math.exp(-r * r * 9), glow = Math.max(0, 1 - r);
            double alpha = Math.min(1, core * .75 + glow * glow * .45);
            image.setRGB(cell * 3 + x, y, (int) Math.round(alpha * 255) << 24 | 0xFF0000 | (int) (178 + 62 * core) << 8 | (int) (92 + 110 * core));
        }
        ImageIO.write(image, "png", out.resolve("sprites.png").toFile());
    }

    // ---- numbers ---------------------------------------------------------------------------------------------------------------

    private static double noise(double x, double y, int seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        double a = hash(ix, iy, seed) % 4096 / 4095.0, b = hash(ix + 1, iy, seed) % 4096 / 4095.0, c = hash(ix, iy + 1, seed) % 4096 / 4095.0, d = hash(ix + 1, iy + 1, seed) % 4096 / 4095.0;
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
    }

    private static int hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ h >>> 13) * 1103515245;
        h = (h ^ h >>> 15) * 1597334677;
        return (h ^ h >>> 16) & 0x7FFFFFFF;
    }

    private static double smooth(double a, double b, double x) { double t = Math.min(1, Math.max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t); }
    private static int clamp(int i, int size) { return i < 0 ? 0 : i >= size ? size - 1 : i; }
    private static void set(double[] c, double r, double g, double b) { c[0] = r; c[1] = g; c[2] = b; }
    private static double[] unit(double x, double y, double z) { double l = Math.sqrt(x * x + y * y + z * z); return new double[] {x / l, y / l, z / l}; }
}
