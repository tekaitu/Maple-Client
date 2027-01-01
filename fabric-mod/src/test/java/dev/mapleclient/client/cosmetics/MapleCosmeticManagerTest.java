package dev.mapleclient.client.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.cosmetics.CosmeticModel;
import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import dev.mapleclient.core.identity.MaplePlatformState;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

class MapleCosmeticManagerTest {
    private static final UUID SELF_ID = UUID.fromString("01234567-89ab-4def-8123-456789abcdef");
    private static final UUID BUDDY_ID = UUID.fromString("aaaaaaaa-1111-4222-8333-444455556666");
    private static final UUID UNVERIFIED_ID = UUID.fromString("bbbbbbbb-1111-4222-8333-444455556666");
    private static final UUID OFFLINE_V3_ID = UUID.nameUUIDFromBytes("OfflinePlayer:Hacker".getBytes(StandardCharsets.UTF_8));

    private static final byte[] VALID_PNG = new byte[] {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x10, 0x00, 0x00, 0x00, 0x10,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, (byte) 0xF3, (byte) 0xFF, 0x61,
        0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
        0x78, (byte) 0x9C, 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
        0x0D, 0x0A, 0x2D, (byte) 0xB4,
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82
    };

    private HttpServer server;

    @AfterEach
    void tearDown() {
        MapleCosmeticManager.resetForTesting();
        MaplePlatformState.clear();
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    void loadsVerifiedBbmodelAndTextureAsyncHandlesSwapUnequipAndSignOutCleanup(@TempDir Path tempDir) throws Exception {
        byte[] crownJson = sampleModelJson("Maple Crown", false).getBytes(StandardCharsets.UTF_8);
        String crownSha = sha256Hex(crownJson);
        byte[] wingsJson = sampleModelJson("Amber Wings", false).getBytes(StandardCharsets.UTF_8);
        String wingsSha = sha256Hex(wingsJson);
        String pngSha = sha256Hex(VALID_PNG);

        AtomicInteger crownHits = new AtomicInteger(0);
        AtomicInteger pngHits = new AtomicInteger(0);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/crown.bbmodel", ex -> {
            crownHits.incrementAndGet();
            sendBytes(ex, 200, "application/json", crownSha, crownJson);
        });
        server.createContext("/wings.bbmodel", ex ->
            sendBytes(ex, 200, "application/json", wingsSha, wingsJson)
        );
        server.createContext("/tex.png", ex -> {
            pngHits.incrementAndGet();
            sendBytes(ex, 200, "image/png", pngSha, VALID_PNG);
        });
        server.start();

