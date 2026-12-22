package dev.mapleclient.client.cosmetics;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.client.bridge.MapleBridgeClient;
import dev.mapleclient.core.cosmetics.BbModel;
import dev.mapleclient.core.cosmetics.BbModelParser;
import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.log.CoreLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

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
 *       network or disk-cached `.bbmodel`/PNG bytes, and validates PNG headers before GPU upload.</li>
 *   <li>Clean lifecycle: automatically prunes & releases GPU {@link DynamicTexture} instances on equip/unequip,
 *       asset version changes, or sign-out/revocation.</li>
 * </ul>
 */
public final class MapleCosmeticManager {
    public record RenderableCosmetic(
        String id,
        String kind,
        String name,
        BbModel model,
        Identifier textureId,
        int textureWidth,
        int textureHeight,
        SpriteSheetSpec animation
    ) {
        public RenderableCosmetic(
            String id,
            String kind,
            String name,
            BbModel model,
            Identifier textureId,
            int textureWidth,
            int textureHeight
        ) {
            this(id, kind, name, model, textureId, textureWidth, textureHeight, null);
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
        SpriteSheetSpec animation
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
                cosmetic.animation()
            );
        }
    }

    interface TextureBackend {
        UploadedTexture upload(String cosmeticId, String keyHash, byte[] pngBytes) throws IOException;
        void release(Identifier textureId);
    }

    record UploadedTexture(Identifier textureId, int width, int height) { }

    private record FailedEntry(long retryAfterMs, String reason) { }

    private static final int MAX_COSMETIC_BYTES = SpriteSheetSpec.MAX_ASSET_BYTES;
    private static final long TRANSIENT_BACKOFF_MS = 30_000L;
    private static final long PERMANENT_BACKOFF_MS = 300_000L;
    private static final AtomicInteger THREAD_SEQ = new AtomicInteger(0);
    private static final AtomicLong UPLOAD_SEQ = new AtomicLong(0);

    private static final ConcurrentHashMap<AssetKey, RenderableCosmetic> RESOLVED = new ConcurrentHashMap<>();
    private static final Set<AssetKey> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<AssetKey, FailedEntry> FAILED = new ConcurrentHashMap<>();

    private static volatile boolean initialized = false;
    private static volatile boolean allowLoopbackForTesting = false;
    private static volatile Path cacheDir;
    private static volatile TextureBackend textureBackend = new MinecraftTextureBackend();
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

    static synchronized void configureForTesting(Path tempCacheDir, TextureBackend customBackend, boolean allowLoopback) {
        clear();
        cacheDir = tempCacheDir;
        textureBackend = customBackend != null ? customBackend : new MinecraftTextureBackend();
        allowLoopbackForTesting = allowLoopback;
        ensurePool();
        initialized = true;
    }

    static synchronized void resetForTesting() {
        clear();
        allowLoopbackForTesting = false;
        textureBackend = new MinecraftTextureBackend();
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
                ready.add(cached);
                continue;
            }
            FailedEntry failure = FAILED.get(key);
            if (failure != null && now < failure.retryAfterMs()) {
                continue;
            }
            scheduleLoad(item, key);
        }
        return ready.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(ready);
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
        TextureBackend backend = textureBackend;
        for (Identifier id : toRelease) {
            backend.release(id);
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
                    textureBackend.release(texId);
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
        if (cosmetic.modelFormat() == null || !"bbmodel".equalsIgnoreCase(cosmetic.modelFormat())) {
            return false;
        }
        return isApprovedOrTestUrl(cosmetic.modelUrl(), approvedCdnHosts);
    }

    static boolean isEligibleCapeCosmetic(MaplePlatformState.Cosmetic cosmetic, List<String> approvedCdnHosts) {
        if (cosmetic == null || !cosmetic.isCape()) return false;
        if (cosmetic.modelFormat() != null && "bbmodel".equalsIgnoreCase(cosmetic.modelFormat())) {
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
            try {
                loadAssetBlocking(cosmetic, key);
            } finally {
                IN_FLIGHT.remove(key);
            }
        });
    }

    private static void loadAssetBlocking(MaplePlatformState.Cosmetic cosmetic, AssetKey key) {
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        if (!snap.signedIn()) {
            return;
        }

        boolean standaloneCape = isEligibleCapeCosmetic(cosmetic, snap.approvedCdnHosts());
        BbModel parsedModel;
        if (standaloneCape) {
            parsedModel = BbModel.createStandaloneCape(cosmetic.name());
        } else {
            // 1. Load & SHA-256 verify .bbmodel JSON bytes (from verified disk cache or verified HTTPS).
            byte[] modelBytes = readVerifiedDiskCache(key.modelSha256(), ".bbmodel");
            if (modelBytes == null) {
                MapleBridgeClient.AssetDownloadResult modelRes = allowLoopbackForTesting
                    ? fetchTestingAsset(key.modelUrl(), key.modelSha256(), true)
                    : MapleBridgeClient.fetchVerifiedAsset(key.modelUrl(), key.modelSha256(), true);
                if (modelRes.status() == MapleBridgeClient.AssetDownloadStatus.REJECTED || modelRes.asset() == null) {
                    recordFailure(key, modelRes.error(), false);
                    return;
                }
                modelBytes = modelRes.asset().bytes();
                writeVerifiedDiskCache(modelRes.asset().sha256Hex(), ".bbmodel", modelBytes);
            }

            try {
                parsedModel = BbModelParser.parse(modelBytes, cosmetic.kind());
            } catch (RuntimeException e) {
                CoreLog.warn("Rejected invalid cosmetic .bbmodel for " + cosmetic.id(), e);
                deleteCorruptDiskCache(key.modelSha256(), ".bbmodel");
                recordFailure(key, "invalid bbmodel: " + e.getMessage(), true);
                return;
            }
        }

        // 2. Load & verify texture bytes (preferring verified external textureUrl; falling back to embedded PNG).
        byte[] pngBytes = null;
        if (key.textureUrl() != null && !key.textureUrl().isBlank()) {
            if (!isApprovedOrTestUrl(key.textureUrl(), snap.approvedCdnHosts())) {
                recordFailure(key, "unapproved texture URL", true);
                return;
            }
            if (SpriteSheetSpec.isGifUrl(key.textureUrl())) {
                recordFailure(key, "GIF textures are not supported", true);
                return;
            }
            pngBytes = readVerifiedDiskCache(key.textureSha256(), ".png");
            if (pngBytes == null) {
                MapleBridgeClient.AssetDownloadResult texRes = allowLoopbackForTesting
                    ? fetchTestingAsset(key.textureUrl(), key.textureSha256(), false)
                    : MapleBridgeClient.fetchVerifiedAsset(key.textureUrl(), key.textureSha256(), false);
                if (texRes.status() == MapleBridgeClient.AssetDownloadStatus.REJECTED || texRes.asset() == null) {
                    recordFailure(key, texRes.error(), false);
                    return;
                }
                pngBytes = texRes.asset().bytes();
                writeVerifiedDiskCache(texRes.asset().sha256Hex(), ".png", pngBytes);
            }
        } else if (!standaloneCape && parsedModel.embeddedPng() != null) {
            pngBytes = parsedModel.embeddedPng();
        }

        // Validate strict PNG signature, IHDR metadata, container safety (no GIF/WebP/APNG),
        // and exact static or sprite-sheet frame geometry before uploading to GPU.
        try {
            if (standaloneCape) {
                SpriteSheetSpec.validateCapePng(pngBytes, key.animation());
            } else {
                SpriteSheetSpec.validatePngHeader(pngBytes);
            }
        } catch (IllegalArgumentException e) {
            CoreLog.warn("Rejected invalid cosmetic PNG for " + cosmetic.id() + ": " + e.getMessage(), e);
            deleteCorruptDiskCache(key.textureSha256(), ".png");
            recordFailure(key, e.getMessage(), true);
            return;
        }

        // 3. Re-verify player is still signed in before committing GPU upload.
        if (!MaplePlatformState.current().signedIn()) {
            return;
        }
        try {
            String safeId = sanitizeId(key.id());
            String hashSuffix = Integer.toHexString(Objects.hashCode(key)) + "_" + UPLOAD_SEQ.incrementAndGet();
            UploadedTexture uploaded = textureBackend.upload(safeId, hashSuffix, pngBytes);
            MaplePlatformState.Snapshot latestSnap = MaplePlatformState.current();
            if (!latestSnap.signedIn() || !collectActiveKeys(latestSnap).contains(key)) {
                textureBackend.release(uploaded.textureId());
                return;
            }
            FAILED.remove(key);
            RenderableCosmetic resolved = new RenderableCosmetic(
                cosmetic.id(),
                cosmetic.kind(),
                cosmetic.name(),
                parsedModel,
                uploaded.textureId(),
                uploaded.width(),
                uploaded.height(),
                key.animation()
            );
            RenderableCosmetic prev = RESOLVED.put(key, resolved);
            if (prev != null && prev.textureId() != null && !prev.textureId().equals(uploaded.textureId())) {
                textureBackend.release(prev.textureId());
            }
        } catch (Exception e) {
            CoreLog.warn("Failed to upload cosmetic texture for " + cosmetic.id(), e);
            recordFailure(key, "texture upload error", false);
        }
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

    private static void deleteCorruptDiskCache(String expectedSha, String ext) {
        Path dir = cacheDir;
        if (dir == null || expectedSha == null || !MaplePlatformState.isValidSha256Hex(expectedSha)) {
            return;
        }
        try {
            Files.deleteIfExists(dir.resolve(expectedSha + ext));
        } catch (IOException ignored) { }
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

    private static String sanitizeId(String raw) {
        if (raw == null || raw.isBlank()) return "cosmetic";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = Character.toLowerCase(raw.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        return sb.length() == 0 ? "cosmetic" : sb.toString();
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

    static boolean isInitialized() {
        return initialized;
    }

    private static final class MinecraftTextureBackend implements TextureBackend {
        @Override
        public UploadedTexture upload(String cosmeticId, String keyHash, byte[] pngBytes) throws IOException {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                throw new IOException("Minecraft client not ready");
            }
            Identifier texId = Identifier.fromNamespaceAndPath("maple_core", "cosmetics/" + cosmeticId + "/" + keyHash);
            final int[] dims = new int[2];
            final Throwable[] err = new Throwable[1];
            if (mc.isSameThread()) {
                registerOnRenderThread(mc, texId, pngBytes, dims, err);
            } else {
                java.util.concurrent.CompletableFuture<Void> done = new java.util.concurrent.CompletableFuture<>();
                mc.execute(() -> {
                    try {
                        registerOnRenderThread(mc, texId, pngBytes, dims, err);
                    } finally {
                        done.complete(null);
                    }
                });
                try {
                    done.get(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IOException("Timed out uploading cosmetic texture", e);
                }
            }
            if (err[0] != null) {
                throw new IOException("Invalid PNG cosmetic texture", err[0]);
            }
            return new UploadedTexture(texId, dims[0], dims[1]);
        }

        private static void registerOnRenderThread(
            Minecraft mc,
            Identifier texId,
            byte[] pngBytes,
            int[] dims,
            Throwable[] err
        ) {
            try {
                NativeImage image = NativeImage.read(new ByteArrayInputStream(pngBytes));
                try {
                    dims[0] = image.getWidth();
                    dims[1] = image.getHeight();
                    mc.getTextureManager().register(texId, new DynamicTexture(() -> "Maple Cosmetic " + texId.getPath(), image));
                } catch (Throwable t) {
                    image.close();
                    throw t;
                }
            } catch (Throwable t) {
                err[0] = t;
            }
        }

        @Override
        public void release(Identifier textureId) {
            if (textureId == null) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return;
            if (mc.isSameThread()) {
                mc.getTextureManager().release(textureId);
            } else {
                mc.execute(() -> mc.getTextureManager().release(textureId));
            }
        }
    }
}
