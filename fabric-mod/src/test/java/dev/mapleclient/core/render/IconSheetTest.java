package dev.mapleclient.core.render;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconSheetTest {
    @Test
    void theVectorFileListsTheIconsInTheSameOrder() throws Exception {
        Map<Integer, String> names = new HashMap<>();
        for (var field : Icons.class.getFields()) {
            if (!List.of("COLUMNS", "ROWS", "COUNT").contains(field.getName())) names.put(field.getInt(null), field.getName());
        }

        List<String> drawn = new ArrayList<>();
        Matcher group = Pattern.compile("<g id=\"([a-z_]+)\"").matcher(Files.readString(Path.of("tools/icons/icons.svg")));
        while (group.find()) drawn.add(group.group(1).toUpperCase(Locale.ROOT));
        assertEquals(Icons.COUNT, drawn.size());
        for (int i = 0; i < drawn.size(); i++) assertEquals(names.get(i), drawn.get(i), "icon " + i);
    }

    @Test
    void everyIconIsDrawnAndStaysInsideItsCell() throws Exception {
        IconSheet sheet = sheet();
        for (int icon = 0; icon < Icons.COUNT; icon++) {
            int size = 96, solid = 0;
            int[] argb = sheet.image(icon, size);
            for (int i = 0; i < argb.length; i++) {
                int x = i % size, y = i / size, alpha = argb[i] >>> 24;
                if (alpha > 200) solid++;
                boolean edge = x == 0 || y == 0 || x == size - 1 || y == size - 1;
                assertFalse(edge && alpha > 64, "icon " + icon + " is cut off at " + x + ", " + y);
            }
            assertTrue(solid > size * size / 20, "icon " + icon + " is nearly empty: " + solid);
        }
    }

    @Test
    void anUnknownIconIsEmpty() throws Exception {
        assertArrayEquals(new int[64], sheet().image(Icons.COUNT, 8));
        assertArrayEquals(new int[64], sheet().image(-1, 8));
        assertThrows(IllegalArgumentException.class, () -> new IconSheet(new int[64 * 64], 64, 64));
    }

    @Test
    void everyModHasAnIconOfItsOwn() throws Exception {
        assertTrue(modIcons().size() > 45, "found only " + modIcons().size() + " mods");
    }

    /** @return the files of the mods by the name of their icon */
    private static Map<String, String> modIcons() throws IOException {
        Map<String, String> owners = new HashMap<>();
        try (var files = Files.walk(Path.of("src/core/java/dev/mapleclient/core"))) {
            for (Path file : files.filter(f -> f.toString().endsWith("Mod.java") || f.endsWith("InfoWidgets.java")).sorted().toList()) {
                Matcher icon = Pattern.compile("(?:int icon\\(\\) \\{ return |super\\(\"[^\\n]*?)Icons\\.([A-Z_]+)").matcher(Files.readString(file));
                while (icon.find()) {
                    String other = owners.put(icon.group(1), file.getFileName().toString());
                    assertEquals(null, other, "Icons." + icon.group(1) + " is used by " + file.getFileName() + " too");
                }
            }
        }
        return owners;
    }

    @Test
    void everyModHasALargeIconInTwoInks() throws Exception {
        String drawn = Files.readString(Path.of("tools/icons/mod-icons.svg"));
        ModIcons icons = new ModIcons(Runnable::run);
        int found = 0;
        for (var field : Icons.class.getFields()) {
            if (!drawn.contains("<g id=\"" + field.getName().toLowerCase(Locale.ROOT) + "\"")) continue;
            int icon = field.getInt(null), size = 72, lines = 0, details = 0;
            int[] line = icons.image(ModIcons.LINES + icon, size), detail = icons.image(ModIcons.DETAILS + icon, size);
            for (int i = 0; i < line.length; i++) {
                int a = line[i] >>> 24, b = detail[i] >>> 24, x = i % size, y = i / size;
                assertTrue(a + b <= 257, field.getName() + ": the inks overlap at " + x + ", " + y);
                boolean edge = x == 0 || y == 0 || x == size - 1 || y == size - 1;
                assertFalse(edge && a + b > 64, field.getName() + " is cut off at " + x + ", " + y);
                if (a > 200) lines++;
                if (b > 60) details++;
            }
            assertTrue(lines > size * size / 40, field.getName() + " has hardly any lines: " + lines);
            assertTrue(details > size * size / 100, field.getName() + " has hardly any details: " + details);
            found++;
        }
        assertEquals(found, drawn.split("<g id=").length - 1, "every large icon needs a small one of the same name");
        for (String mod : modIcons().keySet()) assertTrue(drawn.contains("<g id=\"" + mod.toLowerCase(Locale.ROOT) + "\""), "no large icon for Icons." + mod);
    }

    @Test
    void aLargeIconIsReadAsideOnceForBothInks() {
        List<Runnable> work = new ArrayList<>();
        ModIcons icons = new ModIcons(work::add);
        int lines = ModIcons.LINES + Icons.GAUGE, details = ModIcons.DETAILS + Icons.GAUGE;
        assertEquals(null, icons.image(lines, 40));
        assertEquals(null, icons.image(details, 40));
        assertEquals(1, work.size());
        work.remove(0).run();
        assertEquals(1600, icons.image(details, 40).length);
        assertEquals(1600, icons.image(lines, 40).length);
        assertEquals(0, work.size());
        assertEquals(null, icons.image(lines, 40), "a taken picture is not kept");
        ModIcons direct = new ModIcons(Runnable::run);
        assertEquals(0, direct.image(ModIcons.LINES + Icons.CLOSE, 40).length, "an icon without a large picture");
        assertFalse(ModIcons.isLarge(Icons.CLOSE) || ModIcons.isLarge(ModIcons.LINES + Icons.COUNT) || ModIcons.isLarge(ModIcons.DETAILS - 1));
    }

    @Test
    void resizingKeepsColorAndCoverage() {
        int[] half = {0xFFFF0000, 0x00000000, 0xFFFF0000, 0x00000000};
        assertArrayEquals(new int[] {0x80FF0000}, ImageScaler.resize(half, 2, 2, 1, 1), "transparent pixels must not darken the color");
        int[] solid = new int[9];
        Arrays.fill(solid, 0xFF336699);
        int[] larger = new int[25];
        Arrays.fill(larger, 0xFF336699);
        assertArrayEquals(larger, ImageScaler.resize(solid, 3, 3, 5, 5));
    }

    @Test
    void imagesNeverOverlapInTheSharedTexture() {
        ShelfPacker packer = new ShelfPacker(64);
        boolean[] used = new boolean[64 * 64];
        int placed = 0;
        for (int size = 5; packer.place(size, size); size = 5 + (size * 7) % 13, placed++) {
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                int at = (packer.y() + y) * 64 + packer.x() + x;
                assertFalse(used[at], "overlap at image " + placed);
                used[at] = true;
            }
        }
        assertTrue(placed > 15, "only " + placed + " images fit");
        packer.clear();
        assertTrue(packer.place(64, 64));
        assertFalse(packer.place(1, 1));
        assertThrows(IllegalArgumentException.class, () -> packer.place(65, 1));
    }

    private static IconSheet sheet() throws IOException {
        try (InputStream in = IconSheetTest.class.getResourceAsStream("/assets/maple_core/" + IconSheet.PATH)) {
            assertNotNull(in);
            BufferedImage image = ImageIO.read(in);
            return new IconSheet(image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()), image.getWidth(), image.getHeight());
        }
    }
}
