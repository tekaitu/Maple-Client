package dev.mapleclient.core.identity;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class NameMarksTest {
    private static final Path FONT = Path.of("src/main/resources/assets/maple_core/font"), TEXTURES = Path.of("src/main/resources/assets/maple_core/textures/font");

    @Test void thePictureFitsTheSizeOnTheScreen() {
        assertEquals(9, NameMarks.height(NameMarks.size(9)));
        assertEquals(18, NameMarks.height(NameMarks.size(18)));
        assertEquals(27, NameMarks.height(NameMarks.size(27)));
        assertEquals(36, NameMarks.height(NameMarks.size(36)));
        assertEquals(9, NameMarks.height(NameMarks.size(0)));
        assertEquals(64, NameMarks.height(NameMarks.size(500)));
        for (int i = 1; i < NameMarks.sizes(); i++) assertTrue(NameMarks.height(i) > NameMarks.height(i - 1));
    }

    /** The colours of the leaves in the owner's files, one for each role. */
    @Test void everyRoleHasTheLeafInItsOwnColour() throws Exception {
        int[] colours = {0xDF4E0F, 0xB80000, 0x627BEC, 0xE4DF75, 0x74E7D0, 0x5FF173, 0x905BBE, 0x7B00B7, 0xFF75DD, 0x966E00};
        var sheet = ImageIO.read(TEXTURES.resolve("marks_64.png").toFile());
        for (MapleRank rank : MapleRank.values()) {
            assertEquals(0xFF000000 | colours[rank.ordinal()], rank.argb(), rank.id());
            for (int y = 0; y < 64; y++) for (int x = 0; x < 63; x++)
                assertEquals(sheet.getRGB(x, y) >>> 24, sheet.getRGB(rank.ordinal() * 64 + x, y) >>> 24, "one shape for all, " + rank.id());
        }
    }

    @Test void theTeamsLeadersAndHelpersShareALeaf() {
        assertEquals(MapleRank.ADMIN, MapleRank.fromWire("owner", false, true));
        assertEquals(MapleRank.ADMIN, MapleRank.fromWire("manager", false, true));
        assertEquals(MapleRank.MODERATION, MapleRank.fromWire("helper", false, true));
    }

    /** The order of the ranks, the characters of the fonts and the pictures belong together: `java tools/IconSheet.java` writes both files. */
    @Test void everySheetHasAPlaceForEveryMark() throws Exception {
        StringBuilder characters = new StringBuilder();
        for (MapleRank rank : MapleRank.values()) characters.append(String.format("\\uE%03X", rank.glyphChar() - 0xE000));
        for (int i = 0; i < NameMarks.sizes(); i++) {
            int height = NameMarks.height(i);
            var sheet = ImageIO.read(TEXTURES.resolve("marks_" + height + ".png").toFile());
            assertEquals(height, sheet.getHeight());
            assertEquals(height * NameMarks.COUNT, sheet.getWidth());
            for (int mark = 0; mark < NameMarks.COUNT; mark++) {
                int solid = 0;
                for (int at = 0; at < height * height; at++) if (sheet.getRGB(mark * height + at % height, at / height) >>> 24 > 200) solid++;
                assertTrue(solid > height * height / 6, "mark " + mark + " at " + height);
                boolean last = false;
                for (int y = 0; y < height; y++) last |= sheet.getRGB((mark + 1) * height - 1, y) >>> 24 != 0;
                assertTrue(last, "Minecraft measures a mark by its last column that isn't empty");
            }
            String font = Files.readString(FONT.resolve("marks_" + height + ".json"));
            assertTrue(font.contains("marks_" + height + ".png") && font.contains("\"" + characters + "\""), font);
        }
    }
}
