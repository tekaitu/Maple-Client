package dev.mapleclient.core.i18n;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MapleLanguageTest {
    @AfterEach
    void resetLanguage() {
        MapleLanguage.setActive("en");
    }

    @Test
    void normalizesSupportedAndFallbackLanguages() {
        assertEquals("en", MapleLanguage.normalize(null));
        assertEquals("en", MapleLanguage.normalize(""));
        assertEquals("en", MapleLanguage.normalize("de-DE"));
        assertEquals("es", MapleLanguage.normalize("es"));
        assertEquals("es", MapleLanguage.normalize("es-MX"));
        assertEquals("ar", MapleLanguage.normalize("AR_EG"));
        assertEquals("pt", MapleLanguage.normalize("pt-BR"));
        assertEquals("fr", MapleLanguage.normalize("fr_CA"));
    }

    @Test
    void everySupportedLocaleContainsAllKeysAndNonEmptyValues() {
        Set<String> baseKeys = MapleLanguage.keys();
        assertFalse(baseKeys.isEmpty());
        for (String code : MapleLanguage.SUPPORTED_CODES) {
            for (String key : baseKeys) {
                assertTrue(MapleLanguage.hasKey(code, key), "Missing key " + key + " in locale " + code);
                String val = MapleLanguage.trFor(code, key);
                assertNotNull(val);
                assertFalse(val.trim().isEmpty(), "Empty value for key " + key + " in locale " + code);
            }
        }
    }

    @Test
    void preservesBrandNamesAndSupportsArabicRtlFlag() {
        MapleLanguage.setActive("ar");
        assertTrue(MapleLanguage.isRtl());
        assertTrue(MapleLanguage.tr("social.limitReachedUpgrade").contains("Maple+"));
        assertTrue(MapleLanguage.tr("overview.signInLauncher").contains("Microsoft"));
        assertTrue(MapleLanguage.tr("overview.playtimeNote").contains("Maple Launcher"));

        MapleLanguage.setActive("fr");
        assertFalse(MapleLanguage.isRtl());
        assertEquals("Amis : 95 / 100", MapleLanguage.fmt("social.friendsLimitFree", 95, 100));
    }

    @Test
    void fallsBackToEnglishOrKeyWhenMissing() {
        MapleLanguage.setActive("es");
        assertEquals("nonexistent.sample.key", MapleLanguage.tr("nonexistent.sample.key"));
    }
}