        TestHost texBackend = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, texBackend, true);

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        MaplePlatformState.Cosmetic crown = new MaplePlatformState.Cosmetic(
            "hat-crown", "hats", "Maple Crown", baseUrl + "/tex.png",
            "bbmodel", "v1", baseUrl + "/crown.bbmodel", crownSha, pngSha
        );
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(crown)));

        // Non-blocking call returns immediately; background worker resolves asynchronously
        long t0 = System.nanoTime();
        List<MapleCosmeticManager.RenderableCosmetic> firstCall = MapleCosmeticManager.cosmeticsForPlayer(SELF_ID);
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue(elapsedMs < 150L);
        assertTrue(firstCall.isEmpty());

        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty());
        List<MapleCosmeticManager.RenderableCosmetic> loaded = MapleCosmeticManager.cosmeticsForPlayer(SELF_ID);
        assertEquals(1, loaded.size());
        assertEquals("hat-crown", loaded.get(0).id());
        assertEquals(CosmeticModel.Bone.HEAD, loaded.get(0).model().parts().get(0).bone);
        assertTrue(texBackend.active.contains(loaded.get(0).textureId()));
        assertTrue(Files.isRegularFile(tempDir.resolve(crownSha + ".bbmodel")));
        assertTrue(Files.isRegularFile(tempDir.resolve(pngSha + ".png")));

        // Verified remote buddy renders equipped wings while unverified & offline v3 UUID fail closed.
        MaplePlatformState.Cosmetic wings = new MaplePlatformState.Cosmetic(
            "wings-amber", "wings", "Amber Wings", baseUrl + "/tex.png",
            "bbmodel", "v1", baseUrl + "/wings.bbmodel", wingsSha, pngSha
        );
        MaplePlatformState.putVerifiedPlayers(Map.of(
            MaplePlatformState.normalizeUuid(BUDDY_ID.toString()),
            new MaplePlatformState.VerifiedPlayerProfile(
                BUDDY_ID.toString(), "Buddy", true, true, "plus", List.of(), List.of(wings)
            )
        ));
        MapleCosmeticManager.onSessionStateChanged();
        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(BUDDY_ID).isEmpty());
        assertEquals("wings-amber", MapleCosmeticManager.cosmeticsForPlayer(BUDDY_ID).get(0).id());
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(UNVERIFIED_ID).isEmpty());
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(OFFLINE_V3_ID).isEmpty());

        // Swap local player's cosmetic from crown to wings (replaces resolved item and triggers texture release of old hat).
        Identifier crownTexId = loaded.get(0).textureId();
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(wings)));
        MapleCosmeticManager.onSessionStateChanged();
        awaitCondition(3000, () -> {
            var cur = MapleCosmeticManager.cosmeticsForPlayer(SELF_ID);
            return cur.size() == 1 && "wings-amber".equals(cur.get(0).id());
        });
        assertTrue(texBackend.released.contains(crownTexId));

        // Unequip all cosmetics for local player -> stops returning cosmetics on local player while retaining buddy's wings.
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of()));
        MapleCosmeticManager.onSessionStateChanged();
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty());
        assertEquals(1, MapleCosmeticManager.cosmeticsForPlayer(BUDDY_ID).size());

        // Remote player also unequips wings -> GPU texture is released even before sign-out.
        MaplePlatformState.putVerifiedPlayers(Map.of(
            MaplePlatformState.normalizeUuid(BUDDY_ID.toString()),
            new MaplePlatformState.VerifiedPlayerProfile(
                BUDDY_ID.toString(), "Buddy", true, true, "plus", List.of(), List.of()
            )
        ));
        MapleCosmeticManager.onSessionStateChanged();
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(BUDDY_ID).isEmpty());
        assertEquals(0, MapleCosmeticManager.cachedResolvedCount());
        assertTrue(texBackend.active.isEmpty());

        // Re-equip on buddy and verify sign out / clear wipes all resolved cosmetics and releases all GPU textures.
        MaplePlatformState.putVerifiedPlayers(Map.of(
            MaplePlatformState.normalizeUuid(BUDDY_ID.toString()),
            new MaplePlatformState.VerifiedPlayerProfile(
                BUDDY_ID.toString(), "Buddy", true, true, "plus", List.of(), List.of(wings)
            )
        ));
        MapleCosmeticManager.onSessionStateChanged();
        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(BUDDY_ID).isEmpty());
        MaplePlatformState.clear();
        MapleCosmeticManager.onSessionStateChanged();
        assertEquals(0, MapleCosmeticManager.cachedResolvedCount());
        assertTrue(texBackend.active.isEmpty());
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(BUDDY_ID).isEmpty());

        // Subsequent launch with same tempDir hits SHA-256 verified disk cache without re-fetching crown over HTTP.
        int hitsBefore = crownHits.get();
        int pngHitsBefore = pngHits.get();
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(crown)));
        MapleCosmeticManager.onSessionStateChanged();
        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty());
        assertEquals(hitsBefore, crownHits.get());
        assertEquals(pngHitsBefore, pngHits.get());
    }

    @Test
    void compiledRuntimeModelUsesTheRuntimeReaderAndNeverTheBlockbenchReader(@TempDir Path tempDir) throws Exception {
        byte[] model = ("{\"format\":\"maple-model-v1\",\"version\":1,\"compilerVersion\":1,"
            + "\"sourceSha256\":\"" + "a".repeat(64) + "\",\"coordinateSystem\":\"maple-player-blocks-v1\","
            + "\"texture\":{\"id\":\"texture-0\",\"format\":\"image/png\",\"width\":16,\"height\":16},"
            + "\"parts\":[{\"id\":\"part-000\",\"bone\":\"head\",\"motion\":\"still\",\"hinge\":[0,0,0],\"corners\":["
            + "0,0,0,0,0,0,0,1, 0,1,0,1,0,0,0,1, 1,1,0,1,1,0,0,1, 1,1,0,1,1,0,0,1]}],"
            + "\"preserved\":{\"groups\":[],\"outliner\":[],\"animations\":[]}}").getBytes(StandardCharsets.UTF_8);
        String modelSha = sha256Hex(model);
        String textureSha = sha256Hex(VALID_PNG);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/compiled.maple-model-v1.json", ex -> sendBytes(ex, 200, "application/json", modelSha, model));
        server.createContext("/compiled.png", ex -> sendBytes(ex, 200, "image/png", textureSha, VALID_PNG));
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        TestHost texBackend = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, texBackend, true);
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(new MaplePlatformState.Cosmetic(
            "hat-runtime", "hats", "Compiled Hat", baseUrl + "/compiled.png", "maple-model-v1", "sha256:v1",
            baseUrl + "/compiled.maple-model-v1.json", modelSha, textureSha
        ))));

        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty());
        assertEquals(1, texBackend.runtimeReads.get());
        assertEquals(0, texBackend.legacyReads.get());
        assertTrue(Files.isRegularFile(tempDir.resolve(modelSha + ".maple-model-v1.json")));
        assertEquals(CosmeticModel.Bone.HEAD, MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).get(0).model().parts().get(0).bone);
    }

    @Test
    void publishedRuntimePackageSuppliesThePreviewAndNeverReadsLegacyCatalogUrls(@TempDir Path tempDir) throws Exception {
        byte[] model = "{\"format\":\"maple-model-v1\"}".getBytes(StandardCharsets.UTF_8);
        String modelSha = sha256Hex(model);
        String textureSha = sha256Hex(VALID_PNG);
        JsonObject modelRef = packageAsset("r2obj_11111111111111111111", "application/vnd.maple.model+json", "maple-model-v1", model.length, modelSha);
        JsonObject textureRef = packageAsset("r2obj_22222222222222222222", "image/png", null, VALID_PNG.length, textureSha);
        JsonObject part = new JsonObject();
        part.addProperty("id", "main");
        part.addProperty("modelAssetId", modelRef.get("id").getAsString());
        JsonArray textureIds = new JsonArray();
        textureIds.add(textureRef.get("id").getAsString());
        part.add("textureAssetIds", textureIds);
        part.addProperty("anchor", "head_top");
        JsonObject transform = new JsonObject();
        transform.addProperty("units", "model_pixel");
        transform.addProperty("coordinateSpace", "anchor_local");
        transform.add("pivot", vector(0, 0, 0));
        transform.add("position", vector(0, 1.5f, 0));
        transform.add("rotationDegrees", vector(0, 0, 0));
        transform.add("scale", vector(1, 1, 1));
        part.add("transform", transform);
        JsonObject render = new JsonObject();
        render.addProperty("layer", "cutout");
        render.addProperty("firstPerson", false);
        render.addProperty("thirdPerson", true);
        render.addProperty("multiplayer", true);
        render.addProperty("armorPolicy", "allow_under_armor");
        render.addProperty("priority", 0);
        part.add("render", render);
        JsonObject behavior = new JsonObject();
        behavior.addProperty("type", "static_attachment");
        part.add("behavior", behavior);
        JsonObject packageJson = new JsonObject();
        packageJson.addProperty("schema", "maple.cosmetic-package");
        packageJson.addProperty("schemaVersion", 1);
        packageJson.addProperty("cosmeticId", "hat-published");
        packageJson.addProperty("category", "headwear");
        packageJson.addProperty("subcategory", "head_top");
        packageJson.addProperty("packageVersion", "pending");
        JsonObject assets = new JsonObject();
        assets.add("model", modelRef);
        JsonArray textures = new JsonArray();
        textures.add(textureRef);
        assets.add("textures", textures);
        packageJson.add("assets", assets);
        JsonArray parts = new JsonArray();
        parts.add(part);
        packageJson.add("parts", parts);
        JsonObject variants = new JsonObject();
        JsonArray supportedModels = new JsonArray();
        supportedModels.add("classic"); supportedModels.add("slim");
        variants.add("supportedPlayerModels", supportedModels);
        packageJson.add("variants", variants);
        JsonObject compatibility = new JsonObject();
        JsonArray versions = new JsonArray(); versions.add("1.21.11");
        JsonArray capabilities = new JsonArray(); capabilities.add("anchor.head_top"); capabilities.add("behavior.static_attachment");
        compatibility.add("supportedMinecraftVersions", versions);
        compatibility.add("requiredCapabilities", capabilities);
        packageJson.add("compatibility", compatibility);
        JsonObject validation = new JsonObject();
        validation.addProperty("compilerVersion", 1);
        validation.addProperty("sourceSha256", "e".repeat(64));
        packageJson.add("validation", validation);
        String version = "sha256:" + canonicalPackageSha256(packageJson, true);
        packageJson.addProperty("packageVersion", version);
        String packageSha = canonicalPackageSha256(packageJson, false);

        TestHost testHost = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, testHost, true);
        AtomicInteger packageReads = new AtomicInteger();
        AtomicInteger assetReads = new AtomicInteger();
        MapleCosmeticManager.setRuntimePackageSourceForTesting(new MapleCosmeticManager.RuntimePackageSource() {
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.RuntimePackageResponse packageFor(String id) {
                packageReads.incrementAndGet();
                assertEquals("hat-published", id);
                return new dev.mapleclient.client.bridge.MapleBridgeClient.RuntimePackageResponse(
                    id, version, packageSha, packageJson, Map.of()
                );
            }
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.AssetDownloadResult asset(
                String id, String packageVersion, String assetId, String sha256
            ) {
                assetReads.incrementAndGet();
                assertEquals(version, packageVersion);
                byte[] bytes = assetId.equals(modelRef.get("id").getAsString()) ? model : VALID_PNG;
                String contentType = assetId.equals(modelRef.get("id").getAsString())
                    ? "application/vnd.maple.model+json" : "image/png";
                return new dev.mapleclient.client.bridge.MapleBridgeClient.AssetDownloadResult(
                    dev.mapleclient.client.bridge.MapleBridgeClient.AssetDownloadStatus.MODIFIED,
                    new dev.mapleclient.client.bridge.MapleBridgeClient.CachedAsset(bytes, sha256, null, contentType), null
                );
            }
        });
        MaplePlatformState.Cosmetic published = new MaplePlatformState.Cosmetic(
            "hat-published", "hats", "Published Hat", "http://127.0.0.1:1/old-texture.png", "bbmodel", "old",
            "http://127.0.0.1:1/old-model.bbmodel", "c".repeat(64), "d".repeat(64), null, version
        );
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(published)));

        Path firstPackageCache = tempDir.resolve("packages/hat-published/" + version.substring(7) + ".json");
        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty()
            && Files.isRegularFile(firstPackageCache), () ->
            "Timed out resolving published package: packageReads=" + packageReads.get()
                + ", assetReads=" + assetReads.get()
                + ", runtimePackageReads=" + testHost.runtimePackageReads.get()
                + ", runtimeReads=" + testHost.runtimeReads.get()
                + ", legacyReads=" + testHost.legacyReads.get()
                + ", inFlight=" + MapleCosmeticManager.inFlightCount()
                + ", failure=" + MapleCosmeticManager.failureReasonForTesting(published));
        var rendered = MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).get(0);
        assertEquals("hat-published", rendered.id());
        assertEquals("head_top", rendered.attachment().anchor());
        assertEquals(version, rendered.attachment().packageVersion());
        assertEquals(1, packageReads.get());
        assertEquals(2, assetReads.get());
        assertEquals(1, testHost.runtimePackageReads.get());
        assertEquals(0, testHost.runtimeReads.get());
        assertEquals(0, testHost.legacyReads.get());
        assertTrue(Files.isRegularFile(tempDir.resolve(modelSha + ".maple-model-v1.json")));
        assertTrue(Files.isRegularFile(tempDir.resolve(textureSha + ".png")));
        assertTrue(Files.isRegularFile(firstPackageCache));

        JsonObject updatedPackageJson = packageJson.deepCopy();
        updatedPackageJson.getAsJsonObject("validation").addProperty("sourceSha256", "f".repeat(64));
        String updatedVersion = "sha256:" + canonicalPackageSha256(updatedPackageJson, true);
        updatedPackageJson.addProperty("packageVersion", updatedVersion);
        String updatedPackageSha = canonicalPackageSha256(updatedPackageJson, false);
        assertNotEquals(version, updatedVersion);
        MaplePlatformState.Cosmetic updatedPublished = new MaplePlatformState.Cosmetic(
            "hat-published", "hats", "Published Hat", "http://127.0.0.1:1/old-texture.png", "bbmodel", "old",
            "http://127.0.0.1:1/old-model.bbmodel", "c".repeat(64), "d".repeat(64), null, updatedVersion
        );
        TestHost updatedHost = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, updatedHost, true);
        AtomicInteger updatedAssetReads = new AtomicInteger();
        MapleCosmeticManager.setRuntimePackageSourceForTesting(new MapleCosmeticManager.RuntimePackageSource() {
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.RuntimePackageResponse packageFor(String id) {
                assertEquals("hat-published", id);
                return new dev.mapleclient.client.bridge.MapleBridgeClient.RuntimePackageResponse(
                    id, updatedVersion, updatedPackageSha, updatedPackageJson, Map.of()
                );
            }
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.AssetDownloadResult asset(
                String id, String packageVersion, String assetId, String sha256
            ) {
                updatedAssetReads.incrementAndGet();
                fail("content-addressed assets should be reused across package revisions");
                return null;
            }
        });
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(updatedPublished)));
        Path updatedPackageCache = tempDir.resolve("packages/hat-published/" + updatedVersion.substring(7) + ".json");
        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty()
            && Files.isRegularFile(updatedPackageCache));
        assertEquals(1, updatedHost.runtimePackageReads.get());
        assertEquals(0, updatedAssetReads.get());
        assertTrue(Files.isRegularFile(updatedPackageCache));
        assertFalse(Files.exists(firstPackageCache), "a successful new revision should evict the old package envelope");

        TestHost offlineHost = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, offlineHost, true);
        AtomicInteger offlinePackageReads = new AtomicInteger();
        MapleCosmeticManager.setRuntimePackageSourceForTesting(new MapleCosmeticManager.RuntimePackageSource() {
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.RuntimePackageResponse packageFor(String id) throws IOException {
                offlinePackageReads.incrementAndGet();
                throw new IOException("offline");
            }
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.AssetDownloadResult asset(String id, String revision, String assetId, String sha) {
                fail("verified assets should already be cached");
                return null;
            }
        });
        awaitCondition(3000, () -> !MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty());
        assertEquals(1, offlinePackageReads.get());
        assertEquals(1, offlineHost.runtimePackageReads.get());

        TestHost revokedHost = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, revokedHost, true);
        MapleCosmeticManager.setRuntimePackageSourceForTesting(new MapleCosmeticManager.RuntimePackageSource() {
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.RuntimePackageResponse packageFor(String id) throws IOException {
                throw new dev.mapleclient.client.bridge.MapleBridgeClient.RuntimePackageFetchException(404);
            }
            @Override public dev.mapleclient.client.bridge.MapleBridgeClient.AssetDownloadResult asset(String id, String revision, String assetId, String sha) {
                fail("a revoked or unavailable package must not use cached assets");
                return null;
            }
        });
        awaitCondition(3000, () -> {
            MapleCosmeticManager.cosmeticsForPlayer(SELF_ID);
            return MapleCosmeticManager.isFailed(updatedPublished);
        }, () -> "Timed out waiting for the unavailable package to be rejected: "
            + MapleCosmeticManager.failureReasonForTesting(updatedPublished));
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty());
        assertEquals(0, revokedHost.runtimePackageReads.get());
    }

    private static String canonicalPackageSha256(JsonObject packageJson, boolean pendingVersion) throws Exception {
        JsonObject input = packageJson.deepCopy();
        if (pendingVersion) input.addProperty("packageVersion", "pending");
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonicalJson(input).getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder(64);
        for (byte value : digest) {
            result.append(Character.forDigit((value >> 4) & 0xf, 16));
            result.append(Character.forDigit(value & 0xf, 16));
        }
        return result.toString();
    }

    private static String canonicalJson(com.google.gson.JsonElement value) {
        if (value == null || value.isJsonNull() || value.isJsonPrimitive()) return String.valueOf(value);
        if (value.isJsonArray()) {
            java.util.ArrayList<String> items = new java.util.ArrayList<>();
            for (var item : value.getAsJsonArray()) items.add(canonicalJson(item));
            return "[" + String.join(",", items) + "]";
        }
        var object = value.getAsJsonObject();
        java.util.ArrayList<String> keys = new java.util.ArrayList<>(object.keySet());
        java.util.Collections.sort(keys);
        java.util.ArrayList<String> entries = new java.util.ArrayList<>(keys.size());
        for (String key : keys) entries.add(new com.google.gson.JsonPrimitive(key) + ":" + canonicalJson(object.get(key)));
        return "{" + String.join(",", entries) + "}";
    }

    private static JsonObject packageAsset(String id, String contentType, String format, int length, String sha256) {
        JsonObject asset = new JsonObject();
        asset.addProperty("id", id);
        asset.addProperty("contentType", contentType);
        if (format != null) asset.addProperty("format", format);
        asset.addProperty("byteLength", length);
        asset.addProperty("sha256", sha256);
        return asset;
    }

    private static JsonArray vector(float x, float y, float z) {
        JsonArray values = new JsonArray();
        values.add(x); values.add(y); values.add(z);
        return values;
    }

    @Test
    void supportsEmbeddedPngFallbackAndRejectsTamperedOrInvalidAssets(@TempDir Path tempDir) throws Exception {
        byte[] embeddedModel = sampleModelJson("Embedded Crown", true).getBytes(StandardCharsets.UTF_8);
        String embeddedSha = sha256Hex(embeddedModel);
        byte[] invalidModel = "{bad json".getBytes(StandardCharsets.UTF_8);
        String invalidSha = sha256Hex(invalidModel);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/embedded.bbmodel", ex ->
            sendBytes(ex, 200, "application/json", embeddedSha, embeddedModel)
        );
        server.createContext("/tampered.bbmodel", ex ->
            sendBytes(ex, 200, "application/json", embeddedSha, embeddedModel)
        );
        server.createContext("/corrupt.bbmodel", ex ->
            sendBytes(ex, 200, "application/json", invalidSha, invalidModel)
        );
        server.start();

        TestHost texBackend = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, texBackend, true);

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        MaplePlatformState.Cosmetic validEmbedded = new MaplePlatformState.Cosmetic(
            "hat-embedded", "hats", "Embedded Crown", null,
            "bbmodel", "v1", baseUrl + "/embedded.bbmodel", embeddedSha, null
        );
        MaplePlatformState.Cosmetic shaMismatch = new MaplePlatformState.Cosmetic(
            "hat-badsha", "hats", "Bad Sha", null,
            "bbmodel", "v1", baseUrl + "/tampered.bbmodel", "f".repeat(64), null
        );
        MaplePlatformState.Cosmetic corruptJson = new MaplePlatformState.Cosmetic(
            "hat-corrupt", "hats", "Corrupt", null,
            "bbmodel", "v1", baseUrl + "/corrupt.bbmodel", invalidSha, null
        );
        MaplePlatformState.Cosmetic untrustedHost = new MaplePlatformState.Cosmetic(
            "hat-evil", "hats", "Evil", null,
            "bbmodel", "v1", "https://evil.attacker.example/hat.bbmodel", embeddedSha, null
        );

        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(validEmbedded, shaMismatch, corruptJson, untrustedHost)));
        MapleCosmeticManager.onSessionStateChanged();

        awaitCondition(3000, () ->
            !MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty()
                && MapleCosmeticManager.isFailed(shaMismatch)
                && MapleCosmeticManager.isFailed(corruptJson)
        );
        List<MapleCosmeticManager.RenderableCosmetic> ready = MapleCosmeticManager.cosmeticsForPlayer(SELF_ID);
        assertEquals(1, ready.size());
        assertEquals("hat-embedded", ready.get(0).id());
        assertFalse(MapleCosmeticManager.isEligible3dCosmetic(untrustedHost, List.of("cdn.mapleclient.net")));
    }

    @Test
    void loadsStandaloneStaticAndAnimatedPngCapesAndRejectsInvalidCapes(@TempDir Path tempDir) throws Exception {
        byte[] staticCapePng = makePng(64, 32);
        byte[] animCapePng = makePng(64, 128);
        byte[] badCapePng = makePng(46, 22);
        // Valid PNG, but not the 64x128 the four-frame vertical sprite sheet below declares. It gets its own bytes (and
        // so its own cache file): the manager removes a rejected texture's cache entry by hash, which would otherwise
        // also remove the static cape's entry and defeat the disk-cache reuse check at the end of this test.
        byte[] mismatchCapePng = makePng(64, 64);
        String staticSha = sha256Hex(staticCapePng);
        String animSha = sha256Hex(animCapePng);
        String badSha = sha256Hex(badCapePng);
        String mismatchSha = sha256Hex(mismatchCapePng);

        AtomicInteger staticHits = new AtomicInteger(0);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/static_cape.png", ex -> {
            staticHits.incrementAndGet();
            sendBytes(ex, 200, "image/png", staticSha, staticCapePng);
        });
        server.createContext("/anim_cape.png", ex ->
            sendBytes(ex, 200, "image/png", animSha, animCapePng)
        );
        server.createContext("/bad_cape.png", ex ->
            sendBytes(ex, 200, "image/png", badSha, badCapePng)
        );
        server.createContext("/mismatch_cape.png", ex ->
            sendBytes(ex, 200, "image/png", mismatchSha, mismatchCapePng)
        );
        server.start();

        TestHost texBackend = new TestHost();
        MapleCosmeticManager.configureForTesting(tempDir, texBackend, true);

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        SpriteSheetSpec animSpec = SpriteSheetSpec.fromFields(
            "sprite_sheet", "vertical", true, 64, 32, 4, 0, 0, 10, 0, "ping_pong", null, Boolean.TRUE
        );
        MaplePlatformState.Cosmetic staticCape = new MaplePlatformState.Cosmetic(
            "cape-static", "cape", "Autumn Cape", baseUrl + "/static_cape.png",
            "png", "v1", null, null, staticSha, null
        );
        MaplePlatformState.Cosmetic animCape = new MaplePlatformState.Cosmetic(
            "cape-anim", "cloaks", "Aurora Cape", baseUrl + "/anim_cape.png",
            "sprite_sheet", "v2", null, null, animSha, animSpec
        );
        MaplePlatformState.Cosmetic badSizeCape = new MaplePlatformState.Cosmetic(
            "cape-badsize", "cape", "OptiFine Bad", baseUrl + "/bad_cape.png",
            "png", "v1", null, null, badSha, null
        );
        MaplePlatformState.Cosmetic gifCape = new MaplePlatformState.Cosmetic(
            "cape-gif", "cape", "Bad GIF", baseUrl + "/bad.gif",
            "png", "v1", null, null, null, null
        );
        MaplePlatformState.Cosmetic mismatchCape = new MaplePlatformState.Cosmetic(
            "cape-mismatch", "cape", "Mismatch", baseUrl + "/mismatch_cape.png",
            "sprite_sheet", "v1", null, null, mismatchSha, animSpec
        );

        assertFalse(MapleCosmeticManager.isEligibleCapeCosmetic(gifCape, List.of("cdn.mapleclient.net")));
        assertTrue(MapleCosmeticManager.isEligibleCapeCosmetic(staticCape, List.of("cdn.mapleclient.net")));
        assertTrue(MapleCosmeticManager.isEligibleCapeCosmetic(animCape, List.of("cdn.mapleclient.net")));

        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(staticCape, animCape, badSizeCape, gifCape, mismatchCape)));
        MapleCosmeticManager.onSessionStateChanged();

        awaitCondition(3000, () ->
            MapleCosmeticManager.readyCosmetic(staticCape) != null
                && MapleCosmeticManager.readyCosmetic(animCape) != null
                && MapleCosmeticManager.isFailed(badSizeCape)
                && MapleCosmeticManager.isFailed(mismatchCape)
        );
        MapleCosmeticManager.RenderableCosmetic rStatic = MapleCosmeticManager.readyCosmetic(staticCape);
        MapleCosmeticManager.RenderableCosmetic rAnim = MapleCosmeticManager.readyCosmetic(animCape);
        assertEquals(64, rStatic.textureWidth());
        assertEquals(32, rStatic.textureHeight());
        assertEquals(64, rAnim.textureWidth());
        assertEquals(128, rAnim.textureHeight());
        assertNotNull(rAnim.animation());
        assertEquals(4, rAnim.animation().frameCount());
        assertEquals("Cape Ready", MapleCosmeticManager.cosmeticStatusLabel(staticCape, List.of()));
        assertEquals("Animated Ready", MapleCosmeticManager.cosmeticStatusLabel(animCape, List.of()));
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(OFFLINE_V3_ID).isEmpty());
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(UNVERIFIED_ID).isEmpty());

        // Disk cache reuse for standalone cape PNGs
        int hitsBefore = staticHits.get();
        MaplePlatformState.clear();
        MapleCosmeticManager.onSessionStateChanged();
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(staticCape)));
        MapleCosmeticManager.onSessionStateChanged();
        awaitCondition(3000, () -> MapleCosmeticManager.readyCosmetic(staticCape) != null);
        assertEquals(hitsBefore, staticHits.get());
    }

    @Test
    void downloadsNothingWithoutTheLibrary(@TempDir Path tempDir) throws Exception {
        AtomicInteger hits = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> hits.incrementAndGet());
        server.start();
        TestHost host = new TestHost();
        host.ready = false;
        MapleCosmeticManager.configureForTesting(tempDir, host, true);
        MaplePlatformState.Cosmetic cape = new MaplePlatformState.Cosmetic("cape", "cape", "Cape",
            "http://127.0.0.1:" + server.getAddress().getPort() + "/cape.png", "png", "v1", null, null, "a".repeat(64), null);
        MaplePlatformState.setSnapshot(signedInSnapshot(List.of(cape)));
        MapleCosmeticManager.onSessionStateChanged();
        awaitCondition(3000, () -> MapleCosmeticManager.isFailed(cape) && MapleCosmeticManager.inFlightCount() == 0);
        assertEquals(0, hits.get());
        assertTrue(MapleCosmeticManager.cosmeticsForPlayer(SELF_ID).isEmpty());
    }

    private static byte[] makePng(int width, int height) {
        byte[] out = new byte[8 + 25 + 12];
        byte[] sig = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
        System.arraycopy(sig, 0, out, 0, 8);
        out[11] = 13;
        out[12] = 'I'; out[13] = 'H'; out[14] = 'D'; out[15] = 'R';
        out[16] = (byte) ((width >>> 24) & 0xFF);
        out[17] = (byte) ((width >>> 16) & 0xFF);
        out[18] = (byte) ((width >>> 8) & 0xFF);
        out[19] = (byte) (width & 0xFF);
        out[20] = (byte) ((height >>> 24) & 0xFF);
        out[21] = (byte) ((height >>> 16) & 0xFF);
        out[22] = (byte) ((height >>> 8) & 0xFF);
        out[23] = (byte) (height & 0xFF);
        out[24] = 8;
        out[25] = 6;
        out[37] = 'I'; out[38] = 'E'; out[39] = 'N'; out[40] = 'D';
        return out;
    }

    private static MaplePlatformState.Snapshot signedInSnapshot(List<MaplePlatformState.Cosmetic> cosmetics) {
        return new MaplePlatformState.Snapshot(
            true,
            "acct-1",
            "MaplePlayer",
            SELF_ID.toString(),
            true,
            true,
            "2099-01-01T00:00:00Z",
            "maple_plus",
            List.of(),
            cosmetics,
            "mod",
            List.of("mod:read"),
            Map.of("cosmetics3d", true),
            List.of("cdn.mapleclient.net"),
            "2026-12-12T00:00:00Z"
        );
    }

    private static String sampleModelJson(String name, boolean embedPng) {
        String texPart = embedPng
            ? ",\"textures\":[{\"source\":\"data:image/png;base64," + Base64.getEncoder().encodeToString(VALID_PNG) + "\"}]"
            : "";
        return "{"
            + "\"name\":\"" + name + "\","
            + "\"resolution\":{\"width\":16,\"height\":16},"
            + "\"elements\":[{"
            + "  \"uuid\":\"cube1\","
            + "  \"from\":[-4,24,-4],\"to\":[4,32,4],"
            + "  \"origin\":[0,24,0],"
            + "  \"uv_offset\":[0,0]"
            + "}],"
            + "\"outliner\":[{\"name\":\"head\",\"origin\":[0,24,0],\"children\":[\"cube1\"]}]"
            + texPart
            + "}";
    }

    private static void sendBytes(
        com.sun.net.httpserver.HttpExchange ex,
        int status,
        String contentType,
        String sha256,
        byte[] body
    ) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.getResponseHeaders().set("X-Maple-Asset-Sha256", sha256);
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
        }
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private interface Condition {
        boolean check();
    }

    private static void awaitCondition(long timeoutMs, Condition cond) throws InterruptedException {
        awaitCondition(timeoutMs, cond, () -> "Timed out waiting for async cosmetic condition");
    }

    private static void awaitCondition(long timeoutMs, Condition cond, Supplier<String> timeoutMessage) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (cond.check()) return;
            Thread.sleep(20);
        }
        assertTrue(cond.check(), timeoutMessage.get());
    }

    /** Stands in for the game and for Maple-UI, whose own tests cover what it makes of the files. */
    private static final class TestHost implements MapleCosmeticManager.Host {
        final Set<Identifier> active = ConcurrentHashMap.newKeySet();
        final Set<Identifier> released = ConcurrentHashMap.newKeySet();
        final AtomicInteger names = new AtomicInteger();
        final AtomicInteger legacyReads = new AtomicInteger();
        final AtomicInteger runtimeReads = new AtomicInteger();
        final AtomicInteger runtimePackageReads = new AtomicInteger();

        boolean ready = true;

        @Override public boolean ready() { return ready; }

        @Override public MapleUiNative.LoadedCosmetic read(byte[] model, byte[] picture, String kind) {
            legacyReads.incrementAndGet();
            if (model != null && new String(model, StandardCharsets.UTF_8).startsWith("{bad")) throw new IllegalArgumentException("not a Blockbench model");
            int width = picture == null ? 16 : java.nio.ByteBuffer.wrap(picture).getInt(16), height = picture == null ? 16 : java.nio.ByteBuffer.wrap(picture).getInt(20);
            int bone = (kind.equals("hats") ? CosmeticModel.Bone.HEAD : CosmeticModel.Bone.BODY).ordinal();
            return new MapleUiNative.LoadedCosmetic(CosmeticModel.of(new int[] {width, height, 0, bone, 0, 0}, new float[3]), null);
        }

        @Override public MapleUiNative.LoadedCosmetic readRuntime(byte[] model, byte[] picture) {
            runtimeReads.incrementAndGet();
            if (model == null || !new String(model, StandardCharsets.UTF_8).contains("maple-model-v1")) {
                throw new IllegalArgumentException("not a Maple runtime model");
            }
            int width = java.nio.ByteBuffer.wrap(picture).getInt(16);
            int height = java.nio.ByteBuffer.wrap(picture).getInt(20);
            return new MapleUiNative.LoadedCosmetic(
                CosmeticModel.of(new int[] {width, height, 0, CosmeticModel.Bone.HEAD.ordinal(), 0, 4}, new float[35]), null
            );
        }

        @Override public MapleUiNative.LoadedCosmetic readRuntimePackage(byte[] packageJson, byte[] model, byte[] picture) {
            runtimePackageReads.incrementAndGet();
            String value = new String(packageJson, StandardCharsets.UTF_8);
            if (!value.contains("maple.cosmetic-package") || !new String(model, StandardCharsets.UTF_8).contains("maple-model-v1")) {
                throw new IllegalArgumentException("not a published Maple runtime package");
            }
            JsonObject parsedPackage = new JsonParser().parse(value).getAsJsonObject();
            JsonObject firstPart = parsedPackage.getAsJsonArray("parts").get(0).getAsJsonObject();
            return new MapleUiNative.LoadedCosmetic(
                CosmeticModel.of(new int[] {16, 16, 0, CosmeticModel.Bone.HEAD.ordinal(), 0, 4}, new float[35]), null,
                new MapleUiNative.RuntimeAttachment(parsedPackage.get("packageVersion").getAsString(),
                    parsedPackage.get("cosmeticId").getAsString(), firstPart.get("anchor").getAsString(),
                    new float[] {0, 0, 0}, new float[] {0, 1.5f, 0}, new float[] {0, 0, 0}, new float[] {1, 1, 1},
                    "cutout", false, true, true, "allow_under_armor", 0, "static_attachment")
            );
        }

        @Override public synchronized void execute(Runnable task) { task.run(); }

        @Override public Identifier upload(NativeImage picture) {
            Identifier id = Identifier.fromNamespaceAndPath("maple_core", "test/" + names.incrementAndGet());
            active.add(id);
            return id;
        }

        @Override public void release(Identifier textureId) {
            active.remove(textureId);
            released.add(textureId);
        }
    }
}
