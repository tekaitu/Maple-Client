package dev.mapleclient.core.pack;

import dev.mapleclient.core.config.MapleConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PackOrganizerTest {
    @TempDir Path dir;
    private int asked;

    /** Packs written as "name@time". */
    private final PackOrganizerMod.Packs<String> game = new PackOrganizerMod.Packs<String>() {
        @Override public String name(String pack) { return pack.split("@")[0]; }
        @Override public long time(String pack) { asked++; return Long.parseLong(pack.split("@")[1]); }
    };

    @Test void sortsByNameAndTimeAndTheButtonGoesThroughAll() {
        MapleConfig c = MapleConfig.get(dir);
        PackOrganizerMod mod = new PackOrganizerMod(true);
        List<String> packs = Arrays.asList("Pack 10@3", "faithful@1", "! \u00A7bPack 2@2", "Alpha@3");
        mod.setEnabled(c, false);
        assertEquals(packs, mod.sorted(c, packs, game), "off");
        mod.setEnabled(c, true);
        assertEquals("Sort: Newest", mod.button(c));
        assertEquals(Arrays.asList("Alpha@3", "Pack 10@3", "! \u00A7bPack 2@2", "faithful@1"), mod.sorted(c, packs, game), "the same time goes by name");
        assertEquals(4, asked, "the disk is asked once for each pack");
        mod.next(c);
        assertEquals("Sort: Oldest", mod.button(c));
        assertEquals(Arrays.asList("faithful@1", "! \u00A7bPack 2@2", "Alpha@3", "Pack 10@3"), mod.sorted(c, packs, game));
        mod.next(c);
        assertEquals(Arrays.asList("Alpha@3", "faithful@1", "! \u00A7bPack 2@2", "Pack 10@3"), mod.sorted(c, packs, game));
        mod.next(c);
        assertEquals("Sort: Z to A", mod.button(c));
        assertEquals(Arrays.asList("Pack 10@3", "! \u00A7bPack 2@2", "faithful@1", "Alpha@3"), mod.sorted(c, packs, game));
        mod.next(c);
        assertEquals("Sort: Newest", mod.button(c));
    }

    @Test void comparesNumbersAsNumbers() {
        assertTrue(PackOrganizerMod.compareNames("v9", "v10") < 0);
        assertTrue(PackOrganizerMod.compareNames("v1.9", "v1.10") < 0);
        assertTrue(PackOrganizerMod.compareNames("16x", "128x") < 0);
        assertTrue(PackOrganizerMod.compareNames("a", "ab") < 0);
        assertEquals(0, PackOrganizerMod.compareNames("007", "7"));
        assertEquals(0, PackOrganizerMod.compareNames("0", "00"));
        assertTrue(PackOrganizerMod.compareNames("99999999999999999999", "100000000000000000000") < 0, "longer than any number type");
    }

    @Test void findsPacksByAnyPartOfTheirName() {
        assertTrue(PackOrganizerMod.matches("\u00A7bBare \u00A7lBones", "bare bon"));
        assertTrue(PackOrganizerMod.matches("Anything", "  "));
        assertFalse(PackOrganizerMod.matches("Faithful", "bones"));
    }
}
