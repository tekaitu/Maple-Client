package dev.mapleclient.client.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import dev.mapleclient.core.i18n.MapleLanguage;
import dev.mapleclient.core.identity.MapleBadge;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.log.CoreLog;
import dev.mapleclient.core.social.CanonicalServerTracker;
import dev.mapleclient.core.social.SocialData;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Connects Maple Core inside Minecraft to the Maple Launcher's authenticated loopback IPC bridge
 * ({@code MAPLE_BRIDGE_URL} + {@code MAPLE_BRIDGE_TOKEN}).
 *
 * <p>Falls back cleanly when launched standalone without the bridge, leaving {@link MapleIdentity},
 * {@link MaplePlatformState}, and {@link SocialData} at their fail-closed defaults.
 */
public final class MapleBridgeClient {
    public record OwnedCosmetic(
        String id,
        String kind,
        String name,
        String textureUrl,
        String modelFormat,
        String assetVersion,
        String modelUrl,
        String modelSha256,
        String textureSha256,
        boolean equipped,
        SpriteSheetSpec animation
    ) {
        public OwnedCosmetic(
            String id,
            String kind,
            String name,
            String textureUrl,
            String modelFormat,
            String assetVersion,
            String modelUrl,
            String modelSha256,
            String textureSha256,
            boolean equipped
        ) {
            this(id, kind, name, textureUrl, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, equipped, null);
        }

        public MaplePlatformState.Cosmetic toCosmetic() {
            return new MaplePlatformState.Cosmetic(
                id, kind, name, textureUrl, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, animation
            );
        }
    }

    public record EquippedCosmetic(
        String id,
        String kind,
        String name,
        String textureUrl,
        String modelFormat,
        String assetVersion,
        String modelUrl,
        String modelSha256,
        String textureSha256,
        SpriteSheetSpec animation
    ) {
        public EquippedCosmetic(String id, String kind, String name, String textureUrl) {
            this(id, kind, name, textureUrl, null, null, null, null, null, null);
        }

        public EquippedCosmetic(
            String id,
            String kind,
            String name,
            String textureUrl,
            String modelFormat,
            String assetVersion,
            String modelUrl,
            String modelSha256,
            String textureSha256
        ) {
            this(id, kind, name, textureUrl, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, null);
        }
    }

    public record SessionSnapshot(
        boolean signedIn,
        String accountId,
        String username,
        String minecraftUuid,
        boolean verifiedPlayer,
        boolean maplePlus,
        String maplePlusExpiresAt,
        String badge,
        String role,
        MapleRank rank,
        MapleBadge equippedBadge,
        List<MapleBadge> badges,
        List<EquippedCosmetic> cosmetics,
        String tokenScope,
        List<String> scopes,
        Map<String, Boolean> features,
        List<String> approvedCdnHosts,
        String syncedAtIso
    ) {
        public static final SessionSnapshot OFFLINE = new SessionSnapshot(
            false, null, null, null, false, false, null, "none", null,
            MapleRank.REGULAR, null, List.of(), List.of(),
            null, List.of(), Map.of(), List.of(), null
        );

        public SessionSnapshot(
            boolean signedIn,
            String accountId,
            String username,
            String minecraftUuid,
            boolean verifiedPlayer,
            boolean maplePlus,
            String maplePlusExpiresAt,
            String badge,
            String role,
            List<MapleBadge> badges,
            List<EquippedCosmetic> cosmetics
        ) {
            this(signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus,
                maplePlusExpiresAt, badge, role,
                MaplePlatformState.deriveRank(role, badges, maplePlus, signedIn),
                MaplePlatformState.deriveFirstPostNameBadge(badges),
                badges, cosmetics,
                null, List.of(), Map.of(), List.of(), null);
        }

        public SessionSnapshot(
            boolean signedIn,
            String accountId,
            String username,
            String minecraftUuid,
            boolean verifiedPlayer,
            boolean maplePlus,
            String maplePlusExpiresAt,
            String badge,
            String role,
            List<MapleBadge> badges,
            List<EquippedCosmetic> cosmetics,
            String tokenScope,
            List<String> scopes,
            Map<String, Boolean> features,
            List<String> approvedCdnHosts,
            String syncedAtIso
        ) {
            this(signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus,
                maplePlusExpiresAt, badge, role,
                MaplePlatformState.deriveRank(role, badges, maplePlus, signedIn),
                MaplePlatformState.deriveFirstPostNameBadge(badges),
                badges, cosmetics,
                tokenScope, scopes, features, approvedCdnHosts, syncedAtIso);
        }
    }

    public record CachedAsset(byte[] bytes, String sha256Hex, String etag, String contentType) { }

    public enum AssetDownloadStatus { MODIFIED, NOT_MODIFIED, REJECTED }

    public record AssetDownloadResult(AssetDownloadStatus status, CachedAsset asset, String error) { }

    private record VerifiedCacheEntry(boolean verified, long expiresAtMs) { }

