package dev.cirrus.client.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cirrus.core.identity.MapleBadge;
import dev.cirrus.core.identity.MapleIdentity;
import dev.cirrus.core.identity.MaplePlatformState;
import dev.cirrus.core.log.CoreLog;
import dev.cirrus.core.social.FriendEntry;
import dev.cirrus.core.social.SocialData;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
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
    public record EquippedCosmetic(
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
        public EquippedCosmetic(String id, String kind, String name, String textureUrl) {
            this(id, kind, name, textureUrl, null, null, null, null, null);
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
        List<MapleBadge> badges,
        List<EquippedCosmetic> cosmetics,
        Map<String, Boolean> features,
        String tokenScope,
        List<String> scopes,
        String syncedAtIso
    ) {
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
            this(
                signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus,
                maplePlusExpiresAt, badge, role, badges, cosmetics,
                Map.of(), null, List.of(), null
            );
        }

        public static final SessionSnapshot OFFLINE = new SessionSnapshot(
            false, null, null, null, false, false, null, "none", null, List.of(), List.of(),
            Map.of(), null, List.of(), null
        );
    }

    public record SocialPlayerView(
        String minecraftUuid,
        String username,
        boolean mapleVerified,
        String roleName,
        String roleColorHex,
        String equippedBadgeName,
        String equippedBadgeColorHex,
        boolean maplePlusActive
    ) { }

    public record SocialPresenceView(
        String minecraftUuid,
        String status,
        String clientSurface,
        String serverAddress,
        String lastSeenAtIso,
        boolean hidden
    ) {
        public static final SocialPresenceView OFFLINE = new SocialPresenceView(
            "", "offline", null, null, null, false
        );
    }

    public record SocialFriendView(
        String friendshipId,
        String sinceIso,
        SocialPlayerView player,
        SocialPresenceView presence
    ) { }

    public record SocialFriendRequestView(
        String id,
        String direction,
        String status,
        String senderUuid,
        String recipientUuid,
        String createdAtIso,
        SocialPlayerView player
    ) { }

    public record SocialConversationView(
        String id,
        String peerUuid,
        SocialPlayerView peer,
        SocialPresenceView peerPresence,
        String lastMessageId,
        String lastMessagePreview,
        String lastMessageAtIso,
        int unreadCount,
        boolean canSendDirectMessage,
        String dmDisabledReason
    ) { }

    public record SocialMessageView(
        String id,
        String conversationId,
        String senderUuid,
        String recipientUuid,
        String body,
        String clientNonce,
        String createdAtIso
    ) { }

    public record SocialMessagesPageView(
        String conversationId,
        List<SocialMessageView> messages,
        boolean hasMore,
        String prevCursor,
        String nextCursor
    ) { }

    public record SocialSnapshot(
        List<SocialFriendView> friends,
        List<SocialFriendRequestView> incomingRequests,
        List<SocialFriendRequestView> outgoingRequests,
        List<SocialConversationView> conversations,
        int unreadMessagesCount,
        String cursorIso,
        long syncedAtMs
    ) {
        public static final SocialSnapshot EMPTY = new SocialSnapshot(
            List.of(), List.of(), List.of(), List.of(), 0, null, 0L
        );
    }

    public record SocialActionResult<T>(
        boolean ok,
        int status,
        String errorCode,
        String errorMessage,
        T data
    ) {
        public static <T> SocialActionResult<T> ok(T data) {
            return new SocialActionResult<>(true, 200, null, null, data);
        }

        public static <T> SocialActionResult<T> fail(int status, String code, String message) {
            return new SocialActionResult<>(false, status, code, message, null);
        }
    }

    private record VerifiedCacheEntry(boolean verified, long expiresAtMs) { }

    private static final long BASE_POLL_SECONDS = 20L;
    private static final long MAX_POLL_SECONDS = 160L;
    private static final long HEARTBEAT_INTERVAL_MS = 45_000L;
    private static final long VERIFIED_TTL_MS = 60_000L;
    private static final long NEGATIVE_TTL_MS = 20_000L;
    private static final int FAIL_CLOSED_THRESHOLD = 3;
    private static final int MAX_LOOKUP_BATCH = 50;

    private static volatile SessionSnapshot current = SessionSnapshot.OFFLINE;
    private static volatile SocialSnapshot currentSocial = SocialSnapshot.EMPTY;
    private static volatile boolean hasPolledSession = false;
    private static volatile int consecutiveFailures = 0;
    private static volatile String bootstrapEtag = null;
    private static volatile String eventsCursorIso = null;
    private static volatile long lastPresenceHeartbeatMs = 0L;
    private static final ConcurrentHashMap<String, VerifiedCacheEntry> VERIFIED_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> LOOKUP_IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final ConcurrentLinkedQueue<String> PENDING_UUIDS = new ConcurrentLinkedQueue<>();
    private static final AtomicBoolean BATCH_FLUSH_SCHEDULED = new AtomicBoolean(false);
    private static volatile String bridgeUrl;
    private static volatile String bridgeToken;
    private static volatile HttpClient http;
    private static ScheduledExecutorService executor;
    private static ExecutorService socialExecutor;

    private MapleBridgeClient() { }

    public static synchronized void startFromEnv() {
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
        bootstrapEtag = null;
        eventsCursorIso = null;
        lastPresenceHeartbeatMs = 0L;
        VERIFIED_CACHE.clear();
        LOOKUP_IN_FLIGHT.clear();
        PENDING_UUIDS.clear();
        BATCH_FLUSH_SCHEDULED.set(false);
        synchronized (SERVER_REPORT_LOCK) {
            lastReportedServer = null;
        }
        http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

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
        socialExecutor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "MapleSocialWorker");
            t.setDaemon(true);
            return t;
        });
        executor.execute(MapleBridgeClient::pollSessionLoop);
    }

    static synchronized void stopForTesting() {
        stopInternal(true);
    }

    private static synchronized void stopInternal(boolean clearProvider) {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if (socialExecutor != null) {
            socialExecutor.shutdownNow();
            socialExecutor = null;
        }
        bridgeUrl = null;
        bridgeToken = null;
        http = null;
        consecutiveFailures = 0;
        hasPolledSession = false;
        bootstrapEtag = null;
        eventsCursorIso = null;
        lastPresenceHeartbeatMs = 0L;
        LOOKUP_IN_FLIGHT.clear();
        PENDING_UUIDS.clear();
        BATCH_FLUSH_SCHEDULED.set(false);
        synchronized (SERVER_REPORT_LOCK) {
            lastReportedServer = null;
        }
        if (clearProvider) {
            resetFailClosed();
        }
    }

    public static SessionSnapshot currentSession() {
        return current;
    }

    public static SocialSnapshot currentSocial() {
        return currentSocial;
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
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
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

            List<MapleBadge> badges = parseBadgesFromObject(root, role);

            List<EquippedCosmetic> cosmetics = new ArrayList<>();
            List<MaplePlatformState.Cosmetic> coreCosmetics = new ArrayList<>();
            if (root.has("cosmetics") && root.get("cosmetics").isJsonArray()) {
                parseCosmetics(root.getAsJsonArray("cosmetics"), cosmetics, coreCosmetics);
            } else if (root.has("equippedCosmetics") && root.get("equippedCosmetics").isJsonArray()) {
                parseCosmetics(root.getAsJsonArray("equippedCosmetics"), cosmetics, coreCosmetics);
            }

            Map<String, Boolean> features = parseFeatures(root.get("features"));
            String tokenScope = strField(root, "tokenScope");
            List<String> scopes = parseStringArray(root.get("scopes"));
            String syncedAtIso = strField(root, "syncedAtIso");

            long now = System.currentTimeMillis();
            if (root.has("verifiedUuids") && root.get("verifiedUuids").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("verifiedUuids")) {
                    if (el.isJsonPrimitive()) {
                        VERIFIED_CACHE.put(normalizeUuid(el.getAsString()), new VerifiedCacheEntry(true, now + VERIFIED_TTL_MS));
                    }
                }
            }
            if (verified && mcUuid != null && !mcUuid.isBlank()) {
                VERIFIED_CACHE.put(normalizeUuid(mcUuid), new VerifiedCacheEntry(true, now + VERIFIED_TTL_MS));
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
                badges,
                List.copyOf(cosmetics),
                Map.copyOf(features),
                tokenScope,
                List.copyOf(scopes),
                syncedAtIso
            );
            current = next;

            MaplePlatformState.Snapshot coreSnap = new MaplePlatformState.Snapshot(
                signedIn,
                accountId,
                username,
                mcUuid,
                verified,
                maplePlus,
                maplePlusExpiresAt,
                badge,
                badges,
                coreCosmetics,
                features,
                tokenScope,
                scopes,
                syncedAtIso
            );
            MaplePlatformState.setSnapshot(coreSnap);
            SocialData.setCosmetics(coreSnap::allEquippedCosmeticNames);

            // Opportunistically fetch `/v1/bootstrap` with ETag caching if exposed by bridge.
            refreshBootstrap();

            if (current.signedIn() && current.verifiedPlayer()) {
                long nowMs = System.currentTimeMillis();
                if (nowMs - lastPresenceHeartbeatMs >= HEARTBEAT_INTERVAL_MS) {
                    lastPresenceHeartbeatMs = nowMs;
                    sendPresenceHeartbeatInternal("online", lastReportedServer);
                }
                if (currentSocial.syncedAtMs() == 0L) {
                    refreshSocialBlocking();
                } else {
                    pollSocialEventsInternal();
                }
            } else {
                clearSocialOnly();
            }
        } catch (Exception e) {
            recordFailure();
            CoreLog.warn("Maple bridge session check could not reach launcher", e);
        }
    }

    /**
     * Fetches `/v1/bootstrap` using `If-None-Match` when an ETag is cached.
     * HTTP 304 Not Modified preserves the existing cached state without discarding data.
     */
    public static void refreshBootstrap() {
        String url = bridgeUrl;
        String token = bridgeToken;
        HttpClient client = http;
        if (url == null || token == null || client == null) return;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url + "/v1/bootstrap"))
                .timeout(Duration.ofSeconds(3))
                .header("Authorization", "Bearer " + token)
                .GET();
            String etag = bootstrapEtag;
            if (etag != null && !etag.isBlank()) {
                builder.header("If-None-Match", etag);
            }
            HttpResponse<String> resp = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int code = resp.statusCode();
            if (code == 404) {
                return;
            }
            if (code == 401 || code == 403) {
                consecutiveFailures++;
                clearSessionState();
                return;
            }
            if (code == 304) {
                resp.headers().firstValue("etag").ifPresent(v -> bootstrapEtag = v);
                consecutiveFailures = 0;
                return;
            }
            if (code != 200) {
                return;
            }

            resp.headers().firstValue("etag").ifPresent(v -> bootstrapEtag = v);
            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            boolean verified = boolField(root, "mapleVerified");
            String mcUuid = strField(root, "minecraftUuid");
            String username = strField(root, "username");
            String tokenScope = strField(root, "tokenScope");
            List<String> scopes = parseStringArray(root.get("scopes"));
            Map<String, Boolean> features = parseFeatures(root.get("features"));
            String syncedAtIso = strField(root, "syncedAtIso");
            String role = strField(root, "role");
            String badge = strField(root, "badge");
            if (badge == null || badge.isBlank()) badge = "none";

            boolean maplePlus = false;
            String maplePlusExpiresAt = strField(root, "maplePlusExpiresAt");
            if (root.has("maplePlus")) {
                JsonElement mp = root.get("maplePlus");
                if (mp.isJsonPrimitive()) {
                    maplePlus = mp.getAsBoolean();
                } else if (mp.isJsonObject()) {
                    JsonObject mpObj = mp.getAsJsonObject();
                    maplePlus = boolField(mpObj, "active");
                    String exp = strField(mpObj, "expiresAtIso");
                    if (exp != null) maplePlusExpiresAt = exp;
                }
            }

            List<MapleBadge> badges = parseBadgesFromObject(root, role);
            List<EquippedCosmetic> cosmetics = new ArrayList<>();
            List<MaplePlatformState.Cosmetic> coreCosmetics = new ArrayList<>();
            if (root.has("equippedCosmetics") && root.get("equippedCosmetics").isJsonArray()) {
                parseCosmetics(root.getAsJsonArray("equippedCosmetics"), cosmetics, coreCosmetics);
            } else if (root.has("cosmetics") && root.get("cosmetics").isJsonArray()) {
                parseCosmetics(root.getAsJsonArray("cosmetics"), cosmetics, coreCosmetics);
            }

            SessionSnapshot prev = current;
            String effectiveUuid = (mcUuid != null && !mcUuid.isBlank()) ? mcUuid : prev.minecraftUuid();
            String effectiveUser = (username != null && !username.isBlank()) ? username : prev.username();

            SessionSnapshot next = new SessionSnapshot(
                true,
                prev.accountId(),
                effectiveUser,
                effectiveUuid,
                verified,
                verified && maplePlus,
                maplePlusExpiresAt,
                badge,
                role != null ? role : prev.role(),
                badges,
                List.copyOf(cosmetics),
                Map.copyOf(features),
                tokenScope,
                List.copyOf(scopes),
                syncedAtIso
            );
            current = next;
            hasPolledSession = true;
            consecutiveFailures = 0;

            if (verified && effectiveUuid != null && !effectiveUuid.isBlank()) {
                VERIFIED_CACHE.put(
                    normalizeUuid(effectiveUuid),
                    new VerifiedCacheEntry(true, System.currentTimeMillis() + VERIFIED_TTL_MS)
                );
            }

            MaplePlatformState.Snapshot coreSnap = new MaplePlatformState.Snapshot(
                true,
                prev.accountId(),
                effectiveUser,
                effectiveUuid,
                verified,
                verified && maplePlus,
                maplePlusExpiresAt,
                badge,
                badges,
                coreCosmetics,
                features,
                tokenScope,
                scopes,
                syncedAtIso
            );
            MaplePlatformState.setSnapshot(coreSnap);
            SocialData.setCosmetics(coreSnap::allEquippedCosmeticNames);
        } catch (Exception e) {
            CoreLog.warn("Maple bridge bootstrap check failed", e);
        }
    }

    // ---- Social Friends, Presence & 1-to-1 DM Bridge Operations ---------------------------------------------

    public static CompletableFuture<SocialActionResult<SocialSnapshot>> refreshSocialAsync() {
        return runSocialAsync(MapleBridgeClient::refreshSocialBlocking);
    }

    public static CompletableFuture<SocialActionResult<List<SocialPlayerView>>> searchPlayersAsync(String query) {
        return runSocialAsync(() -> {
            String trimmed = query == null ? "" : query.trim();
            if (trimmed.length() < 2) {
                return SocialActionResult.fail(400, "VALIDATION_ERROR", "Enter at least 2 characters.");
            }
            SocialActionResult<JsonObject> res = bridgeGet("/v1/social/players/search?q=" + urlEnc(trimmed) + "&limit=20");
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            List<SocialPlayerView> out = new ArrayList<>();
            if (res.data().has("players") && res.data().get("players").isJsonArray()) {
                for (JsonElement el : res.data().getAsJsonArray("players")) {
                    if (el.isJsonObject()) out.add(parseSocialPlayer(el.getAsJsonObject()));
                }
            }
            return SocialActionResult.ok(List.copyOf(out));
        });
    }

    public static CompletableFuture<SocialActionResult<String>> sendFriendRequestAsync(String target) {
        return runSocialAsync(() -> {
            String clean = target == null ? "" : target.trim();
            if (clean.isEmpty()) {
                return SocialActionResult.fail(400, "VALIDATION_ERROR", "Enter a player username or UUID.");
            }
            JsonObject body = new JsonObject();
            body.addProperty("target", clean);
            SocialActionResult<JsonObject> res = bridgePost("/v1/social/friends/requests", body);
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            String action = strField(res.data(), "action");
            refreshSocialBlocking();
            return SocialActionResult.ok("accepted_mutual".equals(action) ? "Friend request accepted." : "Friend request sent.");
        });
    }

    public static CompletableFuture<SocialActionResult<Void>> acceptFriendRequestAsync(String requestId) {
        return runSocialAsync(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("requestId", requestId);
            SocialActionResult<JsonObject> res = bridgePost("/v1/social/friends/requests/accept", body);
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            refreshSocialBlocking();
            return SocialActionResult.ok(null);
        });
    }

    public static CompletableFuture<SocialActionResult<Void>> rejectFriendRequestAsync(String requestId) {
        return runSocialAsync(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("requestId", requestId);
            SocialActionResult<JsonObject> res = bridgePost("/v1/social/friends/requests/reject", body);
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            refreshSocialBlocking();
            return SocialActionResult.ok(null);
        });
    }

    public static CompletableFuture<SocialActionResult<Void>> cancelFriendRequestAsync(String requestId) {
        return runSocialAsync(() -> {
            SocialActionResult<JsonObject> res = bridgeDelete("/v1/social/friends/requests?requestId=" + urlEnc(requestId));
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            refreshSocialBlocking();
            return SocialActionResult.ok(null);
        });
    }

    public static CompletableFuture<SocialActionResult<Void>> removeFriendAsync(String targetUuid) {
        return runSocialAsync(() -> {
            SocialActionResult<JsonObject> res = bridgeDelete("/v1/social/friends?targetUuid=" + urlEnc(targetUuid));
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            refreshSocialBlocking();
            return SocialActionResult.ok(null);
        });
    }

    public static CompletableFuture<SocialActionResult<SocialConversationView>> openConversationAsync(String peerUuidOrUsername) {
        return runSocialAsync(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("target", peerUuidOrUsername == null ? "" : peerUuidOrUsername.trim());
            SocialActionResult<JsonObject> res = bridgePost("/v1/social/conversations", body);
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            JsonObject convObj = res.data().getAsJsonObject("conversation");
            if (convObj == null) {
                return SocialActionResult.fail(502, "INVALID_RESPONSE", "Conversation response missing.");
            }
            SocialConversationView conv = parseConversation(convObj);
            refreshSocialBlocking();
            return SocialActionResult.ok(conv);
        });
    }

    public static CompletableFuture<SocialActionResult<SocialMessagesPageView>> fetchMessagesAsync(
        String conversationId,
        String beforeCursor,
        String afterCursor
    ) {
        return runSocialAsync(() -> {
            StringBuilder q = new StringBuilder("/v1/social/conversations/messages?conversationId=")
                .append(urlEnc(conversationId))
                .append("&limit=50");
            if (beforeCursor != null && !beforeCursor.isBlank()) {
                q.append("&before=").append(urlEnc(beforeCursor));
            } else if (afterCursor != null && !afterCursor.isBlank()) {
                q.append("&after=").append(urlEnc(afterCursor));
            }
            SocialActionResult<JsonObject> res = bridgeGet(q.toString());
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            JsonObject root = res.data();
            List<SocialMessageView> msgs = new ArrayList<>();
            if (root.has("messages") && root.get("messages").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("messages")) {
                    if (el.isJsonObject()) msgs.add(parseMessage(el.getAsJsonObject()));
                }
            }
            return SocialActionResult.ok(new SocialMessagesPageView(
                strField(root, "conversationId"),
                List.copyOf(msgs),
                boolField(root, "hasMore"),
                strField(root, "prevCursor"),
                strField(root, "nextCursor")
            ));
        });
    }

    public static CompletableFuture<SocialActionResult<SocialMessageView>> sendDirectMessageAsync(
        String conversationId,
        String bodyText,
        String clientNonce
    ) {
        return runSocialAsync(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("conversationId", conversationId);
            body.addProperty("body", bodyText == null ? "" : bodyText);
            if (clientNonce != null && !clientNonce.isBlank()) {
                body.addProperty("clientNonce", clientNonce);
            }
            SocialActionResult<JsonObject> res = bridgePost("/v1/social/conversations/messages", body);
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            JsonObject msgObj = res.data().getAsJsonObject("message");
            if (msgObj == null) {
                return SocialActionResult.fail(502, "INVALID_RESPONSE", "Direct message response missing.");
            }
            SocialMessageView msg = parseMessage(msgObj);
            refreshSocialBlocking();
            return SocialActionResult.ok(msg);
        });
    }

    public static CompletableFuture<SocialActionResult<Void>> markConversationReadAsync(
        String conversationId,
        String lastReadMessageId
    ) {
        return runSocialAsync(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("conversationId", conversationId);
            if (lastReadMessageId != null && !lastReadMessageId.isBlank()) {
                body.addProperty("lastReadMessageId", lastReadMessageId);
            }
            SocialActionResult<JsonObject> res = bridgePost("/v1/social/conversations/read", body);
            if (!res.ok()) return SocialActionResult.fail(res.status(), res.errorCode(), res.errorMessage());
            refreshSocialBlocking();
            return SocialActionResult.ok(null);
        });
    }

    static SocialActionResult<SocialSnapshot> refreshSocialBlocking() {
        if (!current.signedIn() || bridgeUrl == null || bridgeToken == null || http == null) {
            return SocialActionResult.fail(401, "UNAUTHORIZED", "Sign in with your Maple account first.");
        }
        SocialActionResult<JsonObject> friendsRes = bridgeGet("/v1/social/friends");
        if (!friendsRes.ok()) {
            return SocialActionResult.fail(friendsRes.status(), friendsRes.errorCode(), friendsRes.errorMessage());
        }
        SocialActionResult<JsonObject> requestsRes = bridgeGet("/v1/social/friends/requests");
        SocialActionResult<JsonObject> convsRes = bridgeGet("/v1/social/conversations?limit=50");

        List<SocialFriendView> friends = parseFriendsList(friendsRes.data());
        List<SocialFriendRequestView> incoming = new ArrayList<>();
        List<SocialFriendRequestView> outgoing = new ArrayList<>();
        if (requestsRes.ok() && requestsRes.data() != null) {
            parseFriendRequestArray(requestsRes.data().get("incoming"), "incoming", incoming);
            parseFriendRequestArray(requestsRes.data().get("outgoing"), "outgoing", outgoing);
        }
        List<SocialConversationView> conversations = new ArrayList<>();
        int unread = 0;
        if (convsRes.ok() && convsRes.data() != null && convsRes.data().has("conversations")
            && convsRes.data().get("conversations").isJsonArray()) {
            for (JsonElement el : convsRes.data().getAsJsonArray("conversations")) {
                if (el.isJsonObject()) {
                    SocialConversationView conv = parseConversation(el.getAsJsonObject());
                    conversations.add(conv);
                    unread += Math.max(0, conv.unreadCount());
                }
            }
        }
        SocialSnapshot next = new SocialSnapshot(
            List.copyOf(friends),
            List.copyOf(incoming),
            List.copyOf(outgoing),
            List.copyOf(conversations),
            unread,
            eventsCursorIso,
            System.currentTimeMillis()
        );
        currentSocial = next;
        syncCoreSocialData(friends);
        return SocialActionResult.ok(next);
    }

    private static void pollSocialEventsInternal() {
        String path = eventsCursorIso == null || eventsCursorIso.isBlank()
            ? "/v1/social/events?limit=60"
            : "/v1/social/events?after=" + urlEnc(eventsCursorIso) + "&limit=60";
        SocialActionResult<JsonObject> res = bridgeGet(path);
        if (!res.ok() || res.data() == null) return;
        JsonObject root = res.data();
        String nextCursor = strField(root, "cursorIso");
        if (nextCursor != null && !nextCursor.isBlank()) {
            eventsCursorIso = nextCursor;
        }
        boolean needsFullRefresh = false;
        Map<String, SocialPresenceView> presenceUpdates = new LinkedHashMap<>();
        if (root.has("events") && root.get("events").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("events")) {
                if (!el.isJsonObject()) continue;
                JsonObject ev = el.getAsJsonObject();
                String type = strField(ev, "type");
                if ("presence_update".equals(type) && ev.has("presence") && ev.get("presence").isJsonObject()) {
                    SocialPresenceView p = parsePresence(ev.getAsJsonObject("presence"));
                    if (p.minecraftUuid() != null && !p.minecraftUuid().isBlank()) {
                        presenceUpdates.put(normalizeUuid(p.minecraftUuid()), p);
                    }
                } else if ("dm_message".equals(type) || "friend_request".equals(type) || "friendship_created".equals(type)) {
                    needsFullRefresh = true;
                }
            }
        }
        if (needsFullRefresh) {
            refreshSocialBlocking();
        } else if (!presenceUpdates.isEmpty()) {
            SocialSnapshot prev = currentSocial;
            List<SocialFriendView> updatedFriends = new ArrayList<>(prev.friends().size());
            for (SocialFriendView f : prev.friends()) {
                String key = normalizeUuid(f.player().minecraftUuid());
                SocialPresenceView nextPres = presenceUpdates.get(key);
                if (nextPres != null) {
                    updatedFriends.add(new SocialFriendView(f.friendshipId(), f.sinceIso(), f.player(), nextPres));
                } else {
                    updatedFriends.add(f);
                }
            }
            List<SocialConversationView> updatedConvs = new ArrayList<>(prev.conversations().size());
            for (SocialConversationView c : prev.conversations()) {
                String key = normalizeUuid(c.peerUuid());
                SocialPresenceView nextPres = presenceUpdates.get(key);
                if (nextPres != null) {
                    updatedConvs.add(new SocialConversationView(
                        c.id(), c.peerUuid(), c.peer(), nextPres, c.lastMessageId(), c.lastMessagePreview(),
                        c.lastMessageAtIso(), c.unreadCount(), c.canSendDirectMessage(), c.dmDisabledReason()
                    ));
                } else {
                    updatedConvs.add(c);
                }
            }
            SocialSnapshot merged = new SocialSnapshot(
                List.copyOf(updatedFriends),
                prev.incomingRequests(),
                prev.outgoingRequests(),
                List.copyOf(updatedConvs),
                prev.unreadMessagesCount(),
                eventsCursorIso,
                System.currentTimeMillis()
            );
            currentSocial = merged;
            syncCoreSocialData(merged.friends());
        }
        if (boolField(root, "hasMore") && nextCursor != null && !nextCursor.isBlank()) {
            pollSocialEventsInternal();
        }
    }

    private static void sendPresenceHeartbeatInternal(String status, String serverAddress) {
        String url = bridgeUrl;
        String token = bridgeToken;
        HttpClient client = http;
        if (url == null || token == null || client == null || !current.signedIn()) return;
        try {
            JsonObject payload = new JsonObject();
            payload.addProperty("status", status == null || status.isBlank() ? "online" : status);
            if (serverAddress == null || serverAddress.isBlank()) {
                payload.add("serverAddress", JsonNull.INSTANCE);
            } else {
                payload.addProperty("serverAddress", serverAddress.trim());
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/v1/social/presence/heartbeat"))
                .timeout(Duration.ofSeconds(3))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                .build();
            client.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) { }
    }

    private static void syncCoreSocialData(List<SocialFriendView> friends) {
        if (!current.signedIn() || friends == null || friends.isEmpty()) {
            SocialData.setFriends(null);
            return;
        }
        List<FriendEntry> entries = new ArrayList<>(friends.size());
        for (SocialFriendView f : friends) {
            SocialPresenceView pres = f.presence();
            String st = pres != null && pres.status() != null ? pres.status() : "offline";
            String srv = pres != null && pres.serverAddress() != null ? pres.serverAddress().trim() : "";
            FriendEntry.Presence mapped;
            String detail;
            if ("online".equals(st) && !srv.isEmpty()) {
                mapped = FriendEntry.Presence.IN_GAME;
                detail = srv;
            } else if ("online".equals(st)) {
                mapped = FriendEntry.Presence.ONLINE;
                detail = pres != null && "launcher".equals(pres.clientSurface()) ? "Launcher" : "Online";
            } else if ("away".equals(st)) {
                mapped = FriendEntry.Presence.AWAY;
                detail = "Away";
            } else {
                mapped = FriendEntry.Presence.OFFLINE;
                detail = "";
            }
            entries.add(new FriendEntry(f.player().username(), mapped, detail));
        }
        List<FriendEntry> frozen = List.copyOf(entries);
        SocialData.setFriends(() -> frozen);
    }

    private static <T> CompletableFuture<SocialActionResult<T>> runSocialAsync(
        java.util.function.Supplier<SocialActionResult<T>> task
    ) {
        ExecutorService exec = socialExecutor;
        if (exec == null || exec.isShutdown() || bridgeUrl == null || bridgeToken == null || http == null) {
            return CompletableFuture.completedFuture(
                SocialActionResult.fail(401, "UNAUTHORIZED", "Maple Launcher bridge is not connected.")
            );
        }
        return CompletableFuture.supplyAsync(task, exec);
    }

    private static SocialActionResult<JsonObject> bridgeGet(String pathAndQuery) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(bridgeUrl + pathAndQuery))
            .timeout(Duration.ofSeconds(6))
            .header("Authorization", "Bearer " + bridgeToken)
            .GET();
        return executeBridgeJson(b.build());
    }

    private static SocialActionResult<JsonObject> bridgeDelete(String pathAndQuery) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(bridgeUrl + pathAndQuery))
            .timeout(Duration.ofSeconds(6))
            .header("Authorization", "Bearer " + bridgeToken)
            .DELETE();
        return executeBridgeJson(b.build());
    }

    private static SocialActionResult<JsonObject> bridgePost(String pathAndQuery, JsonObject payload) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(bridgeUrl + pathAndQuery))
            .timeout(Duration.ofSeconds(6))
            .header("Authorization", "Bearer " + bridgeToken)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload.toString()));
        return executeBridgeJson(b.build());
    }

    private static SocialActionResult<JsonObject> executeBridgeJson(HttpRequest req) {
        HttpClient client = http;
        if (client == null || bridgeUrl == null || bridgeToken == null) {
            return SocialActionResult.fail(401, "UNAUTHORIZED", "Maple Launcher bridge is offline.");
        }
        try {
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            int code = resp.statusCode();
            JsonObject parsed = null;
            if (resp.body() != null && !resp.body().isBlank()) {
                try {
                    JsonElement el = JsonParser.parseString(resp.body());
                    if (el.isJsonObject()) parsed = el.getAsJsonObject();
                } catch (RuntimeException ignored) { }
            }
            if (code == 401) {
                clearSessionState();
                String msg = parsed != null ? strField(parsed, "error") : null;
                return SocialActionResult.fail(401, "UNAUTHORIZED", msg != null ? msg : "Sign in to your Maple account.");
            }
            if (code >= 200 && code < 300) {
                return SocialActionResult.ok(parsed != null ? parsed : new JsonObject());
            }
            String errCode = parsed != null ? strField(parsed, "code") : null;
            String errMsg = parsed != null ? strField(parsed, "error") : null;
            if (errMsg == null || errMsg.isBlank()) {
                errMsg = "Social request failed (HTTP " + code + ").";
            }
            return SocialActionResult.fail(code, errCode, errMsg);
        } catch (Exception e) {
            return SocialActionResult.fail(503, "NETWORK_UNAVAILABLE", "Could not reach Maple social service.");
        }
    }

    private static List<SocialFriendView> parseFriendsList(JsonObject root) {
        List<SocialFriendView> out = new ArrayList<>();
        if (root == null || !root.has("friends") || !root.get("friends").isJsonArray()) return out;
        for (JsonElement el : root.getAsJsonArray("friends")) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            JsonObject pObj = o.getAsJsonObject("player");
            if (pObj == null) continue;
            SocialPlayerView player = parseSocialPlayer(pObj);
            SocialPresenceView pres = o.has("presence") && o.get("presence").isJsonObject()
                ? parsePresence(o.getAsJsonObject("presence"))
                : SocialPresenceView.OFFLINE;
            out.add(new SocialFriendView(
                strField(o, "friendshipId"),
                strField(o, "sinceIso"),
                player,
                pres
            ));
        }
        return out;
    }

    private static void parseFriendRequestArray(
        JsonElement el,
        String fallbackDirection,
        List<SocialFriendRequestView> out
    ) {
        if (el == null || !el.isJsonArray()) return;
        for (JsonElement item : el.getAsJsonArray()) {
            if (!item.isJsonObject()) continue;
            JsonObject o = item.getAsJsonObject();
            JsonObject pObj = o.getAsJsonObject("player");
            if (pObj == null) continue;
            String dir = strField(o, "direction");
            out.add(new SocialFriendRequestView(
                strField(o, "id"),
                dir != null ? dir : fallbackDirection,
                strField(o, "status"),
                strField(o, "senderUuid"),
                strField(o, "recipientUuid"),
                strField(o, "createdAtIso"),
                parseSocialPlayer(pObj)
            ));
        }
    }

    private static SocialConversationView parseConversation(JsonObject o) {
        JsonObject peerObj = o.getAsJsonObject("peer");
        SocialPlayerView peer = peerObj != null
            ? parseSocialPlayer(peerObj)
            : new SocialPlayerView(strField(o, "peerUuid"), "Player", false, "Player", "#E25303", null, null, false);
        SocialPresenceView pres = o.has("peerPresence") && o.get("peerPresence").isJsonObject()
            ? parsePresence(o.getAsJsonObject("peerPresence"))
            : SocialPresenceView.OFFLINE;
        boolean canSend = !o.has("canSendDirectMessage") || boolField(o, "canSendDirectMessage");
        return new SocialConversationView(
            strField(o, "id"),
            strField(o, "peerUuid"),
            peer,
            pres,
            strField(o, "lastMessageId"),
            strField(o, "lastMessagePreview"),
            strField(o, "lastMessageAtIso"),
            intField(o, "unreadCount", 0),
            canSend,
            strField(o, "dmDisabledReason")
        );
    }

    private static SocialMessageView parseMessage(JsonObject o) {
        return new SocialMessageView(
            strField(o, "id"),
            strField(o, "conversationId"),
            strField(o, "senderUuid"),
            strField(o, "recipientUuid"),
            strField(o, "body"),
            strField(o, "clientNonce"),
            strField(o, "createdAtIso")
        );
    }

    private static SocialPlayerView parseSocialPlayer(JsonObject o) {
        String roleName = null;
        String roleHex = null;
        if (o.has("primaryRole") && o.get("primaryRole").isJsonObject()) {
            JsonObject pr = o.getAsJsonObject("primaryRole");
            roleName = strField(pr, "name");
            roleHex = strField(pr, "iconColorHex");
        }
        String badgeName = null;
        String badgeHex = null;
        if (o.has("equippedBadge") && o.get("equippedBadge").isJsonObject()) {
            JsonObject b = o.getAsJsonObject("equippedBadge");
            badgeName = strField(b, "name");
            if (badgeName == null || badgeName.isBlank()) badgeName = strField(b, "label");
            badgeHex = strField(b, "colorHex");
        }
        return new SocialPlayerView(
            strField(o, "minecraftUuid"),
            strField(o, "username"),
            boolField(o, "mapleVerified"),
            roleName,
            roleHex,
            badgeName,
            badgeHex,
            boolField(o, "maplePlusActive")
        );
    }

    private static SocialPresenceView parsePresence(JsonObject o) {
        String status = strField(o, "status");
        if (status == null || status.isBlank()) status = "offline";
        return new SocialPresenceView(
            strField(o, "minecraftUuid"),
            status,
            strField(o, "clientSurface"),
            strField(o, "serverAddress"),
            strField(o, "lastSeenAtIso"),
            boolField(o, "hidden")
        );
    }

    private static String urlEnc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static List<MapleBadge> parseBadgesFromObject(JsonObject root, String role) {
        List<MapleBadge> descriptorBadges = new ArrayList<>();
        List<String> rawBadgeIds = new ArrayList<>();
        collectBadgeEntries(root.get("badgeDetails"), descriptorBadges, rawBadgeIds);
        collectBadgeEntries(root.get("badges"), descriptorBadges, rawBadgeIds);
        return MapleBadge.normalizeAllBadges(descriptorBadges, role, rawBadgeIds);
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
                JsonObject obj = item.getAsJsonObject();
                String id = strField(obj, "id");
                String label = strField(obj, "label");
                if (label == null || label.isBlank()) label = strField(obj, "name");
                String category = strField(obj, "category");
                String colorToken = strField(obj, "colorToken");
                int priority = intField(obj, "priority", 0);
                boolean equipped = !obj.has("equipped") || boolField(obj, "equipped");
                String expiresAtIso = strField(obj, "expiresAtIso");
                MapleBadge parsed = MapleBadge.fromDescriptor(
                    id, label, category, colorToken, priority, equipped, expiresAtIso
                );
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
            String modelSha256 = strField(obj, "modelSha256");
            String textureSha256 = strField(obj, "textureSha256");
            MaplePlatformState.Cosmetic core = new MaplePlatformState.Cosmetic(
                id, kind, name, tex, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256
            );
            if (cosmetics != null) {
                cosmetics.add(new EquippedCosmetic(
                    core.id(), core.kind(), core.name(), core.textureUrl(),
                    core.modelFormat(), core.assetVersion(), core.modelUrl(),
                    core.modelSha256(), core.textureSha256()
                ));
            }
            coreCosmetics.add(core);
        }
    }

    private static Map<String, Boolean> parseFeatures(JsonElement el) {
        if (el == null) return Map.of();
        Map<String, Boolean> map = new LinkedHashMap<>();
        if (el.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : el.getAsJsonObject().entrySet()) {
                JsonElement v = entry.getValue();
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean()) {
                    map.put(entry.getKey(), v.getAsBoolean());
                } else if (v.isJsonObject() && v.getAsJsonObject().has("enabled")) {
                    map.put(entry.getKey(), boolField(v.getAsJsonObject(), "enabled"));
                }
            }
        } else if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (item.isJsonPrimitive()) {
                    String key = item.getAsString();
                    if (key != null && !key.isBlank()) {
                        map.put(key.trim(), true);
                    }
                }
            }
        }
        return map;
    }

    private static List<String> parseStringArray(JsonElement el) {
        if (el == null || !el.isJsonArray()) return List.of();
        List<String> out = new ArrayList<>();
        for (JsonElement item : el.getAsJsonArray()) {
            if (item.isJsonPrimitive()) {
                String s = item.getAsString();
                if (s != null && !s.isBlank()) out.add(s.trim());
            }
        }
        return out;
    }

    private static void recordFailure() {
        int count = ++consecutiveFailures;
        if (count >= FAIL_CLOSED_THRESHOLD) {
            clearSessionState();
        }
    }

    private static void clearSocialOnly() {
        currentSocial = SocialSnapshot.EMPTY;
        eventsCursorIso = null;
        lastPresenceHeartbeatMs = 0L;
        SocialData.setFriends(null);
    }

    private static void clearSessionState() {
        current = SessionSnapshot.OFFLINE;
        bootstrapEtag = null;
        MaplePlatformState.clear();
        SocialData.setCosmetics(null);
        VERIFIED_CACHE.clear();
        clearSocialOnly();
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
        PENDING_UUIDS.add(rawUuid);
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
            PENDING_UUIDS.clear();
            LOOKUP_IN_FLIGHT.clear();
            return;
        }

        List<String> batchRaw = new ArrayList<>();
        List<String> batchKeys = new ArrayList<>();
        while (batchRaw.size() < MAX_LOOKUP_BATCH) {
            String next = PENDING_UUIDS.poll();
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
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            long now = System.currentTimeMillis();
            if (resp.statusCode() == 401 || resp.statusCode() == 403) {
                clearSessionState();
                for (String key : batchKeys) {
                    VERIFIED_CACHE.put(key, new VerifiedCacheEntry(false, now + NEGATIVE_TTL_MS));
                }
            } else if (resp.statusCode() == 200) {
                Set<String> foundKeys = ConcurrentHashMap.newKeySet();
                JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                if (obj.has("verifiedUuids") && obj.get("verifiedUuids").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("verifiedUuids")) {
                        if (el.isJsonPrimitive()) {
                            String normalized = normalizeUuid(el.getAsString());
                            VERIFIED_CACHE.put(normalized, new VerifiedCacheEntry(true, now + VERIFIED_TTL_MS));
                            foundKeys.add(normalized);
                        }
                    }
                }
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
                        List<MapleBadge> pBadges = parseBadgesFromObject(pObj, null);
                        List<MaplePlatformState.Cosmetic> pCosmetics = new ArrayList<>();
                        if (pObj.has("equippedCosmetics") && pObj.get("equippedCosmetics").isJsonArray()) {
                            parseCosmetics(pObj.getAsJsonArray("equippedCosmetics"), null, pCosmetics);
                        }
                        profiles.put(
                            pNormalized,
                            new MaplePlatformState.VerifiedPlayerProfile(
                                pUuid, pName, true, pPlus, pPlan, pBadges, pCosmetics
                            )
                        );
                        VERIFIED_CACHE.put(pNormalized, new VerifiedCacheEntry(true, now + VERIFIED_TTL_MS));
                        foundKeys.add(pNormalized);
                    }
                    MaplePlatformState.putVerifiedPlayers(profiles);
                }
                for (String key : batchKeys) {
                    if (!foundKeys.contains(key)) {
                        VERIFIED_CACHE.put(key, new VerifiedCacheEntry(false, now + NEGATIVE_TTL_MS));
                    }
                }
            } else {
                for (String key : batchKeys) {
                    VERIFIED_CACHE.put(key, new VerifiedCacheEntry(false, now + NEGATIVE_TTL_MS));
                }
            }
        } catch (Exception ignored) {
            long negExp = System.currentTimeMillis() + NEGATIVE_TTL_MS;
            for (String key : batchKeys) {
                VERIFIED_CACHE.put(key, new VerifiedCacheEntry(false, negExp));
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

    private static volatile String lastReportedServer = null;
    private static final Object SERVER_REPORT_LOCK = new Object();

    public static void reportServer(String rawServerAddress) {
        if (bridgeUrl == null || bridgeToken == null || http == null || executor == null) return;
        String clean = rawServerAddress == null ? "" : rawServerAddress.trim();
        synchronized (SERVER_REPORT_LOCK) {
            if (clean.equals(lastReportedServer)) return;
            lastReportedServer = clean;
        }
        executor.execute(() -> {
            try {
                JsonObject payload = new JsonObject();
                if (clean.isEmpty()) {
                    payload.add("serverAddress", JsonNull.INSTANCE);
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
                } else if (current.signedIn() && current.verifiedPlayer()) {
                    lastPresenceHeartbeatMs = System.currentTimeMillis();
                    sendPresenceHeartbeatInternal("online", clean.isEmpty() ? null : clean);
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

    private static String normalizeUuid(UUID uuid) {
        return normalizeUuid(uuid.toString());
    }

    private static String normalizeUuid(String raw) {
        return raw.replace("-", "").trim().toLowerCase();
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
