package dev.mapleclient.client.bridge;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.mapleclient.core.i18n.MapleLanguage;
import dev.mapleclient.core.identity.MapleBadge;
import dev.mapleclient.core.identity.MapleIdentity;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.social.SocialData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MapleBridgeClientTest {
    private static final UUID SELF_ID = UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");
    private static final UUID BUDDY_A = UUID.fromString("aaaaaaaa-0000-1111-2222-333344445555");
    private static final UUID BUDDY_B = UUID.fromString("bbbbbbbb-0000-1111-2222-333344445555");

    private HttpServer server;

    @AfterEach
    void tearDown() {
        MapleBridgeClient.stopForTesting();
        MapleLanguage.setActive("en");
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    void sessionPollAndBatchedLookupPopulateStateAndFailClosedOnRevocation() throws Exception {
        AtomicBoolean signedIn = new AtomicBoolean(true);
        AtomicInteger lookupRequests = new AtomicInteger(0);
        String bridgeSecret = "test-bridge-secret";

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            if (signedIn.get()) {
                sendJson(exchange, 200, "{"
                    + "\"signedIn\":true,"
                    + "\"accountId\":\"acct-1\","
                    + "\"username\":\"MaplePlayer\","
                    + "\"minecraftUuid\":\"" + SELF_ID + "\","
                    + "\"verifiedPlayer\":true,"
                    + "\"maplePlus\":true,"
                    + "\"maplePlusExpiresAt\":\"2099-01-01T00:00:00Z\","
                    + "\"badge\":\"maple_plus\","
                    + "\"role\":\"developer\","
                    + "\"badges\":[{\"id\":\"developer\",\"label\":\"Developer\",\"category\":\"staff\",\"colorToken\":\"blue\",\"priority\":40,\"equipped\":true}],"
                    + "\"cosmetics\":[{\"id\":\"cape-1\",\"kind\":\"cloaks\",\"name\":\"Autumn Cape\",\"equipped\":true}],"
                    + "\"verifiedUuids\":[\"" + SELF_ID + "\"]"
                    + "}");
            } else {
                sendJson(exchange, 200, "{"
                    + "\"signedIn\":false,"
                    + "\"verifiedPlayer\":false,"
                    + "\"maplePlus\":false,"
                    + "\"badge\":\"none\","
                    + "\"badges\":[],"
                    + "\"cosmetics\":[],"
                    + "\"verifiedUuids\":[]"
                    + "}");
            }
        });
        server.createContext("/v1/cosmetics", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            sendJson(exchange, 200, "{\"cosmetics\":["
                + "{\"id\":\"cape-1\",\"kind\":\"cloaks\",\"name\":\"Autumn Cape\",\"equipped\":true},"
                + "{\"id\":\"wings-2\",\"kind\":\"wings\",\"name\":\"Amber Wings\",\"equipped\":false}]}"
            );
        });
        server.createContext("/v1/verified-players", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            lookupRequests.incrementAndGet();
            sendJson(exchange, 200, "{"
                + "\"verifiedUuids\":[\"" + BUDDY_A + "\",\"" + BUDDY_B + "\"],"
                + "\"activeUuids\":[\"" + BUDDY_A.toString().replace("-", "") + "\",\"" + BUDDY_B.toString().replace("-", "") + "\"],"
                + "\"players\":{"
                + "\"aaaaaaaa000011112222333344445555\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"username\":\"BuddyA\",\"mapleVerified\":true,\"maplePlusActive\":true,\"badges\":[{\"id\":\"creator_partner\",\"label\":\"Creator Partner\",\"category\":\"partner\",\"colorToken\":\"purple\",\"priority\":60,\"equipped\":true}],\"equippedCosmetics\":[{\"id\":\"c2\",\"kind\":\"cloaks\",\"name\":\"Creator Cloak\",\"equipped\":true}]},"
                + "\"bbbbbbbb000011112222333344445555\":{\"minecraftUuid\":\"" + BUDDY_B + "\",\"username\":\"BuddyB\",\"mapleVerified\":true,\"maplePlusActive\":false,\"badges\":[],\"equippedCosmetics\":[]}"
                + "}}");
        });
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        MapleBridgeClient.startWithEndpoint(baseUrl, bridgeSecret);

        awaitCondition(3000, () -> MapleBridgeClient.currentSession().signedIn());
        assertTrue(MaplePlatformState.current().verifiedPlayer());
        assertTrue(MaplePlatformState.current().isMaplePlusActiveNow());
        assertEquals(dev.mapleclient.core.identity.MapleRank.DEVELOPMENT, MaplePlatformState.rankForLocal());
        assertNull(MaplePlatformState.equippedBadgeFor(SELF_ID));
        assertEquals(1, SocialData.equippedCosmetics().size());
        var ownedCosmetics = MapleBridgeClient.refreshOwnedCosmeticsAsync().get(3, TimeUnit.SECONDS);
        assertEquals(2, ownedCosmetics.size());
        assertTrue(ownedCosmetics.get(0).equipped());
        assertFalse(ownedCosmetics.get(1).equipped());

        // Non-blocking lookup triggers background batch for BUDDY_A and BUDDY_B without blocking caller.
        long startNs = System.nanoTime();
        MapleIdentity.isVerified(BUDDY_A);
        MapleIdentity.isVerified(BUDDY_B);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertTrue(elapsedMs < 200L, "MapleIdentity.isVerified must not block caller thread");

        awaitCondition(3000, () -> MapleIdentity.isVerified(BUDDY_A) && MapleIdentity.isVerified(BUDDY_B));
        assertNotNull(MaplePlatformState.verifiedPlayer(BUDDY_A));
        assertEquals(MapleBadge.Color.PURPLE, MaplePlatformState.primaryBadgeFor(BUDDY_A).color());
        assertNotNull(MaplePlatformState.equippedBadgeFor(BUDDY_A));
        assertEquals("creator_partner", MaplePlatformState.equippedBadgeFor(BUDDY_A).id());
        assertTrue(lookupRequests.get() >= 1);

        // Simulate session revocation or sign-out while Minecraft remains open.
        signedIn.set(false);
        MapleBridgeClient.refreshSession();

        assertFalse(MapleBridgeClient.currentSession().signedIn());
        assertFalse(MaplePlatformState.current().verifiedPlayer());
        assertFalse(MaplePlatformState.current().isMaplePlusActiveNow());
        assertEquals(dev.mapleclient.core.identity.MapleRank.REGULAR, MaplePlatformState.rankForLocal());
        assertNull(MaplePlatformState.equippedBadgeFor(BUDDY_A));
        assertFalse(MapleIdentity.isVerified(BUDDY_A));
        assertNull(MaplePlatformState.verifiedPlayer(BUDDY_A));
        assertTrue(SocialData.equippedCosmetics().isEmpty());
        assertTrue(MapleBridgeClient.ownedCosmetics().isEmpty(), "sign-out clears the local inventory");
    }

    @Test
    void bridgeAuthErrorOnLookupFailsClosed() throws Exception {
        String bridgeSecret = "test-bridge-secret";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> sendJson(exchange, 200, "{"
            + "\"signedIn\":true,"
            + "\"username\":\"Player\","
            + "\"minecraftUuid\":\"" + SELF_ID + "\","
            + "\"verifiedPlayer\":true,"
            + "\"maplePlus\":false,"
            + "\"badge\":\"none\","
            + "\"badges\":[],"
            + "\"cosmetics\":[],"
            + "\"verifiedUuids\":[]"
            + "}"));
        server.createContext("/v1/verified-players", exchange ->
            sendJson(exchange, 401, "{\"error\":\"unauthorized\"}"));
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, () -> MapleBridgeClient.currentSession().signedIn());

        assertFalse(MapleIdentity.isVerified(BUDDY_A));
        awaitCondition(3000, () -> !MapleBridgeClient.currentSession().signedIn());
        assertFalse(MaplePlatformState.current().verifiedPlayer());
    }

    @Test
    void oversizedBridgeResponsesAreRejectedBeforeSessionStateChanges() throws Exception {
        byte[] oversized = ("{\"signedIn\":true,\"username\":\"must-not-be-read\"}" + " ".repeat(1024 * 1024))
            .getBytes(StandardCharsets.UTF_8);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> {
            exchange.sendResponseHeaders(200, oversized.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(oversized);
            }
        });
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), "test-secret");
        MapleBridgeClient.refreshSession();

        assertFalse(MapleBridgeClient.currentSession().signedIn());
        assertFalse(MaplePlatformState.current().verifiedPlayer());
    }

    @Test
    void sessionPollPopulatesBootstrapMetadataAndVerifiesBbmodelAssetIntegrity() throws Exception {
        byte[] modelBytes = "{\"name\":\"autumn_3d_cloak\",\"elements\":[]}".getBytes(StandardCharsets.UTF_8);
        String expectedSha = sha256Hex(modelBytes);
        AtomicInteger modelHits = new AtomicInteger(0);
        AtomicBoolean tamperNext = new AtomicBoolean(false);
        String bridgeSecret = "test-bridge-secret-3d";

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            sendJson(exchange, 200, "{"
                + "\"signedIn\":true,"
                + "\"accountId\":\"acct-3d\","
                + "\"username\":\"ModelPlayer\","
                + "\"minecraftUuid\":\"" + SELF_ID + "\","
                + "\"verifiedPlayer\":true,"
                + "\"maplePlus\":true,"
                + "\"badge\":\"maple_plus\","
                + "\"tokenScope\":\"mod\","
                + "\"scopes\":[\"mod:read\"],"
                + "\"features\":{\"cosmetics3d\":true,\"emotes\":false},"
                + "\"approvedCdnHosts\":[\"assets.examplecdn.com\"],"
                + "\"syncedAtIso\":\"2026-12-11T15:30:00Z\","
                + "\"badges\":[],"
                + "\"cosmetics\":[{\"id\":\"cloak-3d\",\"kind\":\"cloaks\",\"name\":\"Autumn 3D Cloak\",\"modelFormat\":\"bbmodel\",\"assetVersion\":\"v5\",\"modelUrl\":\"https://assets.examplecdn.com/cloak.bbmodel\",\"modelSha256\":\"" + expectedSha + "\"}],"
                + "\"verifiedUuids\":[\"" + SELF_ID + "\"]"
                + "}");
        });
        server.createContext("/assets/cloak.bbmodel", exchange -> {
            int n = modelHits.incrementAndGet();
            if (tamperNext.get()) {
                byte[] bad = "{\"tampered\":true}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("X-Maple-Asset-Sha256", expectedSha);
                exchange.sendResponseHeaders(200, bad.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(bad); }
                return;
            }
            String ifNoneMatch = exchange.getRequestHeaders().getFirst("If-None-Match");
            if (n > 1 && "\"bb-v5\"".equals(ifNoneMatch)) {
                exchange.getResponseHeaders().set("ETag", "\"bb-v5\"");
                exchange.sendResponseHeaders(304, -1);
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("ETag", "\"bb-v5\"");
            exchange.getResponseHeaders().set("X-Maple-Asset-Sha256", expectedSha);
            exchange.sendResponseHeaders(200, modelBytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(modelBytes); }
        });
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        MapleBridgeClient.startWithEndpoint(baseUrl, bridgeSecret);
        awaitCondition(3000, () -> MapleBridgeClient.currentSession().signedIn());

        MapleBridgeClient.SessionSnapshot sess = MapleBridgeClient.currentSession();
        assertEquals("mod", sess.tokenScope());
        assertEquals(List.of("mod:read"), sess.scopes());
        assertTrue(MaplePlatformState.current().isFeatureEnabled("cosmetics3d"));
        assertFalse(MaplePlatformState.current().isFeatureEnabled("emotes"));
        assertEquals(List.of("assets.examplecdn.com"), MaplePlatformState.current().approvedCdnHosts());
        assertEquals("bbmodel", sess.cosmetics().get(0).modelFormat());
        assertEquals(expectedSha, sess.cosmetics().get(0).modelSha256());

        // Strict production check rejects untrusted URLs before touching the network.
        MapleBridgeClient.AssetDownloadResult untrusted = MapleBridgeClient.fetchVerifiedAsset(
            "https://evil.attacker.example/cloak.bbmodel", expectedSha, true
        );
        assertEquals(MapleBridgeClient.AssetDownloadStatus.REJECTED, untrusted.status());

        // Loopback test check verifies SHA-256, caches ETag, and respects 304 Not Modified.
        String modelUrl = baseUrl + "/assets/cloak.bbmodel";
        MapleBridgeClient.AssetDownloadResult first = MapleBridgeClient.fetchVerifiedAssetForTesting(modelUrl, expectedSha, true);
        assertEquals(MapleBridgeClient.AssetDownloadStatus.MODIFIED, first.status());
        assertEquals(expectedSha, first.asset().sha256Hex());

        MapleBridgeClient.AssetDownloadResult notMod = MapleBridgeClient.fetchVerifiedAssetForTesting(modelUrl, expectedSha, true);
        assertEquals(MapleBridgeClient.AssetDownloadStatus.NOT_MODIFIED, notMod.status());

        // Tampered payload rejected even with spoofed X-Maple-Asset-Sha256 header.
        tamperNext.set(true);
        String modelUrl2 = baseUrl + "/assets/cloak.bbmodel?v=2";
        MapleBridgeClient.AssetDownloadResult bad = MapleBridgeClient.fetchVerifiedAssetForTesting(modelUrl2, expectedSha, true);
        assertEquals(MapleBridgeClient.AssetDownloadStatus.REJECTED, bad.status());

        // Stop/clear wipes cached cosmetic assets.
        MapleBridgeClient.stopForTesting();
        assertNull(MapleBridgeClient.getCachedAsset(modelUrl));
    }

    @Test
    void socialHydrationHeartbeatEventsDmSendAndFailClosedWork() throws Exception {
        String bridgeSecret = "test-bridge-secret-social";
        AtomicBoolean offlineHeartbeatSeen = new AtomicBoolean(false);
        AtomicInteger eventsCallCount = new AtomicInteger(0);
        AtomicBoolean return429OnSecondEvent = new AtomicBoolean(false);
        java.util.List<String> heartbeats = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

        assertEquals("play.mapleclient.net:25565", MapleSocialClient.normalizeServerAddress("  Play.MapleClient.NET:25565 "));
        assertNull(MapleSocialClient.normalizeServerAddress("https://play.mapleclient.net"));
        assertNull(MapleSocialClient.normalizeServerAddress("bad:0"));
        assertNull(MapleSocialClient.normalizeServerAddress("bad host!"));
        assertEquals("hello", MapleSocialClient.sanitizeAndValidateDmBody("  hello\0".replace("\0", "") + " "));
        assertNull(MapleSocialClient.sanitizeAndValidateDmBody("hi\0there"));
        assertNull(MapleSocialClient.sanitizeAndValidateDmBody("   "));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> sendJson(exchange, 200, "{"
            + "\"signedIn\":true,"
            + "\"accountId\":\"acct-social\","
            + "\"username\":\"Alice\","
            + "\"minecraftUuid\":\"" + SELF_ID + "\","
            + "\"verifiedPlayer\":true,"
            + "\"maplePlus\":false,"
            + "\"badge\":\"none\","
            + "\"badges\":[],"
            + "\"cosmetics\":[],"
            + "\"verifiedUuids\":[\"" + SELF_ID + "\"]"
            + "}"));
        server.createContext("/v1/server", exchange -> sendJson(exchange, 200, "{\"ok\":true}"));
        server.createContext("/v1/social/friends/requests", exchange ->
            sendJson(exchange, 200, "{\"incoming\":[],\"outgoing\":[]}"));
        server.createContext("/v1/social/friends", exchange -> sendJson(exchange, 200, "{"
            + "\"friends\":[{\"friendshipId\":\"fr_1\",\"sinceIso\":\"2026-12-13T10:00:00Z\","
            + "\"player\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"username\":\"BuddyA\",\"mapleVerified\":true,\"rank\":\"partner\",\"maplePlusActive\":false},"
            + "\"presence\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"status\":\"online\",\"clientSurface\":\"mod\",\"serverAddress\":\"mc.mapleclient.net\",\"hidden\":false}}],"
            + "\"count\":1"
            + "}"));
        server.createContext("/v1/social/blocks", exchange ->
            sendJson(exchange, 200, "{\"blocks\":[],\"count\":0}"));
        server.createContext("/v1/social/privacy", exchange ->
            sendJson(exchange, 200, "{\"settings\":{\"minecraftUuid\":\"0123456789abcdef0123456789abcdef\",\"friendRequestsPolicy\":\"everyone\",\"presencePolicy\":\"friends\",\"dmPolicy\":\"friends\"}}"));
        server.createContext("/v1/social/conversations/dm_1/messages", exchange -> {
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(body.contains("\"clientNonce\""));
                sendJson(exchange, 201, "{"
                    + "\"ok\":true,\"deduplicated\":false,"
                    + "\"message\":{\"id\":\"msg_2\",\"conversationId\":\"dm_1\",\"senderUuid\":\"0123456789abcdef0123456789abcdef\",\"recipientUuid\":\"aaaaaaaa000011112222333344445555\",\"body\":\"gg!\",\"clientNonce\":\"nonce-test-1\",\"createdAtIso\":\"2026-12-13T12:05:00Z\"}"
                    + "}");
            } else {
                sendJson(exchange, 200, "{"
                    + "\"ok\":true,\"conversationId\":\"dm_1\","
                    + "\"messages\":[{\"id\":\"msg_1\",\"conversationId\":\"dm_1\",\"senderUuid\":\"aaaaaaaa000011112222333344445555\",\"recipientUuid\":\"0123456789abcdef0123456789abcdef\",\"body\":\"hey\",\"createdAtIso\":\"2026-12-13T12:00:00Z\"}],"
                    + "\"hasMore\":false,\"prevCursor\":null,\"nextCursor\":null"
                    + "}");
            }
        });
        server.createContext("/v1/social/conversations/dm_1/read", exchange ->
            sendJson(exchange, 200, "{\"ok\":true,\"conversationId\":\"dm_1\",\"unreadCount\":0}"));
        server.createContext("/v1/social/conversations", exchange -> sendJson(exchange, 200, "{"
            + "\"conversations\":[{\"id\":\"dm_1\",\"peerUuid\":\"aaaaaaaa000011112222333344445555\","
            + "\"peer\":{\"minecraftUuid\":\"aaaaaaaa000011112222333344445555\",\"username\":\"BuddyA\",\"mapleVerified\":true},"
            + "\"peerPresence\":{\"minecraftUuid\":\"aaaaaaaa000011112222333344445555\",\"status\":\"online\",\"clientSurface\":\"mod\",\"serverAddress\":\"mc.mapleclient.net\",\"hidden\":false},"
            + "\"lastMessageId\":\"msg_1\",\"lastMessagePreview\":\"hey\",\"lastMessageAtIso\":\"2026-12-13T12:00:00Z\",\"unreadCount\":1,\"canSendDirectMessage\":true}]"
            + "}"));
        server.createContext("/v1/social/presence/heartbeat", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            heartbeats.add(body);
            if (body.contains("\"status\":\"offline\"")) {
                offlineHeartbeatSeen.set(true);
            }
            sendJson(exchange, 200, "{\"ok\":true,\"presence\":{\"minecraftUuid\":\"0123456789abcdef0123456789abcdef\",\"status\":\"online\",\"clientSurface\":\"mod\",\"hidden\":false}}");
        });
        server.createContext("/v1/social/events", exchange -> {
            int n = eventsCallCount.incrementAndGet();
            if (n == 1) {
                sendJson(exchange, 200, "{"
                    + "\"ok\":true,\"afterIso\":null,\"cursorIso\":\"2026-12-13T12:06:00Z\",\"serverTimeIso\":\"2026-12-13T12:06:00Z\",\"hasMore\":false,"
                    + "\"events\":[{\"type\":\"presence_update\",\"occurredAtIso\":\"2026-12-13T12:05:30Z\","
                    + "\"presence\":{\"minecraftUuid\":\"aaaaaaaa000011112222333344445555\",\"status\":\"away\",\"clientSurface\":\"launcher\",\"serverAddress\":null,\"hidden\":false}}]"
                    + "}");
            } else if (return429OnSecondEvent.get()) {
                sendJson(exchange, 429, "{\"error\":\"Too many requests\",\"code\":\"RATE_LIMITED\",\"status\":429,\"retryAfterSeconds\":7}");
            } else {
                sendJson(exchange, 200, "{\"ok\":true,\"cursorIso\":\"2026-12-13T12:06:05Z\",\"serverTimeIso\":\"2026-12-13T12:06:05Z\",\"hasMore\":false,\"events\":[]}");
            }
        });
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, () -> MapleSocialClient.isSignedIn() && !MapleSocialClient.friends().isEmpty());
        assertEquals(1, SocialData.friends().size());
        assertEquals("BuddyA", SocialData.friends().get(0).name());
        assertEquals(dev.mapleclient.core.social.FriendEntry.Presence.IN_GAME, SocialData.friends().get(0).presence());
        assertEquals("mc.mapleclient.net", SocialData.friends().get(0).detail());

        // Active chat screen accelerates polling to 4s (3-5s contract) vs 20s background (15-30s contract)
        assertEquals(MapleSocialClient.EVENTS_BACKGROUND_INTERVAL_MS, MapleSocialClient.currentEventsIntervalMs());
        MapleSocialClient.setSocialScreenState(true, "dm_1");
        assertEquals(MapleSocialClient.EVENTS_ACTIVE_CHAT_INTERVAL_MS, MapleSocialClient.currentEventsIntervalMs());

        // Server change triggers immediate heartbeat carrying normalized serverAddress
        MapleBridgeClient.reportServer("Play.TestServer.NET:25565");
        awaitCondition(3000, () -> heartbeats.stream().anyMatch(h -> h.contains("play.testserver.net:25565")));

        // Load messages + send DM with explicit clientNonce
        var loaded = MapleSocialClient.loadMessagesAsync("dm_1", null, null, 50).get();
        assertTrue(loaded.ok());
        assertEquals(1, loaded.data().messages().size());
        var sent = MapleSocialClient.sendMessageAsync("dm_1", "gg!", "nonce-test-1").get();
        assertTrue(sent.ok());
        assertEquals("msg_2", sent.data().id());

        // Event polling applies presence_update and handles 429 rate-limit backoff
        awaitCondition(5000, () -> eventsCallCount.get() >= 1
            && "away".equals(MapleSocialClient.friends().get(0).presence().status()));
        return429OnSecondEvent.set(true);
        var rateLimited = MapleSocialClient.pollEventsOnce();
        assertFalse(rateLimited.ok());
        assertEquals(429, rateLimited.error().status());

        // Shutdown sends best-effort offline heartbeat and clears all in-memory social state fail-closed
        MapleBridgeClient.shutdownOnExit();
        assertTrue(offlineHeartbeatSeen.get(), "shutdownOnExit must dispatch best-effort offline heartbeat");
        assertFalse(MapleSocialClient.isSignedIn());
        assertTrue(MapleSocialClient.friends().isEmpty());
        assertTrue(SocialData.friends().isEmpty());
    }

    @Test
    void partnerRoleAndOpaquePrimaryRoleSlugDoNotLeakIntoEquippedBadgeOrGetOverriddenByMaplePlus() throws Exception {
        String bridgeSecret = "test-bridge-secret-role";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> sendJson(exchange, 200, "{"
            + "\"signedIn\":true,"
            + "\"accountId\":\"acct-partner\","
            + "\"username\":\"PartnerSelf\","
            + "\"minecraftUuid\":\"" + SELF_ID + "\","
            + "\"verifiedPlayer\":true,"
            + "\"maplePlus\":true,"
            + "\"role\":\"partner\","
            + "\"badges\":[],"
            + "\"cosmetics\":[],"
            + "\"verifiedUuids\":[\"" + SELF_ID + "\"]"
            + "}"));
        server.createContext("/v1/verified-players", exchange -> sendJson(exchange, 200, "{"
            + "\"verifiedUuids\":[\"" + BUDDY_A + "\"],"
            + "\"activeUuids\":[\"" + BUDDY_A + "\"],"
            + "\"players\":{"
            + "\"aaaaaaaa000011112222333344445555\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"username\":\"BuddyMod\",\"mapleVerified\":true,\"maplePlusActive\":true,\"primaryRole\":{\"id\":\"opaque_role_42\",\"slug\":\"moderation\"},\"badges\":[],\"equippedCosmetics\":[]}"
            + "}}"));
        server.createContext("/v1/social/friends", exchange -> sendJson(exchange, 200, "{"
            + "\"friends\":[{\"friendshipId\":\"fr_opaque\",\"sinceIso\":\"2026-12-13T10:00:00Z\","
            + "\"player\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"username\":\"BuddyMod\",\"mapleVerified\":true,\"primaryRole\":{\"id\":\"opaque_role_42\",\"slug\":\"moderation\"},\"maplePlusActive\":true},"
            + "\"presence\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"status\":\"online\",\"clientSurface\":\"mod\",\"hidden\":false}}],"
            + "\"count\":1}"));
        server.createContext("/v1/social/friends/requests", exchange ->
            sendJson(exchange, 200, "{\"incoming\":[],\"outgoing\":[]}"));
        server.createContext("/v1/social/blocks", exchange ->
            sendJson(exchange, 200, "{\"blocks\":[],\"count\":0}"));
        server.createContext("/v1/social/conversations", exchange ->
            sendJson(exchange, 200, "{\"conversations\":[]}"));
        server.createContext("/v1/social/privacy", exchange ->
            sendJson(exchange, 200, "{\"settings\":{\"minecraftUuid\":\"0123456789abcdef0123456789abcdef\",\"friendRequestsPolicy\":\"everyone\",\"presencePolicy\":\"friends\",\"dmPolicy\":\"friends\"}}"));
        server.createContext("/v1/social/presence/heartbeat", exchange ->
            sendJson(exchange, 200, "{\"ok\":true}"));
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, () -> MapleBridgeClient.currentSession().signedIn());

        // +Maple must NOT override Partner primary role, and partner role must NOT leak into equippedBadge.
        assertEquals(dev.mapleclient.core.identity.MapleRank.PARTNER, MaplePlatformState.rankForLocal());
        assertNull(MaplePlatformState.equippedBadgeFor(SELF_ID));

        MapleIdentity.isVerified(BUDDY_A);
        awaitCondition(3000, () -> MapleIdentity.isVerified(BUDDY_A) && !MapleSocialClient.friends().isEmpty());
        assertEquals(dev.mapleclient.core.identity.MapleRank.MODERATION, MaplePlatformState.rankFor(BUDDY_A));
        assertNull(MaplePlatformState.equippedBadgeFor(BUDDY_A));
        assertEquals(dev.mapleclient.core.identity.MapleRank.MODERATION, MapleSocialClient.friends().get(0).player().rank());
    }

    @Test
    void messagePaginationAndStaleConversationSwitchGuardWork() throws Exception {
        String bridgeSecret = "test-bridge-secret-pagination";
        CountDownLatch enteredDm1 = new CountDownLatch(1);
        CountDownLatch releaseDm1 = new CountDownLatch(1);
        AtomicInteger dm1ReadCalls = new AtomicInteger(0);
        AtomicInteger dm2ReadCalls = new AtomicInteger(0);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> sendJson(exchange, 200, "{"
            + "\"signedIn\":true,"
            + "\"accountId\":\"acct-page\","
            + "\"username\":\"Alice\","
            + "\"minecraftUuid\":\"" + SELF_ID + "\","
            + "\"verifiedPlayer\":true,"
            + "\"maplePlus\":false,"
            + "\"badge\":\"none\","
            + "\"badges\":[],"
            + "\"cosmetics\":[],"
            + "\"verifiedUuids\":[\"" + SELF_ID + "\"]"
            + "}"));
        server.createContext("/v1/social/friends", exchange -> sendJson(exchange, 200, "{\"friends\":[],\"count\":0}"));
        server.createContext("/v1/social/friends/requests", exchange -> sendJson(exchange, 200, "{\"incoming\":[],\"outgoing\":[]}"));
        server.createContext("/v1/social/blocks", exchange -> sendJson(exchange, 200, "{\"blocks\":[],\"count\":0}"));
        server.createContext("/v1/social/privacy", exchange ->
            sendJson(exchange, 200, "{\"settings\":{\"minecraftUuid\":\"0123456789abcdef0123456789abcdef\",\"friendRequestsPolicy\":\"everyone\",\"presencePolicy\":\"friends\",\"dmPolicy\":\"friends\"}}"));
        server.createContext("/v1/social/conversations", exchange -> sendJson(exchange, 200, "{\"conversations\":[]}"));
        server.createContext("/v1/social/presence/heartbeat", exchange -> sendJson(exchange, 200, "{\"ok\":true}"));
        server.createContext("/v1/social/conversations/dm_1/read", exchange -> {
            dm1ReadCalls.incrementAndGet();
            sendJson(exchange, 200, "{\"ok\":true,\"conversationId\":\"dm_1\",\"unreadCount\":0}");
        });
        server.createContext("/v1/social/conversations/dm_2/read", exchange -> {
            dm2ReadCalls.incrementAndGet();
            sendJson(exchange, 200, "{\"ok\":true,\"conversationId\":\"dm_2\",\"unreadCount\":0}");
        });
        server.createContext("/v1/social/conversations/dm_1/messages", exchange -> {
            enteredDm1.countDown();
            try {
                releaseDm1.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) { }
            sendJson(exchange, 200, "{"
                + "\"ok\":true,\"conversationId\":\"dm_1\","
                + "\"messages\":[{\"id\":\"msg_a1\",\"conversationId\":\"dm_1\",\"senderUuid\":\"aaaaaaaa000011112222333344445555\",\"recipientUuid\":\"0123456789abcdef0123456789abcdef\",\"body\":\"stale conv\",\"createdAtIso\":\"2026-12-13T12:00:00Z\"}],"
                + "\"hasMore\":false,\"prevCursor\":null,\"nextCursor\":null"
                + "}");
        });
        server.createContext("/v1/social/conversations/dm_2/messages", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            if (query != null && query.contains("before=msg_b2")) {
                sendJson(exchange, 200, "{"
                    + "\"ok\":true,\"conversationId\":\"dm_2\","
                    + "\"messages\":[{\"id\":\"msg_b1\",\"conversationId\":\"dm_2\",\"senderUuid\":\"bbbbbbbb000011112222333344445555\",\"recipientUuid\":\"0123456789abcdef0123456789abcdef\",\"body\":\"older\",\"createdAtIso\":\"2026-12-13T11:55:00Z\"}],"
                    + "\"hasMore\":false,\"prevCursor\":null,\"nextCursor\":null"
                    + "}");
            } else {
                sendJson(exchange, 200, "{"
                    + "\"ok\":true,\"conversationId\":\"dm_2\","
                    + "\"messages\":[{\"id\":\"msg_b2\",\"conversationId\":\"dm_2\",\"senderUuid\":\"0123456789abcdef0123456789abcdef\",\"recipientUuid\":\"bbbbbbbb000011112222333344445555\",\"body\":\"newer\",\"createdAtIso\":\"2026-12-13T12:01:00Z\"}],"
                    + "\"hasMore\":true,\"prevCursor\":\"msg_b2\",\"nextCursor\":null"
                    + "}");
            }
        });
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, MapleSocialClient::isSignedIn);

        // Start loading dm_1 while viewing dm_1, then switch to dm_2 before dm_1 completes.
        MapleSocialClient.setSocialScreenState(true, "dm_1");
        var dm1Future = MapleSocialClient.loadMessagesAsync("dm_1", null, null, 50);
        assertTrue(enteredDm1.await(3, TimeUnit.SECONDS));
        MapleSocialClient.setSocialScreenState(true, "dm_2");
        releaseDm1.countDown();

        var dm1Res = dm1Future.get(3, TimeUnit.SECONDS);
        assertTrue(dm1Res.ok());
        assertEquals(0, dm1ReadCalls.get(), "Stale loadMessagesAsync must not mark previously selected conversation read");

        // Load dm_2 initial page and then paginate older messages using prevCursor.
        var dm2Initial = MapleSocialClient.loadMessagesAsync("dm_2", null, null, 50).get(3, TimeUnit.SECONDS);
        assertTrue(dm2Initial.ok());
        assertTrue(dm2Initial.data().hasMore());
        assertEquals("msg_b2", dm2Initial.data().prevCursor());
        assertEquals(1, dm2ReadCalls.get());

        var dm2Older = MapleSocialClient.loadMessagesAsync("dm_2", dm2Initial.data().prevCursor(), null, 50).get(3, TimeUnit.SECONDS);
        assertTrue(dm2Older.ok());
        assertFalse(dm2Older.data().hasMore());
        assertNull(dm2Older.data().prevCursor());
        assertEquals(2, dm2Older.data().messages().size());
        assertEquals("msg_b1", dm2Older.data().messages().get(0).id());
        assertEquals("msg_b2", dm2Older.data().messages().get(1).id());
        assertEquals(1, dm2ReadCalls.get(), "Loading older messages must not trigger an extra mark-read call");
        assertEquals(1, MapleSocialClient.messagesFor("dm_1").messages().size());
        assertEquals("msg_a1", MapleSocialClient.messagesFor("dm_1").messages().get(0).id());
    }

    @Test
    void syncsLanguageAndFriendLimitMetadataAndHandlesFriendLimitError() throws Exception {
        String bridgeSecret = "test-lang-limit";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> sendJson(exchange, 200, "{"
            + "\"signedIn\":true,"
            + "\"accountId\":\"acct-lang\","
            + "\"username\":\"MaplePlayer\","
            + "\"minecraftUuid\":\"" + SELF_ID + "\","
            + "\"verifiedPlayer\":true,"
            + "\"maplePlus\":false,"
            + "\"language\":\"ar\","
            + "\"badges\":[],"
            + "\"cosmetics\":[]"
            + "}"));
        server.createContext("/v1/social/friends/requests", exchange -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                sendJson(exchange, 403, "{\"code\":\"FRIEND_LIMIT_REACHED\",\"error\":\"Free accounts can have up to 100 friends.\"}");
            } else {
                sendJson(exchange, 200, "{\"incoming\":[],\"outgoing\":[]}");
            }
        });
        server.createContext("/v1/social/friends", exchange -> sendJson(exchange, 200, "{"
            + "\"friends\":[],"
            + "\"count\":100,"
            + "\"limit\":100,"
            + "\"remaining\":0,"
            + "\"isUnlimited\":false,"
            + "\"maplePlusActive\":false"
            + "}"));
        server.createContext("/v1/social/conversations", exchange -> sendJson(exchange, 200, "{\"conversations\":[]}"));
        server.createContext("/v1/social/blocks", exchange -> sendJson(exchange, 200, "{\"blocks\":[]}"));
        server.createContext("/v1/social/privacy", exchange -> sendJson(exchange, 200, "{\"settings\":{\"friendRequestsPolicy\":\"everyone\",\"presencePolicy\":\"friends\",\"dmPolicy\":\"friends\"}}"));
        server.createContext("/v1/social/presence/heartbeat", exchange -> sendJson(exchange, 200, "{\"presence\":{\"status\":\"online\"}}"));
        server.createContext("/v1/social/events", exchange -> sendJson(exchange, 200, "{\"events\":[],\"hasMore\":false}"));
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, () -> MapleSocialClient.isSignedIn() && "ar".equals(MapleLanguage.getActive()));
        awaitCondition(3000, () -> MapleSocialClient.friendLimit().hasAuthoritativeLimit());

        assertTrue(MapleLanguage.isRtl());
        assertEquals(100, MapleSocialClient.friendLimit().count());
        assertEquals(Integer.valueOf(100), MapleSocialClient.friendLimit().limit());
        assertFalse(MapleSocialClient.friendLimit().isUnlimited());
        assertTrue(MapleSocialClient.friendLimit().isNearLimit());

        var reqRes = MapleSocialClient.sendFriendRequestAsync(BUDDY_A.toString(), "BuddyA").get(3, TimeUnit.SECONDS);
        assertFalse(reqRes.ok());
        assertNotNull(reqRes.error());
        assertTrue(reqRes.error().isFriendLimitReached());
    }

    @Test
    void cosmeticsCatalogEquipUnequipAndFailClosedClearing() throws Exception {
        String bridgeSecret = "test-cosmetics-secret";
        AtomicBoolean signedIn = new AtomicBoolean(true);
        AtomicBoolean cloakEquipped = new AtomicBoolean(false);
        AtomicBoolean wingsEquipped = new AtomicBoolean(true);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            if (!signedIn.get()) {
                sendJson(exchange, 200, "{\"signedIn\":false,\"badges\":[],\"cosmetics\":[]}");
                return;
            }
            StringBuilder cosJson = new StringBuilder("[");
            boolean first = true;
            if (cloakEquipped.get()) {
                cosJson.append("{\"id\":\"cos-cloak\",\"kind\":\"cape\",\"name\":\"Maple Cloak\",\"equipped\":true}");
                first = false;
            }
            if (wingsEquipped.get()) {
                if (!first) cosJson.append(",");
                cosJson.append("{\"id\":\"cos-wings\",\"kind\":\"wings\",\"name\":\"Ember Wings\",\"equipped\":true}");
            }
            cosJson.append("]");
            sendJson(exchange, 200, "{"
                + "\"signedIn\":true,"
                + "\"accountId\":\"acct-cos\","
                + "\"username\":\"MaplePlayer\","
                + "\"minecraftUuid\":\"" + SELF_ID + "\","
                + "\"verifiedPlayer\":true,"
                + "\"maplePlus\":true,"
                + "\"badges\":[],"
                + "\"cosmetics\":" + cosJson
                + "}");
        });
        server.createContext("/v1/cosmetics/equipped", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            if (!"PATCH".equals(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"method\"}");
                return;
            }
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean eq = body.contains("\"equipped\":true");
            if (body.contains("cos-cloak")) cloakEquipped.set(eq);
            if (body.contains("cos-wings")) wingsEquipped.set(eq);
            sendJson(exchange, 200, "{\"ok\":true}");
        });
        server.createContext("/v1/cosmetics", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            sendJson(exchange, 200, "{\"cosmetics\":["
                + "{\"id\":\"cos-cloak\",\"kind\":\"cape\",\"name\":\"Maple Cloak\",\"equipped\":" + cloakEquipped.get() + "},"
                + "{\"id\":\"cos-wings\",\"kind\":\"wings\",\"name\":\"Ember Wings\",\"equipped\":" + wingsEquipped.get() + "}"
                + "]}");
        });
        server.createContext("/v1/social/friends/requests", exchange -> sendJson(exchange, 200, "{\"incoming\":[],\"outgoing\":[]}"));
        server.createContext("/v1/social/friends", exchange -> sendJson(exchange, 200, "{\"friends\":[]}"));
        server.createContext("/v1/social/conversations", exchange -> sendJson(exchange, 200, "{\"conversations\":[]}"));
        server.createContext("/v1/social/blocks", exchange -> sendJson(exchange, 200, "{\"blocks\":[]}"));
        server.createContext("/v1/social/privacy", exchange -> sendJson(exchange, 200, "{\"settings\":{\"friendRequestsPolicy\":\"everyone\",\"presencePolicy\":\"friends\",\"dmPolicy\":\"friends\"}}"));
        server.createContext("/v1/social/presence/heartbeat", exchange -> sendJson(exchange, 200, "{\"presence\":{\"status\":\"online\"}}"));
        server.createContext("/v1/social/events", exchange -> sendJson(exchange, 200, "{\"events\":[],\"hasMore\":false}"));
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, MapleSocialClient::isSignedIn);

        var list = MapleBridgeClient.refreshOwnedCosmeticsAsync().get(3, TimeUnit.SECONDS);
        assertEquals(2, list.size());
        assertEquals("cos-cloak", list.get(0).id());
        assertFalse(list.get(0).equipped());
        assertTrue(list.get(1).equipped());

        assertTrue(MapleBridgeClient.setCosmeticEquippedAsync("cos-cloak", true).get(3, TimeUnit.SECONDS));
        awaitCondition(3000, () -> MaplePlatformState.current().cosmetics().stream().anyMatch(c -> "cos-cloak".equals(c.id())));
        awaitCondition(3000, () -> MapleBridgeClient.ownedCosmetics().stream().anyMatch(c -> "cos-cloak".equals(c.id()) && c.equipped()));

        assertTrue(MapleBridgeClient.unequipAllCosmeticsAsync().get(3, TimeUnit.SECONDS));
        awaitCondition(3000, () -> MaplePlatformState.current().cosmetics().isEmpty());

        // Sign out / fail-closed must clear ownedCosmetics as well.
        signedIn.set(false);
        MapleBridgeClient.refreshSession();
        assertFalse(MapleSocialClient.isSignedIn());
        assertTrue(MapleBridgeClient.ownedCosmetics().isEmpty());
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

    private static boolean checkBearer(HttpExchange exchange, String expected) {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        return ("Bearer " + expected).equals(auth);
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private interface Condition {
        boolean check();
    }

    private static void awaitCondition(long timeoutMs, Condition cond) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (cond.check()) return;
            Thread.sleep(20);
        }
        assertTrue(cond.check(), "Timed out waiting for condition");
    }
}