    private static final long BASE_POLL_SECONDS = 20L;
    private static final long MAX_POLL_SECONDS = 160L;
    private static final long VERIFIED_TTL_MS = 60_000L;
    private static final long NEGATIVE_TTL_MS = 20_000L;
    private static final int FAIL_CLOSED_THRESHOLD = 3;
    private static final int MAX_LOOKUP_BATCH = 50;
    private static final int MAX_PENDING_LOOKUPS = 4096;
    private static final int MAX_VERIFIED_CACHE_ENTRIES = 2048;
    private static final int MAX_BRIDGE_RESPONSE_BYTES = 1024 * 1024;
    private static final int MAX_COSMETIC_ASSET_BYTES = SpriteSheetSpec.MAX_ASSET_BYTES;
    private static final int MAX_CACHED_ASSETS = 64;
    private static final long MAX_ASSET_CACHE_BYTES = 16L * 1024 * 1024;
    private static final String ASSET_CHECKSUM_HEADER = "X-Maple-Asset-Sha256";
    private static final HttpClient SHARED_HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(2))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();

    private static volatile SessionSnapshot current = SessionSnapshot.OFFLINE;
    private static volatile List<OwnedCosmetic> ownedCosmetics = List.of();
    private static volatile boolean hasPolledSession = false;
    private static volatile int consecutiveFailures = 0;
    private static final ConcurrentHashMap<String, VerifiedCacheEntry> VERIFIED_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, CachedAsset> ASSET_CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static long assetCacheBytes;
    private static final Set<String> LOOKUP_IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final ConcurrentLinkedQueue<String> PENDING_UUIDS = new ConcurrentLinkedQueue<>();
    private static final Object PENDING_UUIDS_LOCK = new Object();
    private static int pendingLookupCount;
    private static final AtomicBoolean BATCH_FLUSH_SCHEDULED = new AtomicBoolean(false);
    private static volatile String bridgeUrl;
    private static volatile String bridgeToken;
    private static volatile HttpClient http;
    private static ScheduledExecutorService executor;
    private static final CopyOnWriteArrayList<Runnable> SESSION_LISTENERS = new CopyOnWriteArrayList<>();

    private MapleBridgeClient() { }

    public static void addSessionListener(Runnable listener) {
        if (listener != null) {
            SESSION_LISTENERS.addIfAbsent(listener);
        }
    }

    public static void removeSessionListener(Runnable listener) {
        if (listener != null) {
            SESSION_LISTENERS.remove(listener);
        }
    }

    private static void notifySessionListeners() {
        for (Runnable listener : SESSION_LISTENERS) {
            try {
                listener.run();
            } catch (Exception ignored) { }
        }
    }

    public static synchronized void startFromEnv() {
        MapleLanguage.resolveInitialFromEnv(System.getenv("MAPLE_LANGUAGE"));
        startWithEndpoint(System.getenv("MAPLE_BRIDGE_URL"), System.getenv("MAPLE_BRIDGE_TOKEN"));
    }

    static synchronized void startWithEndpoint(String url, String token) {
        stopInternal(false);
        if (url == null || url.isBlank() || token == null || token.isBlank()) {
            resetFailClosed();
            return;
        }
        bridgeUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        bridgeToken = token.trim();
        consecutiveFailures = 0;
        hasPolledSession = false;
        VERIFIED_CACHE.clear();
        LOOKUP_IN_FLIGHT.clear();
        clearPendingLookups();
        BATCH_FLUSH_SCHEDULED.set(false);
        synchronized (SERVER_REPORT_LOCK) {
            SERVER_TRACKER.reset();
            lastReportedServer = null;
        }
        http = SHARED_HTTP;

        MapleIdentity.setProvider(uuid -> {
            if (uuid == null) return false;
            if (hasPolledSession && !current.signedIn()) {
                return false;
            }
            String normalized = normalizeUuid(uuid);
            VerifiedCacheEntry cached = VERIFIED_CACHE.get(normalized);
            long now = System.currentTimeMillis();
            if (cached != null && now < cached.expiresAtMs()) {
                return cached.verified();
            }
            schedulePlayerLookup(uuid.toString());
            return cached != null && cached.verified();
        });

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "MapleBridgeClient");
            t.setDaemon(true);
            return t;
        });
        MapleSocialClient.onEndpointStarted();
        executor.execute(MapleBridgeClient::pollSessionLoop);
    }

    static synchronized void stopForTesting() {
        stopInternal(true, false);
    }

    public static synchronized void shutdownOnExit() {
        stopInternal(true, true);
    }

    private static synchronized void stopInternal(boolean clearProvider) {
        stopInternal(clearProvider, false);
    }

    private static synchronized void stopInternal(boolean clearProvider, boolean sendOfflineHeartbeat) {
        if (sendOfflineHeartbeat) {
            MapleSocialClient.onEndpointStopped(true);
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if (!sendOfflineHeartbeat) {
            MapleSocialClient.onEndpointStopped(false);
        }
        bridgeUrl = null;
        bridgeToken = null;
        http = null;
        consecutiveFailures = 0;
        hasPolledSession = false;
        LOOKUP_IN_FLIGHT.clear();
        clearPendingLookups();
        BATCH_FLUSH_SCHEDULED.set(false);
        synchronized (SERVER_REPORT_LOCK) {
            SERVER_TRACKER.reset();
            lastReportedServer = null;
        }
        if (clearProvider) {
            resetFailClosed();
        }
    }

    static String bridgeUrl() { return bridgeUrl; }
    static String bridgeToken() { return bridgeToken; }
    static HttpClient httpClient() { return http; }
    static ScheduledExecutorService executor() { return executor; }

    private static CachedAsset cachedAsset(String url) {
        synchronized (ASSET_CACHE) {
            return ASSET_CACHE.get(url);
        }
    }

    private static void cacheAsset(String url, CachedAsset asset) {
        synchronized (ASSET_CACHE) {
            CachedAsset previous = ASSET_CACHE.remove(url);
            if (previous != null) assetCacheBytes -= previous.bytes().length;
            long size = asset.bytes().length;
            if (size > MAX_ASSET_CACHE_BYTES) return;
            ASSET_CACHE.put(url, asset);
            assetCacheBytes += size;
            var entries = ASSET_CACHE.entrySet().iterator();
            while ((ASSET_CACHE.size() > MAX_CACHED_ASSETS || assetCacheBytes > MAX_ASSET_CACHE_BYTES) && entries.hasNext()) {
                CachedAsset evicted = entries.next().getValue();
                assetCacheBytes -= evicted.bytes().length;
                entries.remove();
            }
        }
    }

    private static void clearAssetCache() {
        synchronized (ASSET_CACHE) {
            ASSET_CACHE.clear();
            assetCacheBytes = 0;
        }
    }

    private static void cacheVerified(String uuid, VerifiedCacheEntry entry) {
        if (uuid == null || uuid.isEmpty()) return;
        synchronized (VERIFIED_CACHE) {
            VERIFIED_CACHE.put(uuid, entry);
            long now = System.currentTimeMillis();
            VERIFIED_CACHE.entrySet().removeIf(cached -> cached.getValue().expiresAtMs() <= now);
            var keys = VERIFIED_CACHE.keySet().iterator();
            while (VERIFIED_CACHE.size() > MAX_VERIFIED_CACHE_ENTRIES && keys.hasNext()) {
                VERIFIED_CACHE.remove(keys.next());
            }
        }
    }

    private record BoundedResponse(int statusCode, String body) { }

    private static BoundedResponse sendBounded(HttpClient client, HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            byte[] bytes = readBounded(body, MAX_BRIDGE_RESPONSE_BYTES);
            if (bytes.length > MAX_BRIDGE_RESPONSE_BYTES) {
                throw new IOException("Maple bridge response exceeded the 1 MiB limit.");
            }
            return new BoundedResponse(response.statusCode(), new String(bytes, StandardCharsets.UTF_8));
        }
    }

    static void handleSocialUnauthorized() {
        clearSessionState();
    }

    public static SessionSnapshot currentSession() {
        return current;
    }

    public static List<OwnedCosmetic> ownedCosmetics() {
        return ownedCosmetics;
    }

    /** Fetches the authenticated player's owned Maple cosmetics catalog asynchronously via {@code GET /v1/cosmetics}. */
    public static java.util.concurrent.CompletableFuture<List<OwnedCosmetic>> refreshOwnedCosmeticsAsync() {
        String url = bridgeUrl;
        String token = bridgeToken;
        HttpClient client = http;
        ScheduledExecutorService exec = executor;
        if (!current.signedIn() || url == null || token == null || client == null || exec == null || exec.isShutdown()) {
            ownedCosmetics = List.of();
            return java.util.concurrent.CompletableFuture.completedFuture(List.of());
        }
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/v1/cosmetics"))
                    .timeout(Duration.ofSeconds(4))
                    .header("Authorization", "Bearer " + token)
                    .GET()
                    .build();
                BoundedResponse resp = sendBounded(client, req);
                if (resp.statusCode() == 401 || resp.statusCode() == 403) {
                    clearSessionState();
                    return List.<OwnedCosmetic>of();
                }
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    return ownedCosmetics;
                }
                JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
                List<OwnedCosmetic> parsed = new ArrayList<>();
                if (root.has("cosmetics") && root.get("cosmetics").isJsonArray()) {
                    for (JsonElement el : root.getAsJsonArray("cosmetics")) {
                        if (!el.isJsonObject()) continue;
                        JsonObject obj = el.getAsJsonObject();
                        String id = strField(obj, "id");
                        if (id == null || id.isBlank()) continue;
                        String kind = strField(obj, "kind");
                        if (kind == null || kind.isBlank()) kind = strField(obj, "category");
                        String name = strField(obj, "name");
                        String tex = strField(obj, "textureUrl");
                        String modelFormat = strField(obj, "modelFormat");
                        String assetVersion = strField(obj, "assetVersion");
                        String modelUrl = strField(obj, "modelUrl");
                        String modelSha256 = MaplePlatformState.normalizeSha256Hex(strField(obj, "modelSha256"));
                        String textureSha256 = MaplePlatformState.normalizeSha256Hex(strField(obj, "textureSha256"));
                        boolean eq = boolField(obj, "equipped");
                        SpriteSheetSpec animation = parseAnimationSpec(obj);
                        parsed.add(new OwnedCosmetic(
                            id, kind, name, tex, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, eq, animation
                        ));
                    }
                }
                ownedCosmetics = Collections.unmodifiableList(parsed);
                notifySessionListeners();
                return ownedCosmetics;
            } catch (Exception e) {
                CoreLog.warn("Failed to refresh owned cosmetics from launcher", e);
                return ownedCosmetics;
            }
        }, exec);
    }

    /** Equips or unequips an owned Maple cosmetic via {@code PATCH /v1/cosmetics/equipped} and syncs live session state. */
    public static java.util.concurrent.CompletableFuture<Boolean> setCosmeticEquippedAsync(String cosmeticId, boolean equipped) {
        String url = bridgeUrl;
        String token = bridgeToken;
        HttpClient client = http;
        ScheduledExecutorService exec = executor;
        if (!current.signedIn() || cosmeticId == null || cosmeticId.isBlank()
            || url == null || token == null || client == null || exec == null || exec.isShutdown()) {
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        }
        final String cleanId = cosmeticId.trim();
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                JsonObject body = new JsonObject();
                body.addProperty("cosmeticId", cleanId);
                body.addProperty("equipped", equipped);
                HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/v1/cosmetics/equipped"))
                    .timeout(Duration.ofSeconds(5))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
                BoundedResponse resp = sendBounded(client, req);
                if (resp.statusCode() == 401 || resp.statusCode() == 403) {
                    clearSessionState();
                    return false;
                }
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    return false;
                }
                refreshSession();
                refreshOwnedCosmeticsAsync();
                return true;
            } catch (Exception e) {
                CoreLog.warn("Failed to update equipped cosmetic", e);
                return false;
            }
        }, exec);
    }

    /** Unequips every currently equipped Maple cosmetic via {@code PATCH /v1/cosmetics/equipped}. */
    public static java.util.concurrent.CompletableFuture<Boolean> unequipAllCosmeticsAsync() {
        List<MaplePlatformState.Cosmetic> active = MaplePlatformState.current().cosmetics();
        if (active.isEmpty() || !current.signedIn()) {
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        }
        List<String> ids = new ArrayList<>();
        for (MaplePlatformState.Cosmetic c : active) {
            if (c != null && c.id() != null && !c.id().isBlank()) ids.add(c.id());
        }
        if (ids.isEmpty()) {
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        }
        String url = bridgeUrl;
        String token = bridgeToken;
        HttpClient client = http;
        ScheduledExecutorService exec = executor;
        if (url == null || token == null || client == null || exec == null || exec.isShutdown()) {
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        }
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            boolean anyOk = false;
            for (String id : ids) {
                try {
                    JsonObject body = new JsonObject();
                    body.addProperty("cosmeticId", id);
                    body.addProperty("equipped", false);
                    HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/v1/cosmetics/equipped"))
                        .timeout(Duration.ofSeconds(5))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build();
                    BoundedResponse resp = sendBounded(client, req);
                    if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                        anyOk = true;
                    }
                } catch (Exception ignored) { }
            }
            if (anyOk) {
                refreshSession();
                refreshOwnedCosmeticsAsync();
            }
            return anyOk;
        }, exec);
    }

    private static void pollSessionLoop() {
        refreshSession();
        ScheduledExecutorService exec = executor;
        if (exec == null || exec.isShutdown()) return;
        long delaySec = consecutiveFailures <= 0
            ? BASE_POLL_SECONDS
            : Math.min(MAX_POLL_SECONDS, BASE_POLL_SECONDS << Math.min(3, consecutiveFailures));
        exec.schedule(MapleBridgeClient::pollSessionLoop, delaySec, TimeUnit.SECONDS);
    }

    public static void refreshSession() {
        if (bridgeUrl == null || bridgeToken == null || http == null) return;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(bridgeUrl + "/v1/session"))
                .timeout(Duration.ofSeconds(3))
                .header("Authorization", "Bearer " + bridgeToken)
                .GET()
                .build();
            BoundedResponse resp = sendBounded(http, req);
            if (resp.statusCode() == 401 || resp.statusCode() == 403) {
                consecutiveFailures++;
                clearSessionState();
                return;
            }
            if (resp.statusCode() != 200) {
                recordFailure();
                return;
            }

            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            String sessionLang = strField(root, "language");
            if (sessionLang != null && !sessionLang.isBlank()) {
                MapleLanguage.setActive(sessionLang);
            }
            boolean signedIn = boolField(root, "signedIn");
            hasPolledSession = true;
            if (!signedIn) {
                consecutiveFailures = 0;
                clearSessionState();
                return;
            }
            String accountId = strField(root, "accountId");
            String username = strField(root, "username");
            String mcUuid = strField(root, "minecraftUuid");
            boolean verified = boolField(root, "verifiedPlayer");
            boolean maplePlus = boolField(root, "maplePlus") || boolField(root, "maplePlusActive");
            String maplePlusExpiresAt = strField(root, "maplePlusExpiresAt");
            String badge = strField(root, "badge");
            if (badge == null || badge.isBlank()) badge = "none";
            String role = strField(root, "role");
            String tokenScope = strField(root, "tokenScope");
            List<String> scopes = parseStringList(root.get("scopes"));
            Map<String, Boolean> features = parseFeaturesMap(root.get("features"));
            List<String> approvedCdnHosts = parseStringList(root.get("approvedCdnHosts"));
            String syncedAtIso = strField(root, "syncedAtIso");

            String rawRank = parseRoleString(root);
            if (role == null || role.isBlank()) role = rawRank;
            List<MapleBadge> badges = parseBadgesFromObject(root, role);
            List<MapleBadge> explicitBadges = parseBadgesFromObject(root, null);
            MapleRank rank = MaplePlatformState.deriveRank(rawRank, badges, maplePlus, signedIn);
            MapleBadge equippedBadge = parseSingleBadgeField(root, explicitBadges, role);

            List<EquippedCosmetic> cosmetics = new ArrayList<>();
            List<MaplePlatformState.Cosmetic> coreCosmetics = new ArrayList<>();
            if (root.has("cosmetics") && root.get("cosmetics").isJsonArray()) {
                parseCosmetics(root.getAsJsonArray("cosmetics"), cosmetics, coreCosmetics);
            }

            MaplePlatformState.Snapshot coreSnap = new MaplePlatformState.Snapshot(
                signedIn,
                accountId,
                username,
                mcUuid,
                verified,
                maplePlus,
                maplePlusExpiresAt,
                badge,
                rank,
                equippedBadge,
                badges,
                coreCosmetics,
                tokenScope,
                scopes,
                features,
                approvedCdnHosts,
                syncedAtIso
            );
            MaplePlatformState.setSnapshot(coreSnap);
            SocialData.setCosmetics(coreSnap::allEquippedCosmeticNames);

            long now = System.currentTimeMillis();
            if (root.has("verifiedUuids") && root.get("verifiedUuids").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("verifiedUuids")) {
                    if (el.isJsonPrimitive()) {
                        cacheVerified(normalizeUuid(el.getAsString()), new VerifiedCacheEntry(true, now + VERIFIED_TTL_MS));
                    }
                }
            }
            if (verified && mcUuid != null && !mcUuid.isBlank()) {
                cacheVerified(normalizeUuid(mcUuid), new VerifiedCacheEntry(true, now + VERIFIED_TTL_MS));
            }

            consecutiveFailures = 0;
            SessionSnapshot next = new SessionSnapshot(
                signedIn,
                accountId,
                username,
                mcUuid,
                verified,
                maplePlus,
                maplePlusExpiresAt,
                badge,
                role,
                rank,
                equippedBadge,
                badges,
                List.copyOf(cosmetics),
                tokenScope,
                List.copyOf(scopes),
                Collections.unmodifiableMap(features),
                List.copyOf(approvedCdnHosts),
                syncedAtIso
            );
            current = next;
            MapleSocialClient.onSessionUpdated(true, mcUuid);
            notifySessionListeners();
        } catch (Exception e) {
            recordFailure();
            CoreLog.warn("Maple bridge session check could not reach launcher", e);
        }
    }

    private static List<MapleBadge> parseBadgesFromObject(JsonObject root, String role) {
        List<MapleBadge> descriptorBadges = new ArrayList<>();
        List<String> rawBadgeIds = new ArrayList<>();
        collectBadgeEntries(root.get("badgeDetails"), descriptorBadges, rawBadgeIds);
        collectBadgeEntries(root.get("badges"), descriptorBadges, rawBadgeIds);
        return MapleBadge.normalizeAllBadges(descriptorBadges, role, rawBadgeIds);
    }

    private static MapleBadge parseBadgeDescriptorObj(JsonObject obj, boolean forceEquipped) {
        if (obj == null) return null;
        String id = strField(obj, "id");
        String label = strField(obj, "label");
        if (label == null || label.isBlank()) label = strField(obj, "name");
        String category = strField(obj, "category");
        String colorToken = strField(obj, "colorToken");
        int priority = intField(obj, "priority", 0);
        boolean equipped = forceEquipped || !obj.has("equipped") || boolField(obj, "equipped");
        String expiresAtIso = strField(obj, "expiresAtIso");
        String iconUrl = strField(obj, "iconUrl");
        String partnerId = strField(obj, "partnerId");
        return MapleBadge.fromDescriptor(
            id, label, category, colorToken, priority, equipped, expiresAtIso, iconUrl, partnerId
        );
    }

    private static String parseRoleString(JsonObject obj) {
        if (obj == null) return null;
        String rank = strField(obj, "rank");
        if (rank != null && !rank.isBlank()) return rank;
        String role = strField(obj, "role");
        if (role != null && !role.isBlank()) return role;
        if (obj.has("primaryRole") && obj.get("primaryRole").isJsonObject()) {
            JsonObject pr = obj.getAsJsonObject("primaryRole");
            String slug = strField(pr, "slug");
            String id = strField(pr, "id");
            if (slug != null && !slug.isBlank()
                && MapleRank.fromWire(slug, false, true) != MapleRank.REGULAR) {
                return slug;
            }
            if (id != null && !id.isBlank()
                && MapleRank.fromWire(id, false, true) != MapleRank.REGULAR) {
                return id;
            }
            return (slug != null && !slug.isBlank()) ? slug : id;
        }
        return null;
    }

    private static MapleBadge parseSingleBadgeField(
        JsonObject root,
        List<MapleBadge> fallbackBadges,
        String roleStr
    ) {
        if (root.has("equippedBadge")) {
            JsonElement el = root.get("equippedBadge");
            if (el == null || el.isJsonNull()) {
                return null;
            }
            if (el.isJsonObject()) {
                MapleBadge parsed = parseBadgeDescriptorObj(el.getAsJsonObject(), true);
                return (parsed != null && !parsed.isRankOnly()) ? parsed : null;
            }
        }
        if (root.has("equippedBadgeId")) {
            JsonElement idEl = root.get("equippedBadgeId");
            if (idEl == null || idEl.isJsonNull()) {
                return null;
            }
            if (idEl.isJsonPrimitive()) {
                String wanted = idEl.getAsString().trim();
                if (wanted.isEmpty()) return null;
                if (fallbackBadges != null) {
                    for (MapleBadge candidate : fallbackBadges) {
                        if (candidate != null && !candidate.isRankOnly() && wanted.equalsIgnoreCase(candidate.id())) {
                            return candidate;
                        }
                    }
                }
                return null;
            }
        }
        MapleBadge roleBadge = MapleBadge.fromId(roleStr);
        if (fallbackBadges != null && roleBadge != null) {
            List<MapleBadge> filtered = new ArrayList<>();
            for (MapleBadge candidate : fallbackBadges) {
                if (candidate != null && !candidate.id().equalsIgnoreCase(roleBadge.id())) {
                    filtered.add(candidate);
                }
            }
            return MaplePlatformState.deriveFirstPostNameBadge(filtered);
        }
        return MaplePlatformState.deriveFirstPostNameBadge(fallbackBadges);
    }

    private static void collectBadgeEntries(
        JsonElement el,
        List<MapleBadge> descriptorBadges,
        List<String> rawBadgeIds
    ) {
        if (el == null || !el.isJsonArray()) return;
        for (JsonElement item : el.getAsJsonArray()) {
            if (item.isJsonPrimitive()) {
                rawBadgeIds.add(item.getAsString());
            } else if (item.isJsonObject()) {
                MapleBadge parsed = parseBadgeDescriptorObj(item.getAsJsonObject(), false);
                if (parsed != null) {
                    descriptorBadges.add(parsed);
                }
            }
        }
    }

    private static void parseCosmetics(
        JsonArray arr,
        List<EquippedCosmetic> cosmetics,
        List<MaplePlatformState.Cosmetic> coreCosmetics
    ) {
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String id = strField(obj, "id");
            String kind = strField(obj, "kind");
            if (kind == null || kind.isBlank()) kind = strField(obj, "category");
            String name = strField(obj, "name");
            String tex = strField(obj, "textureUrl");
            String modelFormat = strField(obj, "modelFormat");
            String assetVersion = strField(obj, "assetVersion");
            String modelUrl = strField(obj, "modelUrl");
            String modelSha256 = MaplePlatformState.normalizeSha256Hex(strField(obj, "modelSha256"));
            String textureSha256 = MaplePlatformState.normalizeSha256Hex(strField(obj, "textureSha256"));
            SpriteSheetSpec animation = parseAnimationSpec(obj);
            if (cosmetics != null) {
                cosmetics.add(new EquippedCosmetic(
                    id, kind, name, tex, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, animation
                ));
            }
            coreCosmetics.add(new MaplePlatformState.Cosmetic(
                id, kind, name, tex, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, animation
            ));
        }
    }

    private static SpriteSheetSpec parseAnimationSpec(JsonObject cosmeticObj) {
        if (cosmeticObj == null) return null;
        JsonObject animObj = null;
        if (cosmeticObj.has("animation") && cosmeticObj.get("animation").isJsonObject()) {
            animObj = cosmeticObj.getAsJsonObject("animation");
        } else if (cosmeticObj.has("metadata") && cosmeticObj.get("metadata").isJsonObject()) {
            JsonObject meta = cosmeticObj.getAsJsonObject("metadata");
            if (meta.has("animation") && meta.get("animation").isJsonObject()) {
                animObj = meta.getAsJsonObject("animation");
            }
        }
        if (animObj == null) return null;
        String format = strField(animObj, "format");
        String layout = strField(animObj, "layout");
        boolean animatedFlag = boolField(animObj, "animated");
        int frameWidth = intField(animObj, "frameWidth");
        int frameHeight = intField(animObj, "frameHeight");
        int frameCount = intField(animObj, "frameCount");
        int columns = intField(animObj, "columns");
        int rows = intField(animObj, "rows");
        double fps = doubleField(animObj, "fps");
        double frameTimeMs = doubleField(animObj, "frameTimeMs");
        String playbackOrder = strField(animObj, "playbackOrder");
        Boolean loop = animObj.has("loop") && animObj.get("loop").isJsonPrimitive()
            ? animObj.get("loop").getAsBoolean()
            : null;
        int[] explicitFrames = null;
        if (animObj.has("frames") && animObj.get("frames").isJsonArray()) {
            JsonArray fa = animObj.getAsJsonArray("frames");
            if (!fa.isEmpty() && fa.size() <= SpriteSheetSpec.MAX_SEQUENCE_LENGTH) {
                explicitFrames = new int[fa.size()];
                for (int i = 0; i < fa.size(); i++) {
                    JsonElement fe = fa.get(i);
                    if (!fe.isJsonPrimitive() || !fe.getAsJsonPrimitive().isNumber()) {
                        explicitFrames = null;
                        break;
                    }
                    explicitFrames[i] = fe.getAsInt();
                }
            }
        }
        return SpriteSheetSpec.fromFields(
            format, layout, animatedFlag, frameWidth, frameHeight, frameCount,
            columns, rows, fps, frameTimeMs, playbackOrder, explicitFrames, loop
        );
    }

    private static int intField(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return 0;
        try {
            return obj.get(key).getAsInt();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static double doubleField(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return 0.0;
        try {
            return obj.get(key).getAsDouble();
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    private static void recordFailure() {
        int count = ++consecutiveFailures;
        if (count >= FAIL_CLOSED_THRESHOLD) {
            clearSessionState();
        }
    }

    private static void clearSessionState() {
        current = SessionSnapshot.OFFLINE;
        ownedCosmetics = List.of();
        MaplePlatformState.clear();
        SocialData.setCosmetics(null);
        MapleSocialClient.onSessionUpdated(false, null);
        VERIFIED_CACHE.clear();
        clearAssetCache();
        notifySessionListeners();
    }

    private static void resetFailClosed() {
        MapleIdentity.setProvider(null);
        clearSessionState();
    }

    private static void schedulePlayerLookup(String rawUuid) {
        ScheduledExecutorService exec = executor;
        if (bridgeUrl == null || bridgeToken == null || http == null || exec == null || exec.isShutdown()) return;
        String key = normalizeUuid(rawUuid);
        if (key.isEmpty() || !LOOKUP_IN_FLIGHT.add(key)) return;
        synchronized (PENDING_UUIDS_LOCK) {
            if (pendingLookupCount >= MAX_PENDING_LOOKUPS) {
                LOOKUP_IN_FLIGHT.remove(key);
                return;
            }
            PENDING_UUIDS.add(rawUuid);
            pendingLookupCount++;
        }
        if (BATCH_FLUSH_SCHEDULED.compareAndSet(false, true)) {
            exec.execute(MapleBridgeClient::flushPendingLookups);
        }
    }

    private static void flushPendingLookups() {
        BATCH_FLUSH_SCHEDULED.set(false);
        String url = bridgeUrl;
        String token = bridgeToken;
        HttpClient client = http;
        if (url == null || token == null || client == null) {
            clearPendingLookups();
            LOOKUP_IN_FLIGHT.clear();
            return;
        }

        List<String> batchRaw = new ArrayList<>();
        List<String> batchKeys = new ArrayList<>();
        while (batchRaw.size() < MAX_LOOKUP_BATCH) {
            String next = pollPendingLookup();
            if (next == null) break;
            String key = normalizeUuid(next);
            if (!key.isEmpty()) {
                batchRaw.add(next);
                batchKeys.add(key);
            }
        }
        if (batchRaw.isEmpty()) {
            return;
        }

        try {
            JsonObject payload = new JsonObject();
            JsonArray arr = new JsonArray();
            for (String u : batchRaw) {
                arr.add(u);
            }
            payload.add("uuids", arr);

            HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/v1/verified-players"))
                .timeout(Duration.ofSeconds(3))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                .build();
            BoundedResponse resp = sendBounded(client, req);
            long now = System.currentTimeMillis();
            if (resp.statusCode() == 401 || resp.statusCode() == 403) {
                clearSessionState();
                for (String key : batchKeys) {
                    cacheVerified(key, new VerifiedCacheEntry(false, now + NEGATIVE_TTL_MS));
                }
            } else if (resp.statusCode() == 200) {
                Set<String> foundKeys = ConcurrentHashMap.newKeySet();
                JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                if (obj.has("players") && obj.get("players").isJsonObject()) {
                    Map<String, MaplePlatformState.VerifiedPlayerProfile> profiles = new LinkedHashMap<>();
                    for (Map.Entry<String, JsonElement> entry : obj.getAsJsonObject("players").entrySet()) {
                        if (!entry.getValue().isJsonObject()) continue;
                        JsonObject pObj = entry.getValue().getAsJsonObject();
                        boolean pVerified = !pObj.has("mapleVerified") || boolField(pObj, "mapleVerified");
                        if (!pVerified) continue;
                        String pUuid = strField(pObj, "minecraftUuid");
                        if (pUuid == null || pUuid.isBlank()) pUuid = entry.getKey();
                        String pNormalized = normalizeUuid(pUuid);
                        String pName = strField(pObj, "username");
                        boolean pPlus = boolField(pObj, "maplePlusActive");
                        String pPlan = strField(pObj, "maplePlusPlanId");
                        String rawRemoteRank = parseRoleString(pObj);
                        List<MapleBadge> pBadges = parseBadgesFromObject(pObj, rawRemoteRank);
                        List<MapleBadge> pExplicitBadges = parseBadgesFromObject(pObj, null);
                        MapleRank pRank = MaplePlatformState.deriveRank(rawRemoteRank, pBadges, pPlus, true);
                        MapleBadge pEquippedBadge = parseSingleBadgeField(pObj, pExplicitBadges, rawRemoteRank);
                        List<MaplePlatformState.Cosmetic> pCosmetics = new ArrayList<>();
                        if (pObj.has("equippedCosmetics") && pObj.get("equippedCosmetics").isJsonArray()) {
                            parseCosmetics(pObj.getAsJsonArray("equippedCosmetics"), null, pCosmetics);
                        }
                        profiles.put(
                            pNormalized,
                            new MaplePlatformState.VerifiedPlayerProfile(
                                pUuid, pName, true, pPlus, pPlan, pRank, pEquippedBadge, pBadges, pCosmetics
                            )
                        );
                        foundKeys.add(pNormalized);
                    }
                    MaplePlatformState.putVerifiedPlayers(profiles);
                }
                if (obj.has("verifiedUuids") && obj.get("verifiedUuids").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("verifiedUuids")) {
                        if (el.isJsonPrimitive()) {
                            foundKeys.add(normalizeUuid(el.getAsString()));
                        }
                    }
                }
                for (String verifiedKey : foundKeys) {
                    if (!verifiedKey.isEmpty()) {
                        cacheVerified(verifiedKey, new VerifiedCacheEntry(true, now + VERIFIED_TTL_MS));
                    }
                }
                if (!foundKeys.isEmpty()) {
                    notifySessionListeners();
                }
                for (String key : batchKeys) {
                    if (!foundKeys.contains(key)) {
                        cacheVerified(key, new VerifiedCacheEntry(false, now + NEGATIVE_TTL_MS));
                    }
                }
            } else {
                for (String key : batchKeys) {
                    cacheVerified(key, new VerifiedCacheEntry(false, now + NEGATIVE_TTL_MS));
                }
            }
        } catch (Exception ignored) {
            long negExp = System.currentTimeMillis() + NEGATIVE_TTL_MS;
            for (String key : batchKeys) {
                cacheVerified(key, new VerifiedCacheEntry(false, negExp));
            }
        } finally {
            for (String key : batchKeys) {
                LOOKUP_IN_FLIGHT.remove(key);
            }
            ScheduledExecutorService exec = executor;
            if (!PENDING_UUIDS.isEmpty() && exec != null && !exec.isShutdown()
                && BATCH_FLUSH_SCHEDULED.compareAndSet(false, true)) {
                exec.execute(MapleBridgeClient::flushPendingLookups);
            }
        }
    }

    private static String pollPendingLookup() {
        synchronized (PENDING_UUIDS_LOCK) {
            String next = PENDING_UUIDS.poll();
            if (next != null) pendingLookupCount--;
            return next;
        }
    }

    private static void clearPendingLookups() {
        synchronized (PENDING_UUIDS_LOCK) {
            PENDING_UUIDS.clear();
            pendingLookupCount = 0;
        }
    }

    private static final CanonicalServerTracker SERVER_TRACKER = new CanonicalServerTracker();
    private static volatile String lastReportedServer = null;
    private static final Object SERVER_REPORT_LOCK = new Object();

    public static void reportServer(String rawServerAddress) {
        if (bridgeUrl == null || bridgeToken == null || http == null || executor == null) return;
        final String clean;
        synchronized (SERVER_REPORT_LOCK) {
            String resolved = SERVER_TRACKER.resolveTransition(rawServerAddress);
            clean = resolved == null ? "" : resolved;
            if (clean.equals(lastReportedServer)) return;
            lastReportedServer = clean;
        }
        MapleSocialClient.onServerChanged(clean);
        executor.execute(() -> {
            try {
                JsonObject payload = new JsonObject();
                if (clean.isEmpty()) {
                    payload.add("serverAddress", com.google.gson.JsonNull.INSTANCE);
                } else {
                    payload.addProperty("serverAddress", clean);
                }
                HttpRequest req = HttpRequest.newBuilder(URI.create(bridgeUrl + "/v1/server"))
                    .timeout(Duration.ofSeconds(3))
                    .header("Authorization", "Bearer " + bridgeToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                    .build();
                HttpResponse<Void> resp = http.send(req, HttpResponse.BodyHandlers.discarding());
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    synchronized (SERVER_REPORT_LOCK) {
                        if (clean.equals(lastReportedServer)) {
                            lastReportedServer = null;
                        }
                    }
                }
            } catch (Exception ignored) {
                synchronized (SERVER_REPORT_LOCK) {
                    if (clean.equals(lastReportedServer)) {
                        lastReportedServer = null;
                    }
                }
            }
        });
    }

    public static CachedAsset getCachedAsset(String url) {
        return url == null ? null : cachedAsset(url);
    }

    /**
     * Downloads and SHA-256 verifies a `.bbmodel` JSON or texture asset from an approved CDN or Maple origin.
     * Supports `If-None-Match` (`304 Not Modified`) and validates `X-Maple-Asset-Sha256` against actual bytes.
     */
    public static AssetDownloadResult fetchVerifiedAsset(String assetUrl, String expectedSha256, boolean requireJson) {
        return fetchVerifiedAssetInternal(assetUrl, expectedSha256, requireJson, false);
    }

    static AssetDownloadResult fetchVerifiedAssetForTesting(String assetUrl, String expectedSha256, boolean requireJson) {
        return fetchVerifiedAssetInternal(assetUrl, expectedSha256, requireJson, true);
    }

    private static AssetDownloadResult fetchVerifiedAssetInternal(
        String assetUrl,
        String expectedSha256,
        boolean requireJson,
        boolean allowLoopbackTest
    ) {
        if (assetUrl == null || assetUrl.isBlank()) {
            return new AssetDownloadResult(AssetDownloadStatus.REJECTED, null, "Missing asset URL.");
        }
        String trimmedUrl = assetUrl.trim();
        boolean approved = MaplePlatformState.isApprovedAssetUrl(trimmedUrl, current.approvedCdnHosts());
        if (!approved && allowLoopbackTest) {
            URI testUri = URI.create(trimmedUrl);
            String host = testUri.getHost();
            approved = "http".equalsIgnoreCase(testUri.getScheme())
                && ("127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host));
        }
        if (!approved) {
            return new AssetDownloadResult(AssetDownloadStatus.REJECTED, null, "Unapproved cosmetic asset host.");
        }

        String normalizedExpected = null;
        if (expectedSha256 != null && !expectedSha256.isBlank()) {
            normalizedExpected = MaplePlatformState.normalizeSha256Hex(expectedSha256);
            if (normalizedExpected == null) {
                return new AssetDownloadResult(AssetDownloadStatus.REJECTED, null, "Invalid SHA-256 descriptor.");
            }
        }

        HttpClient client = http != null ? http : SHARED_HTTP;
        CachedAsset existing = cachedAsset(trimmedUrl);
        try {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(trimmedUrl))
                .timeout(Duration.ofSeconds(4))
                .GET();
            if (existing != null && existing.etag() != null && !existing.etag().isBlank()) {
                reqBuilder.header("If-None-Match", existing.etag());
            }
            HttpResponse<InputStream> resp = client.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = resp.body()) {
                if (resp.statusCode() == 304 && existing != null) {
                    return new AssetDownloadResult(AssetDownloadStatus.NOT_MODIFIED, existing, null);
                }
                if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                    return new AssetDownloadResult(
                        AssetDownloadStatus.REJECTED, null, "HTTP " + resp.statusCode() + " fetching cosmetic asset"
                    );
                }
                byte[] bytes = readBounded(body, MAX_COSMETIC_ASSET_BYTES);
                if (bytes.length > MAX_COSMETIC_ASSET_BYTES) {
                    return new AssetDownloadResult(AssetDownloadStatus.REJECTED, null, "Cosmetic asset size limit exceeded.");
                }
                String actualSha = sha256Hex(bytes);
                String headerSha = resp.headers().firstValue(ASSET_CHECKSUM_HEADER).orElse(null);
                if (headerSha != null && !headerSha.isBlank()) {
                    String normalizedHeader = MaplePlatformState.normalizeSha256Hex(headerSha);
                    if (normalizedHeader == null || !normalizedHeader.equals(actualSha)) {
                        return new AssetDownloadResult(
                            AssetDownloadStatus.REJECTED, null, "X-Maple-Asset-Sha256 header mismatch."
                        );
                    }
                }
                if (normalizedExpected != null && !normalizedExpected.equals(actualSha)) {
                    return new AssetDownloadResult(
                        AssetDownloadStatus.REJECTED, null, "Cosmetic asset SHA-256 mismatch."
                    );
                }
                if (requireJson) {
                    JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
                    if (!parsed.isJsonObject()) {
                        return new AssetDownloadResult(AssetDownloadStatus.REJECTED, null, "Invalid .bbmodel JSON object.");
                    }
                }
                String etag = resp.headers().firstValue("ETag").orElse(null);
                String contentType = resp.headers().firstValue("Content-Type").orElse(null);
                CachedAsset cached = new CachedAsset(bytes, actualSha, etag, contentType);
                cacheAsset(trimmedUrl, cached);
                return new AssetDownloadResult(AssetDownloadStatus.MODIFIED, cached, null);
            }
        } catch (Exception e) {
            return new AssetDownloadResult(AssetDownloadStatus.REJECTED, null, e.getMessage());
        }
    }

    private static byte[] readBounded(InputStream input, int maxBytes) throws IOException {
        return input.readNBytes(maxBytes + 1);
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(bytes);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static List<String> parseStringList(JsonElement el) {
        if (el == null || !el.isJsonArray()) return List.of();
        List<String> out = new ArrayList<>();
        for (JsonElement item : el.getAsJsonArray()) {
            if (item.isJsonPrimitive()) {
                String v = item.getAsString().trim();
                if (!v.isEmpty()) out.add(v);
            }
        }
        return out;
    }

    private static Map<String, Boolean> parseFeaturesMap(JsonElement el) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        if (el == null || !el.isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> entry : el.getAsJsonObject().entrySet()) {
            if (entry.getValue().isJsonPrimitive() && entry.getValue().getAsJsonPrimitive().isBoolean()) {
                out.put(entry.getKey(), entry.getValue().getAsBoolean());
            }
        }
        return out;
    }

    private static String normalizeUuid(UUID uuid) {
        return normalizeUuid(uuid.toString());
    }

    private static String normalizeUuid(String raw) {
        return raw.replace("-", "").trim().toLowerCase(Locale.ROOT);
    }

    private static boolean boolField(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsBoolean();
    }

    private static String strField(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : null;
    }

    private static int intField(JsonObject obj, String key, int fallback) {
        try {
            return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsInt() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
