package dev.mapleclient.client.asset;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.nio.ByteBuffer;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssetCatalogTest {
    @Test void everyManifestAssetHasMatchingBundledFallbackAndChecksum() throws Exception {
        JsonObject manifest;
        try (InputStream input = getClass().getResourceAsStream("/assets/maple_core/asset-manifest.json")) {
            assertNotNull(input, "bundled fallback manifest");
            manifest = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
        assertEquals(1, manifest.get("manifestVersion").getAsInt());
        JsonArray entries = manifest.getAsJsonArray("assets");
        assertEquals(15, entries.size());
        Set<String> seenIds = new HashSet<>();
        Map<String, byte[]> bundled = new HashMap<>();
        for (var entry : entries) {
            JsonObject asset = entry.getAsJsonObject();
            String id = asset.get("id").getAsString();
            seenIds.add(id);
            String relativePath = asset.get("path").getAsString();
            AssetManager.validateRelativePath(relativePath);
            assertTrue(asset.get("url").getAsString().startsWith("https://raw.githubusercontent.com/tekaitu/Maple-Client/main/assets/maple-client/v1/"));
            byte[] bytes;
            String fallbackPath = "/assets/maple_core/external/" + AssetManager.bundledResourcePath(id, relativePath);
            try (InputStream fallback = getClass().getResourceAsStream(fallbackPath)) {
                assertNotNull(fallback, "bundled fallback for " + relativePath);
                bytes = fallback.readAllBytes();
            }
            bundled.put(id, bytes);
            assertEquals(asset.get("size").getAsLong(), bytes.length, "manifest size for " + relativePath);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            assertEquals(asset.get("sha256").getAsString(), hash, "manifest checksum for " + relativePath);
        }
        assertTrue(seenIds.contains("featured-card"));
        assertTrue(seenIds.contains("empty-servers"));
        assertTrue(seenIds.contains("empty-social"));
        assertPngSize(bundled.get("maple-icons"), 1024, 256);
        assertPngSize(bundled.get("maple-icons-2x"), 2048, 512);
        assertPngSize(bundled.get("maple-icons-4x"), 4096, 1024);
    }

    private static void assertPngSize(byte[] png, int width, int height) {
        assertNotNull(png);
        assertTrue(png.length >= 24, "PNG header is complete");
        assertEquals(width, ByteBuffer.wrap(png, 16, 4).getInt(), "PNG width");
        assertEquals(height, ByteBuffer.wrap(png, 20, 4).getInt(), "PNG height");
    }

    @Test void optionalAssetFallbackIdentifiersExistEvenWhenDiskFileIsMissing(@TempDir Path tempGameDir) {
        AssetManager manager = AssetManager.get(tempGameDir);
        assertNull(manager.installed("featured-card"));
        assertFalse(MapleAssetTextures.fallbackId("featured-card").getPath().isEmpty());
        assertFalse(MapleAssetTextures.fallbackId("empty-servers").getPath().isEmpty());
        assertFalse(MapleAssetTextures.fallbackId("empty-social").getPath().isEmpty());
        assertEquals("external/icons/ui-symbols-2x.png", MapleAssetTextures.fallbackId("maple-icons-2x").getPath());
        assertEquals("external/icons/ui-symbols-4x.png", MapleAssetTextures.fallbackId("maple-icons-4x").getPath());
        assertNotNull(MapleAssetTextures.serverIconKey("play.example.org:25565", new byte[] { 1, 2, 3 }));
    }
}
