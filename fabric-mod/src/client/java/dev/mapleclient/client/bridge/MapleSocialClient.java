package dev.mapleclient.client.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.mapleclient.core.identity.MapleBadge;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.log.CoreLog;
import dev.mapleclient.core.social.FriendEntry;
import dev.mapleclient.core.social.SocialData;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Social protocol client (Friends, Presence, 1-to-1 DMs, Privacy & Reporting) over the
 * authenticated Maple Launcher loopback bridge ({@code /v1/social/*}).
 *
 * <p>Implements the Maple Friends &amp; Chat contract:
 * <ul>
 *   <li>Presence heartbeats every 50s (within 45-60s) with {@code clientSurface: "mod"} and strict {@code serverAddress} validation.</li>
 *   <li>Incremental polling via {@code GET /v1/social/events}: 4s while an active DM chat screen is open, 20s in background.</li>
 *   <li>Honors {@code 429 RATE_LIMITED} {@code retryAfterSeconds} backoff and fails closed on sign-out or {@code 401}.</li>
 *   <li>No WebSockets, no group chats, no typing indicators, no message edits/deletes.</li>
 * </ul>
 */
public final class MapleSocialClient {
    public static final long HEARTBEAT_INTERVAL_MS = 50_000L;
    public static final long EVENTS_ACTIVE_CHAT_INTERVAL_MS = 4_000L;
    public static final long EVENTS_BACKGROUND_INTERVAL_MS = 20_000L;
    public static final int MAX_DM_BODY_LENGTH = 1000;

    private static final Pattern SERVER_ADDR_PATTERN =
        Pattern.compile("^([a-z0-9-]+(?:\\.[a-z0-9-]+)*)(?::(\\d{1,5}))?$");
    private static final Pattern NONCE_PATTERN =
        Pattern.compile("^[A-Za-z0-9._:-]{1,80}$");

    public record PlayerCard(
        String minecraftUuid,
        String username,
        boolean mapleVerified,
        MapleRank rank,
        boolean maplePlusActive,
        MapleBadge equippedBadge
    ) { }

    public record Presence(
        String minecraftUuid,
        String status,
        String clientSurface,
        String serverAddress,
        String lastSeenAtIso,
        String expiresAtIso,
        boolean hidden
    ) {
        public static final Presence OFFLINE =
            new Presence("", "offline", null, null, null, null, false);
    }

    public record FriendItem(
        String friendshipId,
        String sinceIso,
        PlayerCard player,
        Presence presence
    ) { }

    public record FriendRequestItem(
        String id,
        String direction,
        String status,
        String senderUuid,
        String recipientUuid,
        String createdAtIso,
        PlayerCard player
    ) { }

    public record FriendRequestsList(
        List<FriendRequestItem> incoming,
        List<FriendRequestItem> outgoing
    ) {
        public static final FriendRequestsList EMPTY = new FriendRequestsList(List.of(), List.of());
    }

    public record BlockItem(
        String blockedUuid,
        String reason,
        String createdAtIso,
        PlayerCard player
    ) { }

    public record ConversationItem(
        String id,
        String peerUuid,
        PlayerCard peer,
        Presence peerPresence,
        String lastMessageId,
        String lastMessagePreview,
        String lastMessageAtIso,
        int unreadCount,
        String lastReadMessageId,
        String lastReadAtIso,
        boolean canSendDirectMessage,
        String dmDisabledReason,
        String updatedAtIso
    ) { }

    public record DmMessageItem(
        String id,
        String conversationId,
        String senderUuid,
        String recipientUuid,
        String body,
        String clientNonce,
        String createdAtIso
    ) { }

    public record MessagesPage(
        String conversationId,
        List<DmMessageItem> messages,
        boolean hasMore,
        String prevCursor,
        String nextCursor
    ) { }

    public record PrivacySettings(
        String minecraftUuid,
        String friendRequestsPolicy,
        String presencePolicy,
        String dmPolicy
    ) {
        public static final PrivacySettings DEFAULT =
            new PrivacySettings("", "everyone", "friends", "friends");
    }

    public record RelationshipInfo(
        String targetUuid,
        String status,
        String requestId,
        boolean canSendFriendRequest,
        boolean canSendDirectMessage
    ) { }

    public record FriendLimitMetadata(
        int count,
        Integer limit,
        Integer remaining,
        boolean isUnlimited,
        boolean maplePlusActive
    ) {
        public static final FriendLimitMetadata UNKNOWN = new FriendLimitMetadata(0, null, null, false, false);

        public boolean hasAuthoritativeLimit() {
            return isUnlimited || (limit != null && limit > 0);
        }

        public boolean isNearLimit() {
            return !isUnlimited && limit != null && limit > 0 && count >= Math.max(1, limit - 10);
        }
    }

    public record ApiError(int status, String code, String message, Integer retryAfterSeconds) {
        public boolean isFriendLimitReached() {
            return code != null && code.toUpperCase(Locale.ROOT).contains("FRIEND_LIMIT");
        }
    }

    public record Result<T>(boolean ok, T data, ApiError error) {
        public static <T> Result<T> success(T data) { return new Result<>(true, data, null); }
        public static <T> Result<T> failure(ApiError error) { return new Result<>(false, null, error); }
        public String errorMessage() {
            return error != null && error.message() != null ? error.message() : "Social request failed.";
        }
    }

    private static final Object STATE_LOCK = new Object();
    private static final CopyOnWriteArrayList<Runnable> CHANGE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final AtomicLong DATA_VERSION = new AtomicLong(0);
    private static final AtomicBoolean TICK_SCHEDULED = new AtomicBoolean(false);
    private static final AtomicLong NONCE_SEQ = new AtomicLong(1);

    private static volatile boolean signedIn = false;
    private static volatile String selfUuidNormalized = "";
    private static volatile String selfStatus = "online"; // "online" | "away" | "idle" | "dnd" | "offline"
    private static volatile String currentServerAddress = null;
    private static volatile String activeChatConversationId = null;
    private static volatile boolean socialScreenVisible = false;

    private static volatile long lastHeartbeatSentMs = 0L;
    private static volatile long lastEventsPollMs = 0L;
    private static volatile long rateLimitedUntilMs = 0L;
    private static volatile String eventsCursorIso = null;
    private static volatile String lastErrorBanner = null;
    private static volatile boolean needsInitialHydration = false;
    private static volatile boolean needsFriendsRefresh = false;

    private static volatile List<FriendItem> friends = List.of();
    private static volatile FriendLimitMetadata friendLimit = FriendLimitMetadata.UNKNOWN;
    private static volatile FriendRequestsList requests = FriendRequestsList.EMPTY;
    private static volatile List<BlockItem> blocks = List.of();
    private static volatile List<ConversationItem> conversations = List.of();
    private static volatile PrivacySettings privacy = PrivacySettings.DEFAULT;
    private static final ConcurrentHashMap<String, MessagesPage> MESSAGES_BY_CONVERSATION = new ConcurrentHashMap<>();

    private MapleSocialClient() { }

    public static void addChangeListener(Runnable listener) {
        if (listener != null) CHANGE_LISTENERS.addIfAbsent(listener);
    }

    public static void removeChangeListener(Runnable listener) {
        if (listener != null) CHANGE_LISTENERS.remove(listener);
    }

    private static void notifyChanged() {
        DATA_VERSION.incrementAndGet();
        for (Runnable r : CHANGE_LISTENERS) {
            try { r.run(); } catch (Exception ignored) { }
        }
    }

    public static long dataVersion() { return DATA_VERSION.get(); }
    public static boolean isSignedIn() { return signedIn; }
    public static String selfUuidNormalized() { return selfUuidNormalized; }
    public static String selfStatus() { return selfStatus; }
    public static String lastErrorBanner() { return lastErrorBanner; }
    public static void clearErrorBanner() { lastErrorBanner = null; notifyChanged(); }
    public static List<FriendItem> friends() { return friends; }
    public static FriendLimitMetadata friendLimit() { return friendLimit; }
    public static FriendRequestsList requests() { return requests; }
    public static List<BlockItem> blocks() { return blocks; }
    public static List<ConversationItem> conversations() { return conversations; }
    public static PrivacySettings privacy() { return privacy; }
    public static MessagesPage messagesFor(String conversationId) {
        return conversationId == null ? null : MESSAGES_BY_CONVERSATION.get(conversationId);
    }

    public static int totalUnreadMessages() {
        int total = 0;
        for (ConversationItem c : conversations) total += Math.max(0, c.unreadCount());
        return total;
    }

    public static long currentEventsIntervalMs() {
        return (socialScreenVisible && activeChatConversationId != null && !activeChatConversationId.isBlank())
            ? EVENTS_ACTIVE_CHAT_INTERVAL_MS
            : EVENTS_BACKGROUND_INTERVAL_MS;
    }

    public static void setSocialScreenState(boolean visible, String conversationId) {
        socialScreenVisible = visible;
        activeChatConversationId = (conversationId != null && !conversationId.isBlank()) ? conversationId : null;
        if (visible && signedIn) {
            scheduleBackgroundTick(0L);
        }
    }

    // ---- Validation Helpers -------------------------------------------------------------------------------------------

    public static String normalizeServerAddress(String raw) {
        if (raw == null) return null;
        String clean = raw.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty() || clean.length() > 120) return null;
        Matcher m = SERVER_ADDR_PATTERN.matcher(clean);
        if (!m.matches()) return null;
        String host = m.group(1);
        String portRaw = m.group(2);
        if (portRaw != null) {
            int port;
            try {
                port = Integer.parseInt(portRaw);
            } catch (NumberFormatException e) {
                return null;
            }
            if (port < 1 || port > 65535) return null;
            String formatted = host + ":" + port;
            return formatted.length() <= 120 ? formatted : null;
        }
        return host;
    }

    public static String normalizeUuid(String raw) {
        if (raw == null) return "";
        String compact = raw.replace("-", "").trim().toLowerCase(Locale.ROOT);
        if (compact.length() != 32) return "";
        for (int i = 0; i < compact.length(); i++) {
            char ch = compact.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!hex) return "";
        }
        return compact;
    }

    public static String normalizeStatus(String raw) {
        if (raw == null) return "online";
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "away" -> "away";
            case "idle" -> "idle";
            case "dnd", "do_not_disturb" -> "dnd";
            case "offline" -> "offline";
            default -> "online";
        };
    }

    public static String sanitizeAndValidateDmBody(String raw) {
        if (raw == null || raw.indexOf('\0') >= 0) return null;
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '\r') {
                if (i + 1 < raw.length() && raw.charAt(i + 1) == '\n') i++;
                sb.append('\n');
            } else if (ch == '\t') {
                sb.append(' ');
            } else if (ch == '\n' || (ch >= 32 && ch != 127)) {
                sb.append(ch);
            }
        }
        String trimmed = sb.toString().trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_DM_BODY_LENGTH) return null;
        return trimmed;
    }

    public static String generateClientNonce() {
        String raw = "mc_" + System.currentTimeMillis() + "_" + Long.toHexString(NONCE_SEQ.getAndIncrement())
            + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return raw.length() > 80 ? raw.substring(0, 80) : raw;
    }

    // ---- Lifecycle Hooks from MapleBridgeClient -----------------------------------------------------------------------

    static void onEndpointStarted() {
        synchronized (STATE_LOCK) {
            selfStatus = "online";
            currentServerAddress = null;
        }
        clearState(false);
        TICK_SCHEDULED.set(false);
        scheduleBackgroundTick(1_000L);
    }

    static void onEndpointStopped(boolean sendOfflineFirst) {
        if (sendOfflineFirst) {
            sendBestEffortOfflineBlocking();
        }
        synchronized (STATE_LOCK) {
            selfStatus = "online";
            currentServerAddress = null;
        }
        TICK_SCHEDULED.set(false);
        clearState(true);
    }

    static void onSessionUpdated(boolean nextSignedIn, String minecraftUuid) {
        if (!nextSignedIn) {
            clearState(true);
            return;
        }
        String normUuid = normalizeUuid(minecraftUuid);
        boolean accountChanged;
        synchronized (STATE_LOCK) {
            accountChanged = !signedIn || (!normUuid.isEmpty() && !normUuid.equals(selfUuidNormalized));
            signedIn = true;
            if (!normUuid.isEmpty()) selfUuidNormalized = normUuid;
            if (accountChanged) {
                lastHeartbeatSentMs = 0L;
                lastEventsPollMs = 0L;
                rateLimitedUntilMs = 0L;
                eventsCursorIso = null;
                lastErrorBanner = null;
                needsInitialHydration = true;
                needsFriendsRefresh = false;
                friends = List.of();
                friendLimit = FriendLimitMetadata.UNKNOWN;
                requests = FriendRequestsList.EMPTY;
                blocks = List.of();
                conversations = List.of();
                privacy = PrivacySettings.DEFAULT;
                MESSAGES_BY_CONVERSATION.clear();
            }
        }
        if (accountChanged) {
            syncSocialDataProvider();
            notifyChanged();
            scheduleBackgroundTick(0L);
        }
    }

    static void onServerChanged(String rawServerAddress) {
        String next = normalizeServerAddress(rawServerAddress);
        boolean changed;
        synchronized (STATE_LOCK) {
            changed = !java.util.Objects.equals(currentServerAddress, next);
            if (changed) {
                currentServerAddress = next;
                lastHeartbeatSentMs = 0L;
            }
        }
        if (changed && signedIn) {
            scheduleBackgroundTick(0L);
        }
    }

    public static void sendBestEffortOfflineBlocking() {
        if (!signedIn) return;
        String url = MapleBridgeClient.bridgeUrl();
        String token = MapleBridgeClient.bridgeToken();
        HttpClient client = MapleBridgeClient.httpClient();
        if (url == null || token == null || client == null) return;
        try {
            JsonObject payload = new JsonObject();
            payload.addProperty("status", "offline");
            payload.addProperty("clientSurface", "mod");
            payload.add("serverAddress", JsonNull.INSTANCE);
            HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/v1/social/presence/heartbeat"))
                .timeout(Duration.ofMillis(900))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                .build();
            client.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) { }
    }

    private static void clearState(boolean clearSocialProvider) {
        synchronized (STATE_LOCK) {
            signedIn = false;
            selfUuidNormalized = "";
            activeChatConversationId = null;
            socialScreenVisible = false;
            lastHeartbeatSentMs = 0L;
            lastEventsPollMs = 0L;
            rateLimitedUntilMs = 0L;
            eventsCursorIso = null;
            lastErrorBanner = null;
            needsInitialHydration = false;
            needsFriendsRefresh = false;
            friends = List.of();
            friendLimit = FriendLimitMetadata.UNKNOWN;
            requests = FriendRequestsList.EMPTY;
            blocks = List.of();
            conversations = List.of();
            privacy = PrivacySettings.DEFAULT;
            MESSAGES_BY_CONVERSATION.clear();
        }
        if (clearSocialProvider) {
            SocialData.setFriends(null);
        } else {
            syncSocialDataProvider();
        }
        notifyChanged();
    }

    private static void syncSocialDataProvider() {
        if (!signedIn) {
            SocialData.setFriends(null);
            return;
        }
        SocialData.setFriends(() -> {
            List<FriendItem> current = friends;
            if (current.isEmpty()) return List.of();
            List<FriendEntry> entries = new ArrayList<>(current.size());
            for (FriendItem f : current) {
                String name = f.player() != null && f.player().username() != null && !f.player().username().isBlank()
                    ? f.player().username()
                    : shortUuid(f.player() != null ? f.player().minecraftUuid() : "");
                Presence p = f.presence();
                FriendEntry.Presence pres;
                String detail = "";
                if (p == null || p.hidden() || "offline".equalsIgnoreCase(p.status())) {
                    pres = FriendEntry.Presence.OFFLINE;
                } else {
                    String normStatus = normalizeStatus(p.status());
                    boolean hasSrv = p.serverAddress() != null && !p.serverAddress().isBlank();
                    if ("away".equals(normStatus)) {
                        pres = FriendEntry.Presence.AWAY;
                        detail = hasSrv
                            ? p.serverAddress()
                            : ("launcher".equalsIgnoreCase(p.clientSurface()) ? "Launcher (Away)" : "Away");
                    } else if ("idle".equals(normStatus)) {
                        pres = FriendEntry.Presence.IDLE;
                        detail = hasSrv ? p.serverAddress() : "Idle";
                    } else if ("dnd".equals(normStatus)) {
                        pres = FriendEntry.Presence.DND;
                        detail = hasSrv ? p.serverAddress() : "Do Not Disturb";
                    } else if (hasSrv) {
                        pres = FriendEntry.Presence.IN_GAME;
                        detail = p.serverAddress();
                    } else {
                        pres = FriendEntry.Presence.ONLINE;
                        detail = "mod".equalsIgnoreCase(p.clientSurface()) ? "In Menu" : "Online";
                    }
                }
                entries.add(new FriendEntry(name, pres, detail));
            }
            return Collections.unmodifiableList(entries);
        });
    }

    // ---- Background Scheduler -----------------------------------------------------------------------------------------

    private static void scheduleBackgroundTick(long delayMs) {
        ScheduledExecutorService exec = MapleBridgeClient.executor();
        if (exec == null || exec.isShutdown()) return;
        if (delayMs == 0L) {
            exec.execute(MapleSocialClient::runBackgroundTick);
            return;
        }
        if (TICK_SCHEDULED.compareAndSet(false, true)) {
            exec.schedule(() -> {
                TICK_SCHEDULED.set(false);
                runBackgroundTick();
            }, Math.max(50L, delayMs), TimeUnit.MILLISECONDS);
        }
    }

    private static void runBackgroundTick() {
        ScheduledExecutorService exec = MapleBridgeClient.executor();
        if (exec == null || exec.isShutdown()) return;
        try {
            if (signedIn && MapleBridgeClient.bridgeUrl() != null) {
                long now = System.currentTimeMillis();
                if (now >= rateLimitedUntilMs) {
                    boolean didInitialHydration = false;
                    if (needsInitialHydration) {
                        needsInitialHydration = false;
                        hydrateAllInternal();
                        didInitialHydration = true;
                        now = System.currentTimeMillis();
                    }
                    if (needsFriendsRefresh) {
                        needsFriendsRefresh = false;
                        fetchFriendsInternal();
                        fetchFriendRequestsInternal();
                        fetchConversationsInternal();
                    }
                    if (now - lastHeartbeatSentMs >= HEARTBEAT_INTERVAL_MS) {
                        sendHeartbeatOnceInternal(selfStatus);
                    }
                    if (!didInitialHydration && now - lastEventsPollMs >= currentEventsIntervalMs()) {
                        pollEventsOnce();
                    }
                }
            }
        } catch (Exception e) {
            CoreLog.warn("Maple social background poll failed", e);
        } finally {
            if (MapleBridgeClient.executor() == exec && !exec.isShutdown()) {
                scheduleBackgroundTick(nextBackgroundDelayMs(System.currentTimeMillis()));
            }
        }
    }

    private static long nextBackgroundDelayMs(long now) {
        if (!signedIn || MapleBridgeClient.bridgeUrl() == null) {
            return 1_000L;
        }
        if (now < rateLimitedUntilMs) {
            return Math.max(50L, Math.min(1_000L, rateLimitedUntilMs - now));
        }
        if (needsInitialHydration || needsFriendsRefresh) {
            return 50L;
        }
        long untilHeartbeat = Math.max(50L, (lastHeartbeatSentMs + HEARTBEAT_INTERVAL_MS) - now);
        long untilEvents = Math.max(50L, (lastEventsPollMs + currentEventsIntervalMs()) - now);
        return Math.min(1_000L, Math.min(untilHeartbeat, untilEvents));
    }

    // ---- Synchronous Internal Operations (testable directly on executor/tests) ----------------------------------------

    static void hydrateAllInternal() {
        fetchFriendsInternal();
        fetchFriendRequestsInternal();
        fetchConversationsInternal();
        fetchBlocksInternal();
        fetchPrivacyInternal();
        lastEventsPollMs = System.currentTimeMillis();
    }

    static Result<Presence> sendHeartbeatOnceInternal(String requestedStatus) {
        lastHeartbeatSentMs = System.currentTimeMillis();
        String status = normalizeStatus(requestedStatus);
        JsonObject body = new JsonObject();
        body.addProperty("status", status);
        body.addProperty("clientSurface", "mod");
        String srv = "offline".equals(status) ? null : currentServerAddress;
        if (srv == null) body.add("serverAddress", JsonNull.INSTANCE);
        else body.addProperty("serverAddress", srv);

        Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/presence/heartbeat", body);
        if (!res.ok()) {
            return Result.failure(res.error());
        }
        Presence parsed = parsePresence(res.data().getAsJsonObject("presence"));
        return Result.success(parsed);
    }

    static Result<Void> pollEventsOnce() {
        lastEventsPollMs = System.currentTimeMillis();
        if (!signedIn) return Result.success(null);

        boolean changed = false;
        boolean reloadFriendsAndReqs = false;
        boolean reloadConversations = false;

        int pageCount = 0;
        boolean keepGoing = true;
        while (keepGoing && pageCount < 5 && signedIn) {
            pageCount++;
            StringBuilder path = new StringBuilder("/v1/social/events?limit=100");
            String after = eventsCursorIso;
            if (after != null && !after.isBlank()) {
                path.append("&after=").append(URLEncoder.encode(after, StandardCharsets.UTF_8));
            }
            Result<JsonObject> res = sendJsonRequest("GET", path.toString(), null);
            if (!res.ok()) {
                return Result.failure(res.error());
            }
            JsonObject root = res.data();
            String nextCursor = strField(root, "cursorIso");
            if (nextCursor != null && !nextCursor.isBlank()) {
                eventsCursorIso = nextCursor;
            }
            JsonArray arr = root.has("events") && root.get("events").isJsonArray()
                ? root.getAsJsonArray("events")
                : null;
            if (arr != null) {
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject ev = el.getAsJsonObject();
                    String type = strField(ev, "type");
                    if ("presence_update".equals(type) && ev.has("presence") && ev.get("presence").isJsonObject()) {
                        Presence p = parsePresence(ev.getAsJsonObject("presence"));
                        if (applyPresenceUpdate(p)) changed = true;
                    } else if ("dm_message".equals(type) && ev.has("message") && ev.get("message").isJsonObject()) {
                        DmMessageItem msg = parseDmMessage(ev.getAsJsonObject("message"));
                        String convId = strField(ev, "conversationId");
                        if (convId == null || convId.isBlank()) convId = msg.conversationId();
                        if (applyIncomingMessage(convId, msg)) {
                            changed = true;
                        } else {
                            reloadConversations = true;
                        }
                    } else if ("friend_request".equals(type) || "friendship_created".equals(type)) {
                        reloadFriendsAndReqs = true;
                    }
                }
            }
            keepGoing = boolField(root, "hasMore");
        }

        if (reloadFriendsAndReqs) {
            fetchFriendsInternal();
            fetchFriendRequestsInternal();
            fetchConversationsInternal();
        } else if (reloadConversations) {
            fetchConversationsInternal();
        } else if (changed) {
            syncSocialDataProvider();
            notifyChanged();
        }
        return Result.success(null);
    }

    private static boolean applyPresenceUpdate(Presence next) {
        if (next == null || next.minecraftUuid().isEmpty()) return false;
        boolean updated = false;
        List<FriendItem> curFriends = friends;
        List<FriendItem> nextFriends = new ArrayList<>(curFriends.size());
        for (FriendItem f : curFriends) {
            String u = f.player() != null ? f.player().minecraftUuid() : "";
            if (next.minecraftUuid().equals(u)) {
                nextFriends.add(new FriendItem(f.friendshipId(), f.sinceIso(), f.player(), next));
                updated = true;
            } else {
                nextFriends.add(f);
            }
        }
        if (updated) friends = Collections.unmodifiableList(nextFriends);

        List<ConversationItem> curConvs = conversations;
        List<ConversationItem> nextConvs = new ArrayList<>(curConvs.size());
        boolean convUpdated = false;
        for (ConversationItem c : curConvs) {
            if (next.minecraftUuid().equals(c.peerUuid())) {
                nextConvs.add(new ConversationItem(
                    c.id(), c.peerUuid(), c.peer(), next, c.lastMessageId(), c.lastMessagePreview(),
                    c.lastMessageAtIso(), c.unreadCount(), c.lastReadMessageId(), c.lastReadAtIso(),
                    c.canSendDirectMessage(), c.dmDisabledReason(), c.updatedAtIso()
                ));
                convUpdated = true;
            } else {
                nextConvs.add(c);
            }
        }
        if (convUpdated) conversations = Collections.unmodifiableList(nextConvs);
        return updated || convUpdated;
    }

    private static boolean applyIncomingMessage(String conversationId, DmMessageItem msg) {
        if (conversationId == null || conversationId.isBlank() || msg == null || msg.id().isEmpty()) return false;
        MessagesPage existingPage = MESSAGES_BY_CONVERSATION.get(conversationId);
        if (existingPage != null) {
            List<DmMessageItem> nextMsgs = mergeMessages(existingPage.messages(), List.of(msg), false);
            MESSAGES_BY_CONVERSATION.put(
                conversationId,
                new MessagesPage(conversationId, nextMsgs, existingPage.hasMore(), existingPage.prevCursor(), existingPage.nextCursor())
            );
        }
        List<ConversationItem> cur = conversations;
        boolean foundConv = false;
        boolean fromSelf = !selfUuidNormalized.isEmpty() && selfUuidNormalized.equals(msg.senderUuid());
        boolean isOpenNow = socialScreenVisible && conversationId.equals(activeChatConversationId);
        List<ConversationItem> updated = new ArrayList<>(cur.size());
        for (ConversationItem c : cur) {
            if (conversationId.equals(c.id())) {
                foundConv = true;
                int nextUnread = (fromSelf || isOpenNow) ? c.unreadCount() : (c.unreadCount() + 1);
                String preview = collapsePreview(msg.body());
                updated.add(new ConversationItem(
                    c.id(), c.peerUuid(), c.peer(), c.peerPresence(),
                    msg.id(), preview, msg.createdAtIso(),
                    nextUnread, c.lastReadMessageId(), c.lastReadAtIso(),
                    c.canSendDirectMessage(), c.dmDisabledReason(), msg.createdAtIso()
                ));
            } else {
                updated.add(c);
            }
        }
        if (!foundConv) return false;
        updated.sort((a, b) -> compareIsoDesc(b.lastMessageAtIso() != null ? b.lastMessageAtIso() : b.updatedAtIso(),
            a.lastMessageAtIso() != null ? a.lastMessageAtIso() : a.updatedAtIso()));
        conversations = Collections.unmodifiableList(updated);
        if (isOpenNow && !fromSelf) {
            ScheduledExecutorService exec = MapleBridgeClient.executor();
            if (exec != null && !exec.isShutdown()) {
                exec.execute(() -> markReadInternal(conversationId, msg.id()));
            }
        }
        return true;
    }

    private static Result<List<FriendItem>> fetchFriendsInternal() {
        Result<JsonObject> res = sendJsonRequest("GET", "/v1/social/friends", null);
        if (!res.ok()) return Result.failure(res.error());
        JsonObject root = res.data();
        List<FriendItem> out = new ArrayList<>();
        JsonArray arr = root.has("friends") && root.get("friends").isJsonArray()
            ? root.getAsJsonArray("friends") : null;
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el.isJsonObject()) out.add(parseFriendItem(el.getAsJsonObject()));
            }
        }
        int count = intField(root, "count", out.size());
        Integer limit = optionalIntField(root, "limit");
        if (limit == null) limit = optionalIntField(root, "maxFriends");
        Integer remaining = optionalIntField(root, "remaining");
        boolean isUnlimited = boolField(root, "isUnlimited");
        boolean maplePlusActive = boolField(root, "maplePlusActive");
        friendLimit = new FriendLimitMetadata(count, limit, remaining, isUnlimited, maplePlusActive);
        friends = Collections.unmodifiableList(out);
        syncSocialDataProvider();
        notifyChanged();
        return Result.success(friends);
    }

    private static Result<FriendRequestsList> fetchFriendRequestsInternal() {
        Result<JsonObject> res = sendJsonRequest("GET", "/v1/social/friends/requests", null);
        if (!res.ok()) return Result.failure(res.error());
        List<FriendRequestItem> incoming = parseRequestArray(res.data().get("incoming"));
        List<FriendRequestItem> outgoing = parseRequestArray(res.data().get("outgoing"));
        requests = new FriendRequestsList(Collections.unmodifiableList(incoming), Collections.unmodifiableList(outgoing));
        notifyChanged();
        return Result.success(requests);
    }

    private static Result<List<BlockItem>> fetchBlocksInternal() {
        Result<JsonObject> res = sendJsonRequest("GET", "/v1/social/blocks", null);
        if (!res.ok()) return Result.failure(res.error());
        List<BlockItem> out = new ArrayList<>();
        JsonArray arr = res.data().has("blocks") && res.data().get("blocks").isJsonArray()
            ? res.data().getAsJsonArray("blocks") : null;
        if (arr != null) {
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String uuid = normalizeUuid(strField(obj, "blockedUuid"));
                String reason = strField(obj, "reason");
                String createdAt = strField(obj, "createdAtIso");
                PlayerCard player = obj.has("player") && obj.get("player").isJsonObject()
                    ? parsePlayerCard(obj.getAsJsonObject("player")) : null;
                out.add(new BlockItem(uuid, reason, createdAt, player));
            }
        }
        blocks = Collections.unmodifiableList(out);
        notifyChanged();
        return Result.success(blocks);
    }

    private static Result<List<ConversationItem>> fetchConversationsInternal() {
        Result<JsonObject> res = sendJsonRequest("GET", "/v1/social/conversations?limit=50", null);
        if (!res.ok()) return Result.failure(res.error());
        List<ConversationItem> out = new ArrayList<>();
        JsonArray arr = res.data().has("conversations") && res.data().get("conversations").isJsonArray()
            ? res.data().getAsJsonArray("conversations") : null;
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el.isJsonObject()) out.add(parseConversation(el.getAsJsonObject()));
            }
        }
        conversations = Collections.unmodifiableList(out);
        notifyChanged();
        return Result.success(conversations);
    }

    private static Result<PrivacySettings> fetchPrivacyInternal() {
        Result<JsonObject> res = sendJsonRequest("GET", "/v1/social/privacy", null);
        if (!res.ok()) return Result.failure(res.error());
        JsonObject s = res.data().has("settings") && res.data().get("settings").isJsonObject()
            ? res.data().getAsJsonObject("settings") : res.data();
        privacy = parsePrivacy(s);
        notifyChanged();
        return Result.success(privacy);
    }

    private static Result<Void> markReadInternal(String conversationId, String lastReadMessageId) {
        if (conversationId == null || conversationId.isBlank()) return Result.success(null);
        JsonObject body = new JsonObject();
        if (lastReadMessageId != null && !lastReadMessageId.isBlank()) {
            body.addProperty("lastReadMessageId", lastReadMessageId);
        }
        Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/conversations/" + conversationId + "/read", body);
        if (!res.ok()) return Result.failure(res.error());
        String lrId = strField(res.data(), "lastReadMessageId");
        String lrIso = strField(res.data(), "lastReadAtIso");
        int unread = intField(res.data(), "unreadCount", 0);
        List<ConversationItem> cur = conversations;
        List<ConversationItem> next = new ArrayList<>(cur.size());
        for (ConversationItem c : cur) {
            if (conversationId.equals(c.id())) {
                next.add(new ConversationItem(
                    c.id(), c.peerUuid(), c.peer(), c.peerPresence(),
                    c.lastMessageId(), c.lastMessagePreview(), c.lastMessageAtIso(),
                    unread, lrId != null ? lrId : c.lastReadMessageId(),
                    lrIso != null ? lrIso : c.lastReadAtIso(),
                    c.canSendDirectMessage(), c.dmDisabledReason(), c.updatedAtIso()
                ));
            } else {
                next.add(c);
            }
        }
        conversations = Collections.unmodifiableList(next);
        notifyChanged();
        return Result.success(null);
    }

    // ---- Async Public Actions (Safe for Minecraft UI Thread) ----------------------------------------------------------

    public static CompletableFuture<Result<Void>> refreshAllAsync() {
        return runAsync(() -> {
            hydrateAllInternal();
            return Result.success(null);
        });
    }

    public static CompletableFuture<Result<Presence>> setSelfStatusAsync(String status) {
        String clean = normalizeStatus(status);
        selfStatus = clean;
        notifyChanged();
        return runAsync(() -> sendHeartbeatOnceInternal(clean));
    }

    public static CompletableFuture<Result<List<PlayerCard>>> searchPlayersAsync(String query, int limit) {
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.length() < 2) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "VALIDATION_ERROR", "Enter at least 2 characters to search.", null)
            ));
        }
        int clamped = Math.max(1, Math.min(25, limit));
        String encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8);
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("GET", "/v1/social/players/search?q=" + encoded + "&limit=" + clamped, null);
            if (!res.ok()) return Result.failure(res.error());
            List<PlayerCard> out = new ArrayList<>();
            JsonArray arr = res.data().has("players") && res.data().get("players").isJsonArray()
                ? res.data().getAsJsonArray("players") : null;
            if (arr != null) {
                for (JsonElement el : arr) {
                    if (el.isJsonObject()) out.add(parsePlayerCard(el.getAsJsonObject()));
                }
            }
            return Result.success(Collections.unmodifiableList(out));
        });
    }

    public static CompletableFuture<Result<RelationshipInfo>> getRelationshipAsync(String uuid) {
        String norm = normalizeUuid(uuid);
        if (norm.isEmpty()) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "INVALID_UUID", "Invalid Minecraft UUID.", null)
            ));
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("GET", "/v1/social/relationship/" + norm, null);
            if (!res.ok()) return Result.failure(res.error());
            JsonObject rel = res.data().has("relationship") && res.data().get("relationship").isJsonObject()
                ? res.data().getAsJsonObject("relationship") : res.data();
            return Result.success(new RelationshipInfo(
                normalizeUuid(strField(rel, "targetUuid")),
                strField(rel, "status"),
                strField(rel, "requestId"),
                boolField(rel, "canSendFriendRequest"),
                boolField(rel, "canSendDirectMessage")
            ));
        });
    }

    public static CompletableFuture<Result<String>> sendFriendRequestAsync(String targetUuid, String targetUsername) {
        JsonObject body = new JsonObject();
        String norm = normalizeUuid(targetUuid);
        if (!norm.isEmpty()) body.addProperty("targetUuid", norm);
        else if (targetUsername != null && !targetUsername.isBlank()) body.addProperty("targetUsername", targetUsername.trim());
        else {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "VALIDATION_ERROR", "Specify a player username or UUID.", null)
            ));
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/friends/requests", body);
            if (!res.ok()) return Result.failure(res.error());
            fetchFriendRequestsInternal();
            fetchFriendsInternal();
            String action = strField(res.data(), "action");
            return Result.success(action != null ? action : "request_sent");
        });
    }

    public static CompletableFuture<Result<Void>> acceptFriendRequestAsync(String requestId) {
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/friends/requests/" + requestId + "/accept", new JsonObject());
            if (!res.ok()) return Result.failure(res.error());
            fetchFriendRequestsInternal();
            fetchFriendsInternal();
            fetchConversationsInternal();
            return Result.success(null);
        });
    }

    public static CompletableFuture<Result<Void>> rejectFriendRequestAsync(String requestId) {
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/friends/requests/" + requestId + "/reject", new JsonObject());
            if (!res.ok()) return Result.failure(res.error());
            fetchFriendRequestsInternal();
            return Result.success(null);
        });
    }

    public static CompletableFuture<Result<Void>> cancelFriendRequestAsync(String requestId) {
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("DELETE", "/v1/social/friends/requests/" + requestId, null);
            if (!res.ok()) return Result.failure(res.error());
            fetchFriendRequestsInternal();
            return Result.success(null);
        });
    }

    public static CompletableFuture<Result<Void>> removeFriendAsync(String targetUuid) {
        String norm = normalizeUuid(targetUuid);
        if (norm.isEmpty()) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "INVALID_UUID", "Invalid Minecraft UUID.", null)
            ));
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("DELETE", "/v1/social/friends/" + norm, null);
            if (!res.ok()) return Result.failure(res.error());
            fetchFriendsInternal();
            return Result.success(null);
        });
    }

    public static CompletableFuture<Result<Void>> blockPlayerAsync(String targetUuid, String targetUsername, String reason) {
        JsonObject body = new JsonObject();
        String norm = normalizeUuid(targetUuid);
        if (!norm.isEmpty()) body.addProperty("targetUuid", norm);
        else if (targetUsername != null && !targetUsername.isBlank()) body.addProperty("targetUsername", targetUsername.trim());
        else {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "VALIDATION_ERROR", "Specify a player to block.", null)
            ));
        }
        if (reason != null && !reason.isBlank()) {
            String trimmed = reason.trim();
            body.addProperty("reason", trimmed.length() > 240 ? trimmed.substring(0, 240) : trimmed);
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/blocks", body);
            if (!res.ok()) return Result.failure(res.error());
            fetchBlocksInternal();
            fetchFriendsInternal();
            fetchFriendRequestsInternal();
            fetchConversationsInternal();
            return Result.success(null);
        });
    }

    public static CompletableFuture<Result<Void>> unblockPlayerAsync(String targetUuid) {
        String norm = normalizeUuid(targetUuid);
        if (norm.isEmpty()) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "INVALID_UUID", "Invalid Minecraft UUID.", null)
            ));
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("DELETE", "/v1/social/blocks/" + norm, null);
            if (!res.ok()) return Result.failure(res.error());
            fetchBlocksInternal();
            fetchConversationsInternal();
            return Result.success(null);
        });
    }

    public static CompletableFuture<Result<ConversationItem>> openConversationAsync(String peerUuid, String peerUsername) {
        JsonObject body = new JsonObject();
        String norm = normalizeUuid(peerUuid);
        if (!norm.isEmpty()) body.addProperty("peerUuid", norm);
        else if (peerUsername != null && !peerUsername.isBlank()) body.addProperty("peerUsername", peerUsername.trim());
        else {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "VALIDATION_ERROR", "Specify a player to message.", null)
            ));
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/conversations", body);
            if (!res.ok()) return Result.failure(res.error());
            ConversationItem conv = parseConversation(res.data().getAsJsonObject("conversation"));
            fetchConversationsInternal();
            return Result.success(conv);
        });
    }

    public static CompletableFuture<Result<MessagesPage>> loadMessagesAsync(String conversationId, String beforeCursor, String afterCursor, int limit) {
        if (conversationId == null || conversationId.isBlank()) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "VALIDATION_ERROR", "Invalid conversation id.", null)
            ));
        }
        if (beforeCursor != null && !beforeCursor.isBlank() && afterCursor != null && !afterCursor.isBlank()) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "INVALID_CURSOR", "Cannot specify both before and after cursors.", null)
            ));
        }
        int clamped = Math.max(1, Math.min(100, limit));
        StringBuilder path = new StringBuilder("/v1/social/conversations/").append(conversationId).append("/messages?limit=").append(clamped);
        if (beforeCursor != null && !beforeCursor.isBlank()) {
            path.append("&before=").append(URLEncoder.encode(beforeCursor, StandardCharsets.UTF_8));
        } else if (afterCursor != null && !afterCursor.isBlank()) {
            path.append("&after=").append(URLEncoder.encode(afterCursor, StandardCharsets.UTF_8));
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("GET", path.toString(), null);
            if (!res.ok()) return Result.failure(res.error());
            JsonObject root = res.data();
            List<DmMessageItem> incoming = new ArrayList<>();
            JsonArray arr = root.has("messages") && root.get("messages").isJsonArray()
                ? root.getAsJsonArray("messages") : null;
            if (arr != null) {
                for (JsonElement el : arr) {
                    if (el.isJsonObject()) incoming.add(parseDmMessage(el.getAsJsonObject()));
                }
            }
            boolean hasMore = boolField(root, "hasMore");
            String prevCursor = strField(root, "prevCursor");
            String nextCursor = strField(root, "nextCursor");

            if (!signedIn) {
                return Result.failure(new ApiError(401, "UNAUTHORIZED", "Your Maple session expired. Refresh your Microsoft sign-in in the Maple Launcher.", null));
            }
            MessagesPage finalPage = MESSAGES_BY_CONVERSATION.compute(conversationId, (id, curPage) -> {
                if (beforeCursor != null && !beforeCursor.isBlank() && curPage != null) {
                    List<DmMessageItem> merged = mergeMessages(incoming, curPage.messages(), true);
                    return new MessagesPage(
                        conversationId,
                        merged,
                        hasMore,
                        prevCursor,
                        curPage.nextCursor() != null ? curPage.nextCursor() : nextCursor
                    );
                }
                if (afterCursor != null && !afterCursor.isBlank() && curPage != null) {
                    List<DmMessageItem> merged = mergeMessages(curPage.messages(), incoming, false);
                    return new MessagesPage(
                        conversationId,
                        merged,
                        curPage.hasMore(),
                        curPage.prevCursor() != null ? curPage.prevCursor() : prevCursor,
                        nextCursor != null ? nextCursor : curPage.nextCursor()
                    );
                }
                return new MessagesPage(conversationId, Collections.unmodifiableList(incoming), hasMore, prevCursor, nextCursor);
            });
            boolean stillViewingConversation = socialScreenVisible && conversationId.equals(activeChatConversationId);
            if (stillViewingConversation
                && !finalPage.messages().isEmpty()
                && (beforeCursor == null || beforeCursor.isBlank())) {
                DmMessageItem latest = finalPage.messages().get(finalPage.messages().size() - 1);
                markReadInternal(conversationId, latest.id());
            } else {
                notifyChanged();
            }
            return Result.success(finalPage);
        });
    }

    public static CompletableFuture<Result<DmMessageItem>> sendMessageAsync(String conversationId, String rawBody, String clientNonce) {
        String cleanBody = sanitizeAndValidateDmBody(rawBody);
        if (cleanBody == null) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "VALIDATION_ERROR", "Message must be between 1 and 1000 characters.", null)
            ));
        }
        String nonce = (clientNonce != null && NONCE_PATTERN.matcher(clientNonce.trim()).matches())
            ? clientNonce.trim()
            : generateClientNonce();
        JsonObject payload = new JsonObject();
        payload.addProperty("body", cleanBody);
        payload.addProperty("clientNonce", nonce);
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/conversations/" + conversationId + "/messages", payload);
            if (!res.ok()) return Result.failure(res.error());
            DmMessageItem msg = parseDmMessage(res.data().getAsJsonObject("message"));
            MessagesPage curPage = MESSAGES_BY_CONVERSATION.get(conversationId);
            if (curPage != null) {
                List<DmMessageItem> merged = mergeMessages(curPage.messages(), List.of(msg), false);
                MESSAGES_BY_CONVERSATION.put(
                    conversationId,
                    new MessagesPage(conversationId, merged, curPage.hasMore(), curPage.prevCursor(), curPage.nextCursor())
                );
            } else {
                MESSAGES_BY_CONVERSATION.put(conversationId, new MessagesPage(conversationId, List.of(msg), false, null, null));
            }
            applyIncomingMessage(conversationId, msg);
            notifyChanged();
            return Result.success(msg);
        });
    }

    public static CompletableFuture<Result<Void>> markReadAsync(String conversationId, String lastReadMessageId) {
        return runAsync(() -> markReadInternal(conversationId, lastReadMessageId));
    }

    public static CompletableFuture<Result<PrivacySettings>> updatePrivacyAsync(
        String friendRequestsPolicy,
        String presencePolicy,
        String dmPolicy
    ) {
        JsonObject payload = new JsonObject();
        if (friendRequestsPolicy != null && !friendRequestsPolicy.isBlank()) {
            payload.addProperty("friendRequestsPolicy", friendRequestsPolicy.trim());
        }
        if (presencePolicy != null && !presencePolicy.isBlank()) {
            payload.addProperty("presencePolicy", presencePolicy.trim());
        }
        if (dmPolicy != null && !dmPolicy.isBlank()) {
            payload.addProperty("dmPolicy", dmPolicy.trim());
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("PATCH", "/v1/social/privacy", payload);
            if (!res.ok()) return Result.failure(res.error());
            JsonObject s = res.data().has("settings") && res.data().get("settings").isJsonObject()
                ? res.data().getAsJsonObject("settings") : res.data();
            privacy = parsePrivacy(s);
            notifyChanged();
            return Result.success(privacy);
        });
    }

    public static CompletableFuture<Result<Void>> submitReportAsync(
        String reportedUuid,
        String category,
        String reason,
        String conversationId,
        String messageId
    ) {
        String normUuid = normalizeUuid(reportedUuid);
        String cleanReason = reason == null ? "" : reason.trim();
        if (normUuid.isEmpty() || cleanReason.length() < 4 || cleanReason.length() > 1000) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(400, "VALIDATION_ERROR", "Provide a valid reason (4-1000 characters).", null)
            ));
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("reportedUuid", normUuid);
        payload.addProperty("category", category != null ? category.trim().toLowerCase(Locale.ROOT) : "other");
        payload.addProperty("reason", cleanReason);
        if (conversationId != null && !conversationId.isBlank()) {
            payload.addProperty("conversationId", conversationId.trim());
        }
        if (messageId != null && !messageId.isBlank()) {
            payload.addProperty("messageId", messageId.trim());
        }
        return runAsync(() -> {
            Result<JsonObject> res = sendJsonRequest("POST", "/v1/social/reports", payload);
            if (!res.ok()) return Result.failure(res.error());
            return Result.success(null);
        });
    }

    // ---- Low-level Bridge HTTP + Parsing ------------------------------------------------------------------------------

    private interface CheckedAction<T> {
        Result<T> run();
    }

    private static <T> CompletableFuture<Result<T>> runAsync(CheckedAction<T> action) {
        ScheduledExecutorService exec = MapleBridgeClient.executor();
        if (exec == null || exec.isShutdown() || MapleBridgeClient.bridgeUrl() == null || MapleBridgeClient.bridgeToken() == null) {
            return CompletableFuture.completedFuture(Result.failure(
                new ApiError(401, "UNAUTHORIZED", "Maple Launcher bridge is unavailable.", null)
            ));
        }
        CompletableFuture<Result<T>> future = new CompletableFuture<>();
        exec.execute(() -> {
            try {
                future.complete(action.run());
            } catch (Exception e) {
                future.complete(Result.failure(new ApiError(500, "INTERNAL_ERROR", e.getMessage(), null)));
            }
        });
        return future;
    }

    private static Result<JsonObject> sendJsonRequest(String method, String pathAndQuery, JsonObject body) {
        String url = MapleBridgeClient.bridgeUrl();
        String token = MapleBridgeClient.bridgeToken();
        HttpClient client = MapleBridgeClient.httpClient();
        if (url == null || token == null || client == null) {
            return Result.failure(new ApiError(401, "UNAUTHORIZED", "Sign in with Microsoft in the Maple Launcher to use Friends & Chat.", null));
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url + pathAndQuery))
                .timeout(Duration.ofSeconds(6))
                .header("Authorization", "Bearer " + token);
            String bodyStr = body != null ? body.toString() : "{}";
            switch (method) {
                case "GET" -> builder.GET();
                case "DELETE" -> builder.DELETE();
                case "POST" -> builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(bodyStr));
                case "PATCH" -> builder.header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(bodyStr));
                default -> throw new IllegalArgumentException("Unsupported method: " + method);
            }
            HttpResponse<String> resp = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int status = resp.statusCode();
            String text = resp.body() == null ? "" : resp.body().trim();
            JsonObject parsedObj = null;
            if (!text.isEmpty() && text.startsWith("{")) {
                try {
                    JsonElement el = JsonParser.parseString(text);
                    if (el.isJsonObject()) parsedObj = el.getAsJsonObject();
                } catch (Exception ignored) { }
            }
            if (status == 401) {
                String msg = parsedObj != null && strField(parsedObj, "error") != null
                    ? strField(parsedObj, "error")
                    : "Your Maple session expired. Refresh your Microsoft sign-in in the Maple Launcher.";
                clearState(true);
                MapleBridgeClient.handleSocialUnauthorized();
                return Result.failure(new ApiError(401, "UNAUTHORIZED", msg, null));
            }
            if (status == 429) {
                Integer retryAfter = parsedObj != null && parsedObj.has("retryAfterSeconds") && parsedObj.get("retryAfterSeconds").isJsonPrimitive()
                    ? parsedObj.get("retryAfterSeconds").getAsInt()
                    : 15;
                int clampedRetry = Math.max(1, Math.min(120, retryAfter));
                rateLimitedUntilMs = System.currentTimeMillis() + clampedRetry * 1000L;
                String msg = parsedObj != null && strField(parsedObj, "error") != null
                    ? strField(parsedObj, "error")
                    : "Too many requests. Wait " + clampedRetry + "s.";
                lastErrorBanner = msg;
                notifyChanged();
                return Result.failure(new ApiError(429, "RATE_LIMITED", msg, clampedRetry));
            }
            if (status < 200 || status >= 300) {
                String code = parsedObj != null ? strField(parsedObj, "code") : null;
                String msg = parsedObj != null ? strField(parsedObj, "error") : null;
                if (msg == null || msg.isBlank()) msg = "Maple Social error (" + status + ").";
                lastErrorBanner = msg;
                notifyChanged();
                return Result.failure(new ApiError(status, code, msg, null));
            }
            lastErrorBanner = null;
            return Result.success(parsedObj != null ? parsedObj : new JsonObject());
        } catch (Exception e) {
            return Result.failure(new ApiError(503, "NETWORK_UNAVAILABLE", "Could not reach Maple Launcher bridge.", null));
        }
    }

    private static List<DmMessageItem> mergeMessages(List<DmMessageItem> first, List<DmMessageItem> second, boolean prependOlder) {
        Map<String, DmMessageItem> byKey = new LinkedHashMap<>();
        List<DmMessageItem> ordered = new ArrayList<>();
        if (first != null) ordered.addAll(first);
        if (second != null) ordered.addAll(second);
        Set<String> seenNonces = new LinkedHashSet<>();
        for (DmMessageItem m : ordered) {
            if (m == null || m.id().isEmpty()) continue;
            if (m.clientNonce() != null && !m.clientNonce().isBlank()) {
                String nk = m.senderUuid() + ":" + m.clientNonce();
                if (seenNonces.contains(nk) && !byKey.containsKey(m.id())) {
                    continue;
                }
                seenNonces.add(nk);
            }
            byKey.put(m.id(), m);
        }
        return Collections.unmodifiableList(new ArrayList<>(byKey.values()));
    }

    private static List<FriendRequestItem> parseRequestArray(JsonElement el) {
        List<FriendRequestItem> out = new ArrayList<>();
        if (el == null || !el.isJsonArray()) return out;
        for (JsonElement item : el.getAsJsonArray()) {
            if (!item.isJsonObject()) continue;
            JsonObject obj = item.getAsJsonObject();
            out.add(new FriendRequestItem(
                nonNull(strField(obj, "id")),
                nonNull(strField(obj, "direction")),
                nonNull(strField(obj, "status")),
                normalizeUuid(strField(obj, "senderUuid")),
                normalizeUuid(strField(obj, "recipientUuid")),
                strField(obj, "createdAtIso"),
                obj.has("player") && obj.get("player").isJsonObject()
                    ? parsePlayerCard(obj.getAsJsonObject("player")) : null
            ));
        }
        return out;
    }

    private static FriendItem parseFriendItem(JsonObject obj) {
        return new FriendItem(
            nonNull(strField(obj, "friendshipId")),
            strField(obj, "sinceIso"),
            obj.has("player") && obj.get("player").isJsonObject()
                ? parsePlayerCard(obj.getAsJsonObject("player")) : null,
            obj.has("presence") && obj.get("presence").isJsonObject()
                ? parsePresence(obj.getAsJsonObject("presence")) : Presence.OFFLINE
        );
    }

    private static PlayerCard parsePlayerCard(JsonObject obj) {
        if (obj == null) return null;
        String uuid = normalizeUuid(strField(obj, "minecraftUuid"));
        String username = strField(obj, "username");
        boolean verified = boolField(obj, "mapleVerified");
        boolean plus = boolField(obj, "maplePlusActive");
        String roleId = null;
        if (obj.has("primaryRole") && obj.get("primaryRole").isJsonObject()) {
            JsonObject pr = obj.getAsJsonObject("primaryRole");
            String slug = strField(pr, "slug");
            String id = strField(pr, "id");
            if (slug != null && !slug.isBlank()
                && MapleRank.fromWire(slug, false, true) != MapleRank.REGULAR) {
                roleId = slug;
            } else if (id != null && !id.isBlank()
                && MapleRank.fromWire(id, false, true) != MapleRank.REGULAR) {
                roleId = id;
            } else {
                roleId = (slug != null && !slug.isBlank()) ? slug : id;
            }
        }
        if (roleId == null || roleId.isBlank()) {
            roleId = strField(obj, "rank");
        }
        if (roleId == null || roleId.isBlank()) {
            roleId = strField(obj, "role");
        }
        MapleRank rank = MapleRank.fromWire(roleId, plus, true);
        MapleBadge badge = null;
        if (obj.has("equippedBadge") && obj.get("equippedBadge").isJsonObject()) {
            JsonObject b = obj.getAsJsonObject("equippedBadge");
            badge = MapleBadge.fromDescriptor(
                strField(b, "id"),
                strField(b, "label") != null ? strField(b, "label") : strField(b, "name"),
                strField(b, "category"),
                strField(b, "colorToken"),
                intField(b, "priority", 0),
                !b.has("equipped") || boolField(b, "equipped"),
                strField(b, "expiresAtIso"),
                strField(b, "iconUrl"),
                strField(b, "partnerId")
            );
            if (badge != null && badge.isRankOnly()) badge = null;
        }
        return new PlayerCard(uuid, username, verified, rank, plus, badge);
    }

    private static Presence parsePresence(JsonObject obj) {
        if (obj == null) return Presence.OFFLINE;
        String status = strField(obj, "status");
        if (status == null || status.isBlank()) status = "offline";
        return new Presence(
            normalizeUuid(strField(obj, "minecraftUuid")),
            status,
            strField(obj, "clientSurface"),
            strField(obj, "serverAddress"),
            strField(obj, "lastSeenAtIso"),
            strField(obj, "expiresAtIso"),
            boolField(obj, "hidden")
        );
    }

    private static ConversationItem parseConversation(JsonObject obj) {
        return new ConversationItem(
            nonNull(strField(obj, "id")),
            normalizeUuid(strField(obj, "peerUuid")),
            obj.has("peer") && obj.get("peer").isJsonObject()
                ? parsePlayerCard(obj.getAsJsonObject("peer")) : null,
            obj.has("peerPresence") && obj.get("peerPresence").isJsonObject()
                ? parsePresence(obj.getAsJsonObject("peerPresence")) : Presence.OFFLINE,
            strField(obj, "lastMessageId"),
            strField(obj, "lastMessagePreview"),
            strField(obj, "lastMessageAtIso"),
            intField(obj, "unreadCount", 0),
            strField(obj, "lastReadMessageId"),
            strField(obj, "lastReadAtIso"),
            !obj.has("canSendDirectMessage") || boolField(obj, "canSendDirectMessage"),
            strField(obj, "dmDisabledReason"),
            strField(obj, "updatedAtIso")
        );
    }

    private static DmMessageItem parseDmMessage(JsonObject obj) {
        return new DmMessageItem(
            nonNull(strField(obj, "id")),
            nonNull(strField(obj, "conversationId")),
            normalizeUuid(strField(obj, "senderUuid")),
            normalizeUuid(strField(obj, "recipientUuid")),
            nonNull(strField(obj, "body")),
            strField(obj, "clientNonce"),
            nonNull(strField(obj, "createdAtIso"))
        );
    }

    private static PrivacySettings parsePrivacy(JsonObject obj) {
        if (obj == null) return PrivacySettings.DEFAULT;
        String fr = strField(obj, "friendRequestsPolicy");
        String pr = strField(obj, "presencePolicy");
        String dm = strField(obj, "dmPolicy");
        return new PrivacySettings(
            normalizeUuid(strField(obj, "minecraftUuid")),
            fr != null ? fr : "everyone",
            pr != null ? pr : "friends",
            dm != null ? dm : "friends"
        );
    }

    private static String collapsePreview(String body) {
        if (body == null) return "";
        String flat = body.replaceAll("\\s+", " ").trim();
        return flat.length() > 120 ? flat.substring(0, 117) + "..." : flat;
    }

    private static int compareIsoDesc(String a, String b) {
        String sa = a == null ? "" : a;
        String sb = b == null ? "" : b;
        return sa.compareTo(sb);
    }

    private static String shortUuid(String uuid) {
        if (uuid == null || uuid.isEmpty()) return "Player";
        return uuid.length() >= 8 ? uuid.substring(0, 8) : uuid;
    }

    private static String nonNull(String v) { return v == null ? "" : v; }

    private static boolean boolField(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsBoolean();
    }

    private static String strField(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : null;
    }

    private static int intField(JsonObject obj, String key, int fallback) {
        try {
            return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsInt() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static Integer optionalIntField(JsonObject obj, String key) {
        try {
            if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() && !obj.get(key).isJsonNull()) {
                return obj.get(key).getAsInt();
            }
        } catch (RuntimeException ignored) { }
        return null;
    }
}
