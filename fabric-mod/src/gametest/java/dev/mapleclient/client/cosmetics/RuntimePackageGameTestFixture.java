package dev.mapleclient.client.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.mapleclient.client.bridge.MapleBridgeClient;
import dev.mapleclient.core.identity.MaplePlatformState;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Local GameTest distribution source for packages compiled by maple-model-compiler. */
public final class RuntimePackageGameTestFixture implements MapleCosmeticManager.RuntimePackageSource {
    private static final String VERSION = "1.21.11";
    private final Map<String, Fixture> fixtures = new HashMap<>();
    private final AtomicInteger packageReads = new AtomicInteger();
    private final AtomicInteger assetReads = new AtomicInteger();

    public RuntimePackageGameTestFixture() throws IOException {
        add("hat", "headwear", "head_top", "head_top");
        add("wings", "back", "wings", "back");
        add("backpack", "back", "backpack", "back");
        add("cloak", "back", "cape", "back");
    }

    public void install(Path cacheDirectory) {
        MapleCosmeticManager.configureForTesting(cacheDirectory, null, true);
        MapleCosmeticManager.setRuntimePackageSourceForTesting(this);
    }

    public MaplePlatformState.Cosmetic cosmetic(String fixture, String id, String kind, String name) {
        Fixture value = fixtures.get(fixture);
        if (value == null) throw new IllegalArgumentException("unknown cosmetic fixture " + fixture);
        return new MaplePlatformState.Cosmetic(id, kind, name, null, null, null, null, null, null, null,
            value.response.packageVersion());
    }

    public int packageReads() { return packageReads.get(); }
    public int assetReads() { return assetReads.get(); }

    @Override public MapleBridgeClient.RuntimePackageResponse packageFor(String cosmeticId) throws IOException {
        packageReads.incrementAndGet();
        Fixture fixture = fixtures.get(fixtureName(cosmeticId));
        if (fixture == null) throw new IOException("fixture package not found");
        return fixture.response;
    }

    @Override public MapleBridgeClient.AssetDownloadResult asset(String cosmeticId, String packageVersion,
                                                                   String assetId, String sha256) {
        assetReads.incrementAndGet();
        Fixture fixture = fixtures.get(fixtureName(cosmeticId));
        Asset asset = fixture == null ? null : fixture.assets.get(assetId);
        if (fixture == null || !fixture.response.packageVersion().equals(packageVersion) || asset == null
            || !asset.sha256.equals(sha256)) {
            return new MapleBridgeClient.AssetDownloadResult(
                MapleBridgeClient.AssetDownloadStatus.REJECTED, null, "test asset reference mismatch");
        }
        return new MapleBridgeClient.AssetDownloadResult(MapleBridgeClient.AssetDownloadStatus.MODIFIED,
            new MapleBridgeClient.CachedAsset(asset.bytes, asset.sha256, null, asset.contentType), null);
    }

