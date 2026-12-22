package dev.mapleclient.client.asset;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AssetManagerSecurityTest {
    @Test void installedAssetDigestStreamsAndMatchesSha256() throws Exception {
        byte[] bytes = "maple-streamed-asset".repeat(10_000).getBytes(StandardCharsets.UTF_8);
        String expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertEquals(expected, AssetManager.sha256(new ByteArrayInputStream(bytes)));
    }

    @Test void acceptsCategoryScopedImageAndFontPaths() {
        assertDoesNotThrow(() -> AssetManager.validateRelativePath("icons/maple-mark.png"));
        assertDoesNotThrow(() -> AssetManager.validateRelativePath("fonts/inter-regular.ttf"));
    }

    @Test void rejectsTraversalAndAbsolutePaths() {
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("icons/../outside.png"));
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("/icons/mark.png"));
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("icons\\mark.png"));
    }

    @Test void rejectsExecutableArchivesAndUnknownCategories() {
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("fonts/payload.jar"));
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("textures/archive.zip"));
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("scripts/start.png"));
    }

    @Test void rejectsUnsupportedExtensions() {
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("icons/asset.svg"));
        assertThrows(IOException.class, () -> AssetManager.validateRelativePath("backgrounds/asset.bin"));
    }
}

