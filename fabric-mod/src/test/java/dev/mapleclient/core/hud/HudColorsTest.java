package dev.mapleclient.core.hud;

import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.theme.Brand;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class HudColorsTest {
    @Test void everyNameMapsToADistinctOpaqueColour() {
        HashSet<Integer> seen = new HashSet<Integer>();
        for (String name : HudColors.NAMES) {
            int argb = HudColors.argb(name);
            assertEquals(0xFF, argb >>> 24, name + " is opaque");
            assertTrue(seen.add(argb), name + " is distinct");
        }
        assertEquals(HudColors.NAMES.size(), seen.size());
    }

    @Test void whiteIsTheDefaultAndUnknownNamesAreWhite() {
        assertEquals(0xFFFFFFFF, HudColors.argb(HudColors.WHITE));
        assertEquals(0xFFFFFFFF, HudColors.argb("Chartreuse"));
        assertEquals(0xFFFFFFFF, HudColors.argb(null));
        assertEquals("#FFFFFF", HudColors.setting().defaultValue());
    }

    @Test void theBrandColourIsOffered() {
        assertEquals(Brand.MAIN, HudColors.argb("Maple"));
    }

    @Test void settingAcceptsAnyHexColourAndOldNames() {
        Setting s = HudColors.setting();
        assertEquals("color", s.key());
        assertEquals("#FF5A5A", s.normalize("Red"));
        assertEquals("#FF0000", s.normalize("#ff0000"));
        assertEquals("#FFFFFF", s.normalize("FF0000"), "a value without the # is not a colour");
    }
}
