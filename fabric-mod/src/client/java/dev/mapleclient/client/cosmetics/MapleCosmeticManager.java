package dev.mapleclient.client.cosmetics;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.FilterMode;
import dev.mapleclient.client.bridge.MapleBridgeClient;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.client.render.GpuImage;
import dev.mapleclient.core.cosmetics.CosmeticModel;
import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.log.CoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asynchronous `.bbmodel` & texture pipeline for Maple Client in-game cosmetics.
 *
 * <p>Contract & safety guarantees:
 * <ul>
 *   <li>Fail-closed: never resolves or renders cosmetics unless signed into Maple and the target player UUID
 *       is verified (rejects offline-mode UUIDs with {@code uuid.version() == 3}).</li>
 *   <li>Zero game/render-thread blocking: {@link #cosmeticsForPlayer(UUID)} only performs lock-free cache reads
 *       and schedules background fetches on daemon workers.</li>
 *   <li>Asset integrity: validates approved HTTPS hosts, enforces size caps, verifies SHA-256 before using
 *       network or disk-cached `.bbmodel`/PNG bytes. Maple-UI reads both and refuses what is damaged or too large.</li>
 *   <li>Clean lifecycle: automatically prunes & releases GPU textures on equip/unequip,
 *       asset version changes, or sign-out/revocation.</li>
 * </ul>
 */
public final class MapleCosmeticManager {
    interface RuntimePackageSource {
        MapleBridgeClient.RuntimePackageResponse packageFor(String cosmeticId) throws IOException;
        MapleBridgeClient.AssetDownloadResult asset(String cosmeticId, String packageVersion, String assetId, String sha256);
    }

    private static final RuntimePackageSource BRIDGE_PACKAGE_SOURCE = new RuntimePackageSource() {
        @Override public MapleBridgeClient.RuntimePackageResponse packageFor(String cosmeticId) throws IOException {
            return MapleBridgeClient.fetchRuntimeCosmeticPackage(cosmeticId);
        }
        @Override public MapleBridgeClient.AssetDownloadResult asset(String cosmeticId, String packageVersion, String assetId, String sha256) {
            return MapleBridgeClient.fetchRuntimePackageAsset(cosmeticId, packageVersion, assetId, sha256);
        }
    };

    public record RenderableCosmetic(
        String id,
        String kind,
        String name,
        CosmeticModel model,
        Identifier textureId,
        int textureWidth,
        int textureHeight,
        SpriteSheetSpec animation,
        MapleUiNative.RuntimeAttachment attachment
    ) {
        public RenderableCosmetic(String id, String kind, String name, CosmeticModel model, Identifier textureId,
                                  int textureWidth, int textureHeight, SpriteSheetSpec animation) {
            this(id, kind, name, model, textureId, textureWidth, textureHeight, animation, null);
        }

        public RenderableCosmetic(
            String id,
            String kind,
            String name,
            CosmeticModel model,
            Identifier textureId,
            int textureWidth,
            int textureHeight
        ) {
            this(id, kind, name, model, textureId, textureWidth, textureHeight, null, null);
        }
    }

    record AssetKey(
        String id,
        String kind,
        String modelFormat,
        String assetVersion,
        String modelUrl,
        String modelSha256,
        String textureUrl,
        String textureSha256,
        SpriteSheetSpec animation,
        String runtimePackageVersion
    ) {
        static AssetKey from(MaplePlatformState.Cosmetic cosmetic) {
            return new AssetKey(
                cosmetic.id(),
                cosmetic.kind(),
                cosmetic.modelFormat(),
                cosmetic.assetVersion(),
                cosmetic.modelUrl(),
                cosmetic.modelSha256(),
                cosmetic.textureUrl(),
                cosmetic.textureSha256(),
                cosmetic.animation(),
                cosmetic.runtimePackageVersion()
            );
        }
    }

    /** What the pipeline needs from the game and from Maple-UI. Tests bring their own. */
    interface Host {
        /** Whether cosmetics can be read at all. */
        boolean ready();
        /** Reads the files of a cosmetic, away from the game's thread; see {@link MapleUiNative#loadCosmetic}. */
        MapleUiNative.LoadedCosmetic read(byte[] model, byte[] picture, String kind) throws IOException;
        /** Reads only the published Maple runtime model representation. */
        MapleUiNative.LoadedCosmetic readRuntime(byte[] model, byte[] picture) throws IOException;
        /** Validates a complete published package and returns its attachment through Maple-UI. */
        MapleUiNative.LoadedCosmetic readRuntimePackage(byte[] packageJson, byte[] model, byte[] picture) throws IOException;
        /** Runs the task on the game's thread, without waiting for it. */
        void execute(Runnable task);
        /** Gives the picture to the graphics card and closes it. Only on the game's thread. */
        Identifier upload(NativeImage picture);
        void release(Identifier textureId);
    }

    private record FailedEntry(long retryAfterMs, String reason) { }

    private static final int MAX_COSMETIC_BYTES = SpriteSheetSpec.MAX_ASSET_BYTES;
    private static final String CLIENT_MINECRAFT_VERSION = "1.21.11";
    private static final long TRANSIENT_BACKOFF_MS = 30_000L;
    private static final long PERMANENT_BACKOFF_MS = 300_000L;
    private static final AtomicInteger THREAD_SEQ = new AtomicInteger(0);

    private static final ConcurrentHashMap<AssetKey, RenderableCosmetic> RESOLVED = new ConcurrentHashMap<>();
    private static final Set<AssetKey> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<AssetKey, FailedEntry> FAILED = new ConcurrentHashMap<>();

    private static volatile boolean initialized = false;
    private static volatile boolean allowLoopbackForTesting = false;
    private static volatile Path cacheDir;
    private static volatile Host host = new Game();
    private static volatile RuntimePackageSource runtimePackageSource = BRIDGE_PACKAGE_SOURCE;
    private static volatile ExecutorService workerPool;

    static {
        MapleBridgeClient.addSessionListener(MapleCosmeticManager::onSessionStateChanged);
    }

    private MapleCosmeticManager() { }

    public static synchronized void initialize(Path gameDirectory) {
        if (gameDirectory != null) {
            cacheDir = gameDirectory.resolve("maple").resolve("cache").resolve("cosmetics");
        }
        ensurePool();
        initialized = true;
        reconcileActiveAssets();
    }

    static synchronized void configureForTesting(Path tempCacheDir, Host customHost, boolean allowLoopback) {
        clear();
        cacheDir = tempCacheDir;
        host = customHost != null ? customHost : new Game();
        allowLoopbackForTesting = allowLoopback;
        runtimePackageSource = BRIDGE_PACKAGE_SOURCE;
        ensurePool();
        initialized = true;
    }

    static synchronized void setRuntimePackageSourceForTesting(RuntimePackageSource source) {
        runtimePackageSource = source == null ? BRIDGE_PACKAGE_SOURCE : source;
    }

    static synchronized void resetForTesting() {
        clear();
        allowLoopbackForTesting = false;
        runtimePackageSource = BRIDGE_PACKAGE_SOURCE;
        host = new Game();
        cacheDir = null;
        if (workerPool != null) {
            workerPool.shutdownNow();
            workerPool = null;
        }
        initialized = false;
    }

    /** Releases cosmetic textures and stops the worker pool as the client exits. */
    public static synchronized void shutdown() {
        clear();
        if (workerPool != null) {
            workerPool.shutdownNow();
            workerPool = null;
        }
        initialized = false;
    }

    private static synchronized ExecutorService ensurePool() {
        if (workerPool == null || workerPool.isShutdown()) {
            workerPool = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "MapleCosmeticLoader-" + THREAD_SEQ.incrementAndGet());
                t.setDaemon(true);
                return t;
            });
        }
        return workerPool;
    }

    /**
     * Non-blocking lookup called on Minecraft's extract/render path for a player entity UUID.
     * Returns only verified, parsed, and GPU-uploaded cosmetics currently ready to draw.
     */
    public static List<RenderableCosmetic> cosmeticsForPlayer(UUID playerUuid) {
        if (playerUuid == null || playerUuid.version() == 3) {
            return Collections.emptyList();
        }
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        if (!snap.signedIn()) {
            return Collections.emptyList();
        }
        if (!isCosmetics3dEnabled(snap)) {
            return Collections.emptyList();
        }

        List<MaplePlatformState.Cosmetic> equipped = resolveAuthorizedCosmetics(playerUuid, snap);
        if (equipped.isEmpty()) {
            return Collections.emptyList();
        }

        List<RenderableCosmetic> ready = new ArrayList<>(equipped.size());
        long now = System.currentTimeMillis();
        for (MaplePlatformState.Cosmetic item : equipped) {
            if (!isEligibleCosmetic(item, snap.approvedCdnHosts())) {
                continue;
            }
            AssetKey key = AssetKey.from(item);
            RenderableCosmetic cached = RESOLVED.get(key);
            if (cached != null) {
                if (cached.attachment() != null && !cached.attachment().multiplayer() && !isSelfPlayer(playerUuid, snap)) {
                    continue;
                }
                ready.add(cached);
                continue;
            }
            FailedEntry failure = FAILED.get(key);
            if (failure != null && now < failure.retryAfterMs()) {
                continue;
            }
            scheduleLoad(item, key);
        }
        ready.sort(Comparator
            .comparingInt((RenderableCosmetic item) -> item.attachment() == null ? 0 : item.attachment().priority())
            .thenComparing(RenderableCosmetic::id));
        return ready.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(ready);
    }

    private static boolean isSelfPlayer(UUID playerUuid, MaplePlatformState.Snapshot snapshot) {
        String player = MaplePlatformState.normalizeUuid(playerUuid.toString());
        String self = MaplePlatformState.normalizeUuid(snapshot.minecraftUuid());
        return player != null && self != null && player.equals(self);
    }

    /** Returns the ready rendered cape cosmetic for a verified player, if any. */
    public static RenderableCosmetic capeForPlayer(UUID playerUuid) {
        for (RenderableCosmetic item : cosmeticsForPlayer(playerUuid)) {
            if (item != null && isCapeKind(item.kind())) {
                return item;
            }
        }
        return null;
    }

    /** Looks up a ready uploaded cosmetic directly (used by Wardrobe cards for live cape previews). */
    public static RenderableCosmetic readyCosmetic(MaplePlatformState.Cosmetic cosmetic) {
        if (cosmetic == null) return null;
        return RESOLVED.get(AssetKey.from(cosmetic));
    }

    private static boolean isCapeKind(String kind) {
        if (kind == null) return false;
        String k = kind.trim().toLowerCase(Locale.ROOT);
        return "cape".equals(k) || "capes".equals(k) || "cloak".equals(k) || "cloaks".equals(k);
    }

    /** Called asynchronously from MapleBridgeClient listeners whenever session or player lookup state changes. */
    public static void onSessionStateChanged() {
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        if (!snap.signedIn()) {
            clear();
            return;
        }
        reconcileActiveAssets();
    }

    /** Clears all cached cosmetic models & releases GPU textures (called on sign-out or session revocation). */
    public static void clear() {
        IN_FLIGHT.clear();
        FAILED.clear();
        List<Identifier> toRelease = new ArrayList<>();
        Iterator<Map.Entry<AssetKey, RenderableCosmetic>> it = RESOLVED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<AssetKey, RenderableCosmetic> entry = it.next();
            if (entry.getValue() != null && entry.getValue().textureId() != null) {
                toRelease.add(entry.getValue().textureId());
            }
            it.remove();
        }
        Host current = host;
        for (Identifier id : toRelease) {
            current.release(id);
        }
    }

    private static boolean isCosmetics3dEnabled(MaplePlatformState.Snapshot snap) {
        return !snap.features().containsKey("cosmetics3d") || snap.isFeatureEnabled("cosmetics3d");
    }

    private static Set<AssetKey> collectActiveKeys(MaplePlatformState.Snapshot snap) {
        if (!snap.signedIn() || !isCosmetics3dEnabled(snap)) {
            return Collections.emptySet();
        }
        Set<AssetKey> activeKeys = new HashSet<>();
        if (snap.verifiedPlayer()) {
            for (MaplePlatformState.Cosmetic c : snap.cosmetics()) {
                if (isEligibleCosmetic(c, snap.approvedCdnHosts())) {
                    activeKeys.add(AssetKey.from(c));
                }
            }
        }
        for (MaplePlatformState.Cosmetic c : MaplePlatformState.allVerifiedPlayerCosmetics()) {
            if (isEligibleCosmetic(c, snap.approvedCdnHosts())) {
                activeKeys.add(AssetKey.from(c));
            }
        }
        return activeKeys;
    }

    /** Pre-fetches newly equipped cosmetics and drops models/textures no longer worn by any active player. */
    private static void reconcileActiveAssets() {
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        if (!snap.signedIn()) {
            clear();
            return;
        }
        if (!isCosmetics3dEnabled(snap)) {
            pruneStaleEntries(Collections.emptySet());
            return;
        }
        Set<AssetKey> activeKeys = collectActiveKeys(snap);
        long now = System.currentTimeMillis();
        if (snap.verifiedPlayer()) {
            for (MaplePlatformState.Cosmetic c : snap.cosmetics()) {
                if (isEligibleCosmetic(c, snap.approvedCdnHosts())) {
                    AssetKey key = AssetKey.from(c);
                    if (!RESOLVED.containsKey(key)) {
                        FailedEntry failure = FAILED.get(key);
                        if (failure == null || now >= failure.retryAfterMs()) {
                            scheduleLoad(c, key);
                        }
                    }
                }
            }
        }
        pruneStaleEntries(activeKeys);
    }

    private static void pruneStaleEntries(Set<AssetKey> keep) {
        Iterator<Map.Entry<AssetKey, RenderableCosmetic>> it = RESOLVED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<AssetKey, RenderableCosmetic> entry = it.next();
            if (!keep.contains(entry.getKey())) {
                Identifier texId = entry.getValue().textureId();
                it.remove();
                if (texId != null) {
                    host.release(texId);
                }
            }
        }
    }

    private static List<MaplePlatformState.Cosmetic> resolveAuthorizedCosmetics(
        UUID playerUuid,
        MaplePlatformState.Snapshot snap
    ) {
        String playerNorm = MaplePlatformState.normalizeUuid(playerUuid.toString());
        if (playerNorm == null || playerNorm.isEmpty()) {
            return Collections.emptyList();
        }
        String selfNorm = MaplePlatformState.normalizeUuid(snap.minecraftUuid());
        if (snap.verifiedPlayer() && selfNorm != null && selfNorm.equals(playerNorm)) {
            return snap.cosmetics();
        }
        MaplePlatformState.VerifiedPlayerProfile remote = MaplePlatformState.verifiedPlayer(playerUuid);
        if (remote != null && remote.mapleVerified()) {
            return remote.equippedCosmetics();
        }
        // Trigger non-blocking lookup on bridge worker so next frames resolve once verified.
        MapleIdentity.isVerified(playerUuid);
        return Collections.emptyList();
    }

    static boolean isEligible3dCosmetic(MaplePlatformState.Cosmetic cosmetic, List<String> approvedCdnHosts) {
        if (cosmetic == null) return false;
        if (cosmetic.runtimePackageVersion() != null) {
            return cosmetic.hasVerified3dModel(approvedCdnHosts);
        }
        if (cosmetic.modelFormat() == null || !("bbmodel".equalsIgnoreCase(cosmetic.modelFormat())
            || "maple-model-v1".equalsIgnoreCase(cosmetic.modelFormat()))) {
            return false;
        }
        return isApprovedOrTestUrl(cosmetic.modelUrl(), approvedCdnHosts);
    }

    static boolean isEligibleCapeCosmetic(MaplePlatformState.Cosmetic cosmetic, List<String> approvedCdnHosts) {
        if (cosmetic == null || !cosmetic.isCape()) return false;
        if (cosmetic.modelFormat() != null && ("bbmodel".equalsIgnoreCase(cosmetic.modelFormat())
            || "maple-model-v1".equalsIgnoreCase(cosmetic.modelFormat()))) {
            return false;
        }
        if (SpriteSheetSpec.isGifUrl(cosmetic.textureUrl())) {
            return false;
        }
        return isApprovedOrTestUrl(cosmetic.textureUrl(), approvedCdnHosts);
    }

    static boolean isEligibleCosmetic(MaplePlatformState.Cosmetic cosmetic, List<String> approvedCdnHosts) {
        return isEligible3dCosmetic(cosmetic, approvedCdnHosts)
            || isEligibleCapeCosmetic(cosmetic, approvedCdnHosts);
    }

    private static boolean isApprovedOrTestUrl(String url, List<String> approvedCdnHosts) {
        if (MaplePlatformState.isApprovedAssetUrl(url, approvedCdnHosts)) {
            return true;
        }
        if (allowLoopbackForTesting && url != null && !url.isBlank()) {
            try {
                URI uri = new URI(url.trim());
                String host = uri.getHost();
                return "http".equalsIgnoreCase(uri.getScheme())
                    && ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host));
            } catch (Exception ignored) {
                return false;
            }
        }
        return false;
    }

    private static void scheduleLoad(MaplePlatformState.Cosmetic cosmetic, AssetKey key) {
        if (!IN_FLIGHT.add(key)) {
            return;
        }
        ExecutorService pool = ensurePool();
        pool.execute(() -> {
            boolean handedOver = false;
            try {
                handedOver = loadAssetBlocking(cosmetic, key);
            } finally {
                if (!handedOver) IN_FLIGHT.remove(key);
            }
        });
    }

    /** Reads everything here, so that the game's thread only has to take the finished picture. Returns whether that is still to come. */
    private static boolean loadAssetBlocking(MaplePlatformState.Cosmetic cosmetic, AssetKey key) {
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        if (!snap.signedIn()) {
            return false;
        }

        if (!host.ready()) {
            recordFailure(key, "the Maple-UI library is not loaded", true);
            return false;
        }

        boolean standaloneCape = isEligibleCapeCosmetic(cosmetic, snap.approvedCdnHosts());
        if (key.runtimePackageVersion() != null) {
            return loadPublishedPackageBlocking(cosmetic, key);
        }
        boolean runtimeModel = cosmetic.modelFormat() != null
            && "maple-model-v1".equalsIgnoreCase(cosmetic.modelFormat());
        byte[] modelBytes = null;
        if (!standaloneCape) {
            // Load only the format advertised by the authority. A runtime package never reaches
            // the legacy Blockbench reader.
            String extension = runtimeModel ? ".maple-model-v1.json" : ".bbmodel";
            modelBytes = readVerifiedDiskCache(key.modelSha256(), extension);
            if (modelBytes == null) {
                MapleBridgeClient.AssetDownloadResult modelRes = allowLoopbackForTesting
                    ? fetchTestingAsset(key.modelUrl(), key.modelSha256(), true)
                    : MapleBridgeClient.fetchVerifiedAsset(key.modelUrl(), key.modelSha256(), true);
                if (modelRes.status() == MapleBridgeClient.AssetDownloadStatus.REJECTED || modelRes.asset() == null) {
                    recordFailure(key, modelRes.error(), false);
                    return false;
                }
                modelBytes = modelRes.asset().bytes();
                writeVerifiedDiskCache(modelRes.asset().sha256Hex(), extension, modelBytes);
            }
        }

        // 2. Load & verify texture bytes (without one, the picture inside the model is used).
        byte[] pngBytes = null;
        if (key.textureUrl() != null && !key.textureUrl().isBlank()) {
            if (!isApprovedOrTestUrl(key.textureUrl(), snap.approvedCdnHosts())) {
                recordFailure(key, "unapproved texture URL", true);
                return false;
            }
            if (SpriteSheetSpec.isGifUrl(key.textureUrl())) {
                recordFailure(key, "GIF textures are not supported", true);
                return false;
            }
            pngBytes = readVerifiedDiskCache(key.textureSha256(), ".png");
            if (pngBytes == null) {
                MapleBridgeClient.AssetDownloadResult texRes = allowLoopbackForTesting
                    ? fetchTestingAsset(key.textureUrl(), key.textureSha256(), false)
                    : MapleBridgeClient.fetchVerifiedAsset(key.textureUrl(), key.textureSha256(), false);
                if (texRes.status() == MapleBridgeClient.AssetDownloadStatus.REJECTED || texRes.asset() == null) {
                    recordFailure(key, texRes.error(), false);
                    return false;
                }
                pngBytes = texRes.asset().bytes();
                writeVerifiedDiskCache(texRes.asset().sha256Hex(), ".png", pngBytes);
            }
        }

        if (runtimeModel && (modelBytes == null || pngBytes == null)) {
            recordFailure(key, "the runtime model or its texture atlas is missing", true);
            return false;
        }

        // 3. Maple-UI turns the advertised representation into corners and pixels.
        MapleUiNative.LoadedCosmetic loaded;
        try {
            loaded = runtimeModel ? host.readRuntime(modelBytes, pngBytes) : host.read(modelBytes, pngBytes, cosmetic.kind());
            if (standaloneCape) requireCapeSize(loaded, key.animation());
        } catch (IllegalArgumentException e) {
            CoreLog.warn("Rejected the files of cosmetic " + cosmetic.id() + ": " + e.getMessage(), null);
            recordFailure(key, e.getMessage(), true);
            return false;
        } catch (IOException e) {
            CoreLog.warn("Could not read cosmetic " + cosmetic.id(), e);
            recordFailure(key, e.getMessage(), false);
            return false;
        }

        host.execute(() -> {
            try {
                show(cosmetic, key, loaded);
            } catch (RuntimeException e) {
                CoreLog.warn("Failed to upload cosmetic texture for " + cosmetic.id(), e);
                recordFailure(key, "texture upload error", false);
            } finally {
                IN_FLIGHT.remove(key);
            }
        });
        return true;
    }

    /** Loads only the immutable Website package advertised on the owned cosmetic. It never falls back to raw Blockbench. */
    private static boolean loadPublishedPackageBlocking(MaplePlatformState.Cosmetic cosmetic, AssetKey key) {
        String expectedVersion = key.runtimePackageVersion();
        if (expectedVersion == null || !expectedVersion.matches("sha256:[a-f0-9]{64}")) {
            recordFailure(key, "the published runtime revision is invalid", true);
            return false;
        }
        try {
            MapleBridgeClient.RuntimePackageResponse response;
            boolean fetchedFromServer = true;
            try {
                response = runtimePackageSource.packageFor(cosmetic.id());
            } catch (IOException fetchError) {
                if (fetchError instanceof MapleBridgeClient.RuntimePackageFetchException statusError
                    && !statusError.allowsVerifiedCacheFallback()) {
                    throw fetchError;
                }
                response = readRuntimePackageCache(cosmetic.id(), expectedVersion);
                if (response == null) throw fetchError;
                fetchedFromServer = false;
            }
            String calculatedPackageSha = canonicalPackageSha256(response.packageJson(), false);
            String calculatedPackageVersion = "sha256:" + canonicalPackageSha256(response.packageJson(), true);
            if (!expectedVersion.equals(response.packageVersion())
                || !cosmetic.id().equals(response.cosmeticId())
                || !response.packageSha256().matches("[a-f0-9]{64}")
                || !response.packageSha256().equals(calculatedPackageSha)
                || !expectedVersion.equals(calculatedPackageVersion)
                || !"maple.cosmetic-package".equals(response.packageJson().get("schema").getAsString())
                || response.packageJson().get("schemaVersion").getAsInt() != 1
                || !expectedVersion.equals(response.packageJson().get("packageVersion").getAsString())
                || !cosmetic.id().equals(response.packageJson().get("cosmeticId").getAsString())
                || !supportsMinecraftVersion(response.packageJson(), CLIENT_MINECRAFT_VERSION)) {
                recordFailure(key, "the published package revision does not match the owned catalog item", false);
                return false;
            }
            var assets = response.packageJson().getAsJsonObject("assets");
            var modelRef = assets == null ? null : assets.getAsJsonObject("model");
            var textures = assets == null ? null : assets.getAsJsonArray("textures");
            if (modelRef == null || textures == null || textures.size() != 1 || !"maple-model-v1".equals(modelRef.get("format").getAsString())) {
                recordFailure(key, "the package does not contain the supported static runtime asset set", true);
                return false;
            }
            var textureRef = textures.get(0).getAsJsonObject();
            String modelId = packageAssetId(modelRef);
            String textureId = packageAssetId(textureRef);
            String modelSha = packageAssetSha(modelRef);
            String textureSha = packageAssetSha(textureRef);
            int modelLength = packageAssetLength(modelRef);
            int textureLength = packageAssetLength(textureRef);
            if (modelId == null || textureId == null || modelSha == null || textureSha == null
                || modelLength <= 0 || modelLength > MAX_COSMETIC_BYTES || textureLength <= 0 || textureLength > MAX_COSMETIC_BYTES) {
                recordFailure(key, "the package asset references are malformed", true);
                return false;
            }
            byte[] modelBytes = readVerifiedDiskCache(modelSha, ".maple-model-v1.json");
            if (modelBytes == null) {
                MapleBridgeClient.AssetDownloadResult result = runtimePackageSource.asset(cosmetic.id(), expectedVersion, modelId, modelSha);
                if (result.status() == MapleBridgeClient.AssetDownloadStatus.REJECTED || result.asset() == null
                    || !"application/vnd.maple.model+json".equalsIgnoreCase(result.asset().contentType())
                    || result.asset().bytes().length != modelLength) {
                    recordFailure(key, result.error() == null ? "runtime model asset failed verification" : result.error(), false);
                    return false;
                }
                modelBytes = result.asset().bytes();
                writeVerifiedDiskCache(modelSha, ".maple-model-v1.json", modelBytes);
            }
            byte[] textureBytes = readVerifiedDiskCache(textureSha, ".png");
            if (textureBytes == null) {
                MapleBridgeClient.AssetDownloadResult result = runtimePackageSource.asset(cosmetic.id(), expectedVersion, textureId, textureSha);
                if (result.status() == MapleBridgeClient.AssetDownloadStatus.REJECTED || result.asset() == null
                    || !"image/png".equalsIgnoreCase(result.asset().contentType()) || result.asset().bytes().length != textureLength) {
                    recordFailure(key, result.error() == null ? "runtime texture asset failed verification" : result.error(), false);
                    return false;
                }
                textureBytes = result.asset().bytes();
                writeVerifiedDiskCache(textureSha, ".png", textureBytes);
            }
            byte[] packageBytes = response.packageJson().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            MapleUiNative.LoadedCosmetic loaded = host.readRuntimePackage(packageBytes, modelBytes, textureBytes);
            if (loaded.attachment() == null || !expectedVersion.equals(loaded.attachment().packageVersion())
                || !cosmetic.id().equals(loaded.attachment().cosmeticId())) {
                close(loaded);
                recordFailure(key, "Maple-UI returned attachment metadata for a different package", true);
                return false;
            }
            host.execute(() -> {
                try { show(cosmetic, key, loaded); }
                catch (RuntimeException error) {
                    CoreLog.warn("Failed to upload runtime cosmetic texture for " + cosmetic.id(), error);
                    recordFailure(key, "texture upload error", false);
                } finally { IN_FLIGHT.remove(key); }
            });
            if (fetchedFromServer) writeRuntimePackageCache(response);
            return true;
        } catch (IllegalArgumentException error) {
            recordFailure(key, error.getMessage(), true);
            return false;
        } catch (Exception error) {
            CoreLog.warn("Could not load published runtime cosmetic " + cosmetic.id(), error);
            recordFailure(key, error.getMessage(), false);
            return false;
        }
    }

    private static MapleBridgeClient.RuntimePackageResponse readRuntimePackageCache(String cosmeticId, String packageVersion) {
        Path file = runtimePackageCacheFile(cosmeticId, packageVersion);
        if (file == null) return null;
        try {
            long size = Files.size(file);
            if (size <= 0 || size > 1_000_000) return null;
            com.google.gson.JsonObject cached = new JsonParser().parse(Files.readString(file, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            com.google.gson.JsonObject packageJson = cached.getAsJsonObject("package");
            String cachedId = cached.get("cosmeticId").getAsString();
            String cachedVersion = cached.get("packageVersion").getAsString();
            String cachedSha = cached.get("packageSha256").getAsString();
            if (!cosmeticId.equals(cachedId) || !packageVersion.equals(cachedVersion)
                || !cachedSha.matches("[a-f0-9]{64}")
                || !cosmeticId.equals(packageJson.get("cosmeticId").getAsString())
                || !packageVersion.equals(packageJson.get("packageVersion").getAsString())
                || !cachedSha.equals(canonicalPackageSha256(packageJson, false))
                || !packageVersion.equals("sha256:" + canonicalPackageSha256(packageJson, true))) return null;
            return new MapleBridgeClient.RuntimePackageResponse(cosmeticId, packageVersion, cachedSha, packageJson, Map.of());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void writeRuntimePackageCache(MapleBridgeClient.RuntimePackageResponse response) {
        Path file = runtimePackageCacheFile(response.cosmeticId(), response.packageVersion());
        if (file == null) return;
        com.google.gson.JsonObject cached = new com.google.gson.JsonObject();
        cached.addProperty("cosmeticId", response.cosmeticId());
        cached.addProperty("packageVersion", response.packageVersion());
        cached.addProperty("packageSha256", response.packageSha256());
        cached.add("package", response.packageJson());
        Path parent = file.getParent();
        Path temporary = file.resolveSibling(file.getFileName() + ".part");
        try {
            Files.createDirectories(parent);
            Files.writeString(temporary, cached.toString(), java.nio.charset.StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            try (var files = Files.list(parent)) {
                files.filter(path -> path.toString().endsWith(".json") && !path.equals(file))
                    .forEach(path -> { try { Files.deleteIfExists(path); } catch (IOException ignored) { } });
            }
        } catch (IOException ignored) {
            try { Files.deleteIfExists(temporary); } catch (IOException ignored2) { }
        }
    }

    private static Path runtimePackageCacheFile(String cosmeticId, String packageVersion) {
        Path dir = cacheDir;
        if (dir == null || cosmeticId == null || !cosmeticId.matches("[A-Za-z0-9_-]{1,96}")
            || packageVersion == null || !packageVersion.matches("sha256:[a-f0-9]{64}")) return null;
        return dir.resolve("packages").resolve(cosmeticId).resolve(packageVersion.substring(7) + ".json");
    }

    private static String canonicalPackageSha256(com.google.gson.JsonObject packageJson, boolean pendingVersion) throws Exception {
        com.google.gson.JsonObject input = new JsonParser().parse(packageJson.toString()).getAsJsonObject();
        if (pendingVersion) input.addProperty("packageVersion", "pending");
        return sha256Hex(canonicalJson(input).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static boolean supportsMinecraftVersion(com.google.gson.JsonObject packageJson, String version) {
        try {
            var compatibility = packageJson.getAsJsonObject("compatibility");
            var versions = compatibility == null ? null : compatibility.getAsJsonArray("supportedMinecraftVersions");
            if (versions == null) return false;
            for (com.google.gson.JsonElement item : versions) {
                if (item.isJsonPrimitive() && version.equals(item.getAsString())) return true;
            }
            return false;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String canonicalJson(com.google.gson.JsonElement value) {
        if (value == null || value.isJsonNull() || value.isJsonPrimitive()) return String.valueOf(value);
        if (value.isJsonArray()) {
            var items = new ArrayList<String>();
            for (com.google.gson.JsonElement item : value.getAsJsonArray()) items.add(canonicalJson(item));
            return "[" + String.join(",", items) + "]";
        }
        var object = value.getAsJsonObject();
        var keys = new ArrayList<String>();
        for (var entry : object.entrySet()) keys.add(entry.getKey());
        Collections.sort(keys);
        var entries = new ArrayList<String>(keys.size());
        for (String key : keys) {
            entries.add(new com.google.gson.JsonPrimitive(key).toString() + ":" + canonicalJson(object.get(key)));
        }
        return "{" + String.join(",", entries) + "}";
    }

    private static String packageAssetId(com.google.gson.JsonObject asset) {
        if (asset == null || !asset.has("id") || !asset.get("id").isJsonPrimitive()) return null;
        String id = asset.get("id").getAsString();
        return id.matches("r2obj_[a-f0-9]{20}") ? id : null;
    }

    private static String packageAssetSha(com.google.gson.JsonObject asset) {
        if (asset == null || !asset.has("sha256")) return null;
        return MaplePlatformState.normalizeSha256Hex(asset.get("sha256").getAsString());
    }

    private static int packageAssetLength(com.google.gson.JsonObject asset) {
        if (asset == null || !asset.has("byteLength")) return -1;
        try { return asset.get("byteLength").getAsInt(); } catch (RuntimeException ignored) { return -1; }
    }

    private static void requireCapeSize(MapleUiNative.LoadedCosmetic loaded, SpriteSheetSpec animation) {
        try {
            SpriteSheetSpec.requireCapeSize(loaded.model().width(), loaded.model().height(), animation);
        } catch (IllegalArgumentException e) {
            close(loaded);
            throw e;
        }
    }

    private static void close(MapleUiNative.LoadedCosmetic loaded) {
        if (loaded.picture() != null) loaded.picture().close();
    }

    /** On the game's thread. The player may have signed out or taken it off in the meantime. */
    private static void show(MaplePlatformState.Cosmetic cosmetic, AssetKey key, MapleUiNative.LoadedCosmetic loaded) {
        if (!collectActiveKeys(MaplePlatformState.current()).contains(key)) {
            close(loaded);
            return;
        }
        CosmeticModel model = loaded.model();
        Identifier texture = host.upload(loaded.picture());
        FAILED.remove(key);
        RenderableCosmetic prev = RESOLVED.put(key, new RenderableCosmetic(cosmetic.id(), cosmetic.kind(), cosmetic.name(), model,
            texture, model.width(), model.height(), key.animation(), loaded.attachment()));
        if (prev != null) host.release(prev.textureId());
    }

    private static MapleBridgeClient.AssetDownloadResult fetchTestingAsset(
        String url,
        String expectedSha,
        boolean requireJson
    ) {
        try {
            var m = MapleBridgeClient.class.getDeclaredMethod(
                "fetchVerifiedAssetForTesting", String.class, String.class, boolean.class
            );
            m.setAccessible(true);
            return (MapleBridgeClient.AssetDownloadResult) m.invoke(null, url, expectedSha, requireJson);
        } catch (Exception e) {
            return new MapleBridgeClient.AssetDownloadResult(
                MapleBridgeClient.AssetDownloadStatus.REJECTED, null, e.getMessage()
            );
        }
    }

    private static void recordFailure(AssetKey key, String reason, boolean permanent) {
        long delay = permanent ? PERMANENT_BACKOFF_MS : TRANSIENT_BACKOFF_MS;
        FAILED.put(key, new FailedEntry(System.currentTimeMillis() + delay, reason == null ? "error" : reason));
    }

    private static byte[] readVerifiedDiskCache(String expectedSha, String ext) {
        Path dir = cacheDir;
        if (dir == null || expectedSha == null || !MaplePlatformState.isValidSha256Hex(expectedSha)) {
            return null;
        }
        Path file = dir.resolve(expectedSha + ext);
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            long size = Files.size(file);
            if (size <= 0 || size > MAX_COSMETIC_BYTES) {
                Files.deleteIfExists(file);
                return null;
            }
            byte[] bytes = Files.readAllBytes(file);
            String actual = sha256Hex(bytes);
            if (!expectedSha.equalsIgnoreCase(actual)) {
                Files.deleteIfExists(file);
                return null;
            }
            return bytes;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void writeVerifiedDiskCache(String sha256Hex, String ext, byte[] bytes) {
        Path dir = cacheDir;
        if (dir == null || sha256Hex == null || !MaplePlatformState.isValidSha256Hex(sha256Hex)
            || bytes == null || bytes.length == 0 || bytes.length > MAX_COSMETIC_BYTES) {
            return;
        }
        Path target = dir.resolve(sha256Hex + ext);
        Path tmp = dir.resolve(sha256Hex + ext + ".part");
        try {
            Files.createDirectories(dir);
            Files.write(tmp, bytes);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored2) { }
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

    public static boolean isCosmeticReady(MaplePlatformState.Cosmetic cosmetic) {
        if (cosmetic == null) return false;
        return RESOLVED.containsKey(AssetKey.from(cosmetic));
    }

    public static String cosmeticStatusLabel(
        MaplePlatformState.Cosmetic cosmetic,
        List<String> approvedCdnHosts
    ) {
        if (cosmetic == null) return "Unavailable";
        boolean isCape = isEligibleCapeCosmetic(cosmetic, approvedCdnHosts);
        if (!isEligible3dCosmetic(cosmetic, approvedCdnHosts) && !isCape) {
            return "Verified";
        }
        AssetKey key = AssetKey.from(cosmetic);
        if (RESOLVED.containsKey(key)) {
            if (isCape) {
                return cosmetic.animation() != null && cosmetic.animation().isAnimated()
                    ? "Animated Ready"
                    : "Cape Ready";
            }
            return "3D Ready";
        }
        if (IN_FLIGHT.contains(key)) {
            return "Loading...";
        }
        if (FAILED.containsKey(key)) {
            return "Unavailable";
        }
        return "Queued";
    }

    public static int cachedResolvedCount() {
        return RESOLVED.size();
    }

    public static int inFlightCount() {
        return IN_FLIGHT.size();
    }

    static boolean isFailed(MaplePlatformState.Cosmetic cosmetic) {
        return FAILED.containsKey(AssetKey.from(cosmetic));
    }

    static String failureReasonForTesting(MaplePlatformState.Cosmetic cosmetic) {
        FailedEntry failure = FAILED.get(AssetKey.from(cosmetic));
        return failure == null ? null : failure.reason();
    }

    static boolean isInitialized() {
        return initialized;
    }

    private static final class Game implements Host {
        /** Names are used again, because the game keeps something for every texture name it has ever drawn with. */
        private static final BitSet NAMES = new BitSet();

        @Override public boolean ready() { return MapleUiNative.available(); }

        @Override public MapleUiNative.LoadedCosmetic read(byte[] model, byte[] picture, String kind) throws IOException {
            return MapleUiNative.loadCosmetic(model, picture, kind);
        }

        @Override public MapleUiNative.LoadedCosmetic readRuntime(byte[] model, byte[] picture) throws IOException {
            return MapleUiNative.loadRuntimeCosmetic(model, picture);
        }

        @Override public MapleUiNative.LoadedCosmetic readRuntimePackage(byte[] packageJson, byte[] model, byte[] picture) throws IOException {
            return MapleUiNative.loadRuntimePackage(packageJson, model, picture);
        }

        @Override public void execute(Runnable task) { Minecraft.getInstance().execute(task); }

        @Override public Identifier upload(NativeImage picture) {
            try (picture) {
                GpuImage texture = new GpuImage("Maple cosmetic", picture.getWidth(), picture.getHeight(), FilterMode.NEAREST);
                texture.write(picture, 0, 0);
                int name = NAMES.nextClearBit(0);
                Identifier id = Identifier.fromNamespaceAndPath("maple_core", PATH + name);
                Minecraft.getInstance().getTextureManager().register(id, texture);
                NAMES.set(name);
                return id;
            }
        }

        @Override public void release(Identifier textureId) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || textureId == null) return;
            if (!mc.isSameThread()) {
                mc.execute(() -> release(textureId));
                return;
            }
            mc.getTextureManager().release(textureId);
            NAMES.clear(Integer.parseInt(textureId.getPath().substring(PATH.length())));
        }

        private static final String PATH = "cosmetics/";
    }
}