    private void add(String fixtureName, String category, String subcategory, String anchor) throws IOException {
        byte[] model = readResource(fixtureName + ".model.json");
        byte[] texture = readResource(fixtureName + ".png");
        String modelHash = sha256(model), textureHash = sha256(texture);
        String modelId = "r2obj_" + modelHash.substring(0, 20);
        String textureId = "r2obj_" + textureHash.substring(0, 20);
        int width = pngDimension(texture, 16), height = pngDimension(texture, 20);

        JsonObject modelRoot = JsonParser.parseString(new String(model, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject packageJson = new JsonObject();
        packageJson.addProperty("schema", "maple.cosmetic-package");
        packageJson.addProperty("schemaVersion", 1);
        packageJson.addProperty("packageVersion", "pending");
        packageJson.addProperty("cosmeticId", "ci-runtime-" + fixtureName);
        packageJson.addProperty("category", category);
        packageJson.addProperty("subcategory", subcategory);

        JsonObject modelRef = new JsonObject();
        modelRef.addProperty("id", modelId);
        modelRef.addProperty("format", "maple-model-v1");
        modelRef.addProperty("sha256", modelHash);
        modelRef.addProperty("byteLength", model.length);
        modelRef.addProperty("contentType", "application/vnd.maple.model+json");
        JsonObject textureRef = new JsonObject();
        textureRef.addProperty("id", textureId);
        textureRef.addProperty("sha256", textureHash);
        textureRef.addProperty("byteLength", texture.length);
        textureRef.addProperty("contentType", "image/png");
        textureRef.addProperty("width", width);
        textureRef.addProperty("height", height);
        JsonArray textures = new JsonArray();
        textures.add(textureRef);
        JsonObject assets = new JsonObject();
        assets.add("model", modelRef);
        assets.add("textures", textures);
        packageJson.add("assets", assets);

        JsonObject transform = new JsonObject();
        transform.addProperty("units", "model_pixel");
        transform.addProperty("coordinateSpace", "anchor_local");
        transform.add("pivot", vector(0, 0, 0));
        transform.add("position", vector(0, 0, 2));
        transform.add("rotationDegrees", vector(0, 0, 0));
        transform.add("scale", vector(1, 1, 1));
        JsonObject render = new JsonObject();
        render.addProperty("layer", "translucent");
        render.addProperty("firstPerson", false);
        render.addProperty("thirdPerson", true);
        render.addProperty("multiplayer", true);
        render.addProperty("armorPolicy", "allow_under_armor");
        render.addProperty("priority", 0);
        JsonObject behavior = new JsonObject();
        behavior.addProperty("type", "static_attachment");
        JsonObject part = new JsonObject();
        part.addProperty("id", "main");
        part.addProperty("modelAssetId", modelId);
        JsonArray textureIds = new JsonArray();
        textureIds.add(textureId);
        part.add("textureAssetIds", textureIds);
        part.addProperty("anchor", anchor);
        part.add("transform", transform);
        part.add("render", render);
        part.add("behavior", behavior);
        JsonArray parts = new JsonArray();
        parts.add(part);
        packageJson.add("parts", parts);

        JsonArray supportedModels = new JsonArray();
        supportedModels.add("classic");
        supportedModels.add("slim");
        JsonObject variants = new JsonObject();
        variants.add("supportedPlayerModels", supportedModels);
        packageJson.add("variants", variants);
        JsonArray versions = new JsonArray();
        versions.add(VERSION);
        JsonArray capabilities = new JsonArray();
        capabilities.add("anchor." + anchor);
        capabilities.add("behavior.static_attachment");
        JsonObject compatibility = new JsonObject();
        compatibility.add("supportedMinecraftVersions", versions);
        compatibility.add("requiredCapabilities", capabilities);
        packageJson.add("compatibility", compatibility);
        JsonObject validation = new JsonObject();
        validation.addProperty("compilerVersion", 1);
        validation.addProperty("sourceSha256", modelRoot.get("sourceSha256").getAsString());
        packageJson.add("validation", validation);

        String packageVersion = "sha256:" + canonicalHash(packageJson, true);
        packageJson.addProperty("packageVersion", packageVersion);
        String packageHash = canonicalHash(packageJson, false);
        MapleBridgeClient.RuntimePackageResponse response = new MapleBridgeClient.RuntimePackageResponse(
            "ci-runtime-" + fixtureName, packageVersion, packageHash, packageJson, Map.of());
        Map<String, Asset> references = new HashMap<>();
        references.put(modelId, new Asset(model, modelHash, "application/vnd.maple.model+json"));
        references.put(textureId, new Asset(texture, textureHash, "image/png"));
        fixtures.put(fixtureName, new Fixture(response, references));
    }

    private static String fixtureName(String cosmeticId) {
        if (cosmeticId == null || !cosmeticId.startsWith("ci-runtime-")) return "";
        return cosmeticId.substring("ci-runtime-".length());
    }

    private static byte[] readResource(String name) throws IOException {
        try (InputStream input = RuntimePackageGameTestFixture.class.getResourceAsStream("/cosmetics/runtime/" + name)) {
            if (input == null) throw new IOException("missing runtime package fixture " + name);
            return input.readAllBytes();
        }
    }

    private static int pngDimension(byte[] bytes, int offset) throws IOException {
        if (bytes.length < 24 || bytes[0] != (byte) 0x89 || bytes[1] != 'P' || bytes[2] != 'N' || bytes[3] != 'G') {
            throw new IOException("fixture texture is not a PNG");
        }
        return ((bytes[offset] & 0xff) << 24) | ((bytes[offset + 1] & 0xff) << 16)
            | ((bytes[offset + 2] & 0xff) << 8) | (bytes[offset + 3] & 0xff);
    }

    private static JsonArray vector(float x, float y, float z) {
        JsonArray value = new JsonArray();
        value.add(x); value.add(y); value.add(z);
        return value;
    }

    private static String canonicalHash(JsonObject packageJson, boolean pendingVersion) throws IOException {
        JsonObject input = JsonParser.parseString(packageJson.toString()).getAsJsonObject();
        if (pendingVersion) input.addProperty("packageVersion", "pending");
        try {
            return sha256(canonicalJson(input).getBytes(StandardCharsets.UTF_8));
        } catch (Exception error) {
            throw new IOException("could not hash runtime package", error);
        }
    }

    private static String canonicalJson(JsonElement value) {
        if (value == null || value.isJsonNull() || value.isJsonPrimitive()) return String.valueOf(value);
        if (value.isJsonArray()) {
            List<String> items = new ArrayList<>();
            for (JsonElement item : value.getAsJsonArray()) items.add(canonicalJson(item));
            return "[" + String.join(",", items) + "]";
        }
        JsonObject object = value.getAsJsonObject();
        List<String> keys = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) keys.add(entry.getKey());
        Collections.sort(keys);
        List<String> entries = new ArrayList<>();
        for (String key : keys) entries.add(new com.google.gson.JsonPrimitive(key) + ":" + canonicalJson(object.get(key)));
        return "{" + String.join(",", entries) + "}";
    }

    private static String sha256(byte[] bytes) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder result = new StringBuilder(64);
            for (byte value : digest) {
                result.append(Character.forDigit((value >> 4) & 0xf, 16));
                result.append(Character.forDigit(value & 0xf, 16));
            }
            return result.toString();
        } catch (Exception error) {
            throw new IOException("SHA-256 is unavailable", error);
        }
    }

    private record Asset(byte[] bytes, String sha256, String contentType) { }
    private record Fixture(MapleBridgeClient.RuntimePackageResponse response, Map<String, Asset> assets) { }
}
