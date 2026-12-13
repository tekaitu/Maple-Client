package dev.cirrus.client.bridge;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.cirrus.core.identity.MapleBadge;
import dev.cirrus.core.identity.MapleIdentity;
import dev.cirrus.core.identity.MaplePlatformState;
import dev.cirrus.core.social.FriendEntry;
import dev.cirrus.core.social.SocialData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class MapleBridgeClientTest {
    private static final UUID SELF_ID = UUID.fromString("01234567-89ab-cdef-0123-456789abcdef");
    private static final UUID BUDDY_A = UUID.fromString("aaaaaaaa-0000-1111-2222-333344445555");
    private static final UUID BUDDY_B = UUID.fromString("bbbbbbbb-0000-1111-2222-333344445555");

    private HttpServer server;

    @AfterEach
    void tearDown() {
        MapleBridgeClient.stopForTesting();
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
        server.createContext("/v1/verified-players", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            lookupRequests.incrementAndGet();
            sendJson(exchange, 200, "{"
                + "\"verifiedUuids\":[\"" + BUDDY_A + "\",\"" + BUDDY_B + "\"],"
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
        assertEquals(1, SocialData.equippedCosmetics().size());

        // Non-blocking lookup triggers background batch for BUDDY_A and BUDDY_B without blocking caller.
        long startNs = System.nanoTime();
        MapleIdentity.isVerified(BUDDY_A);
        MapleIdentity.isVerified(BUDDY_B);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertTrue(elapsedMs < 200L, "MapleIdentity.isVerified must not block caller thread");

        awaitCondition(3000, () -> MapleIdentity.isVerified(BUDDY_A) && MapleIdentity.isVerified(BUDDY_B));
        assertNotNull(MaplePlatformState.verifiedPlayer(BUDDY_A));
        assertEquals(MapleBadge.Color.PURPLE, MaplePlatformState.primaryBadgeFor(BUDDY_A).color());
        assertTrue(lookupRequests.get() >= 1);

        // Simulate session revocation or sign-out while Minecraft remains open.
        signedIn.set(false);
        MapleBridgeClient.refreshSession();

        assertFalse(MapleBridgeClient.currentSession().signedIn());
        assertFalse(MaplePlatformState.current().verifiedPlayer());
        assertFalse(MaplePlatformState.current().isMaplePlusActiveNow());
        assertFalse(MapleIdentity.isVerified(BUDDY_A));
        assertNull(MaplePlatformState.verifiedPlayer(BUDDY_A));
        assertTrue(SocialData.equippedCosmetics().isEmpty());
        assertTrue(SocialData.friends().isEmpty());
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
    void bootstrapEtag304PreservesCachedStateAndClearsOnUnauthorized() throws Exception {
        String bridgeSecret = "test-bridge-secret";
        AtomicInteger bootstrapStep = new AtomicInteger(0);
        String goodSha = "a".repeat(64);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/session", exchange -> sendJson(exchange, 200, "{"
            + "\"signedIn\":true,"
            + "\"accountId\":\"acct-boot\","
            + "\"username\":\"MaplePlayer\","
            + "\"minecraftUuid\":\"" + SELF_ID + "\","
            + "\"verifiedPlayer\":true,"
            + "\"maplePlus\":false,"
            + "\"badge\":\"none\","
            + "\"badges\":[],"
            + "\"cosmetics\":[],"
            + "\"verifiedUuids\":[]"
            + "}"));
        server.createContext("/v1/bootstrap", exchange -> {
            if (!checkBearer(exchange, bridgeSecret)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            int step = bootstrapStep.getAndIncrement();
            if (step == 0) {
                exchange.getResponseHeaders().set("ETag", "\"boot-etag-1\"");
                sendJson(exchange, 200, "{"
                    + "\"minecraftUuid\":\"" + SELF_ID + "\","
                    + "\"username\":\"MaplePlayer\","
                    + "\"mapleVerified\":true,"
                    + "\"tokenScope\":\"mod:read\","
                    + "\"scopes\":[\"mod:read\"],"
                    + "\"maplePlus\":{\"active\":true,\"expiresAtIso\":\"2099-01-01T00:00:00Z\"},"
                    + "\"badges\":[{\"id\":\"developer\",\"name\":\"Developer\",\"category\":\"staff\",\"colorToken\":\"blue\",\"priority\":40,\"equipped\":true}],"
                    + "\"equippedCosmetics\":[{\"id\":\"cape-bb\",\"kind\":\"cloaks\",\"name\":\"Autumn Cape\",\"modelFormat\":\"bbmodel\",\"assetVersion\":\"v4\",\"modelUrl\":\"https://cdn.mapleclient.net/cape.bbmodel\",\"modelSha256\":\"" + goodSha + "\"}],"
                    + "\"features\":{\"wardrobe\":true},"
                    + "\"syncedAtIso\":\"2026-12-11T12:00:00Z\""
                    + "}");
            } else if (step == 1) {
                assertEquals("\"boot-etag-1\"", exchange.getRequestHeaders().getFirst("If-None-Match"));
                exchange.getResponseHeaders().set("ETag", "\"boot-etag-1\"");
                exchange.sendResponseHeaders(304, -1);
                exchange.close();
            } else {
                sendJson(exchange, 401, "{\"error\":\"mod_token_revoked\"}");
            }
        });
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, () -> "mod:read".equals(MapleBridgeClient.currentSession().tokenScope()));
        assertTrue(MaplePlatformState.current().isMaplePlusActiveNow());
        assertTrue(MaplePlatformState.current().hasFeature("wardrobe"));
        assertEquals("bbmodel", MaplePlatformState.current().cosmetics().get(0).modelFormat());
        assertEquals(goodSha, MaplePlatformState.current().cosmetics().get(0).modelSha256());

        // Trigger step 1 (HTTP 304 Not Modified) — must keep cached cosmetics, badges, and features!
        MapleBridgeClient.refreshBootstrap();
        assertTrue(MaplePlatformState.current().verifiedPlayer());
        assertTrue(MaplePlatformState.current().hasFeature("wardrobe"));
        assertEquals(1, MaplePlatformState.current().cosmetics().size());
        assertEquals("Autumn Cape", MaplePlatformState.current().cosmetics().get(0).name());

        // Trigger step 2 (HTTP 401 Unauthorized) — must fail-closed immediately.
        MapleBridgeClient.refreshBootstrap();
        assertFalse(MapleBridgeClient.currentSession().signedIn());
        assertFalse(MaplePlatformState.current().verifiedPlayer());
        assertTrue(MaplePlatformState.current().cosmetics().isEmpty());
    }

    @Test
    void syncsFriendsPresenceRequestsDirectMessagesAndClearsOn401() throws Exception {
        String bridgeSecret = "test-bridge-secret";
        AtomicBoolean forceDmForbidden = new AtomicBoolean(false);
        AtomicReference<String> lastHeartbeatBody = new AtomicReference<>("");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/v1/session", exchange -> sendJson(exchange, 200, "{"
            + "\"signedIn\":true,"
            + "\"accountId\":\"acct-social\","
            + "\"username\":\"MaplePlayer\","
            + "\"minecraftUuid\":\"" + SELF_ID + "\","
            + "\"verifiedPlayer\":true,"
            + "\"maplePlus\":false,"
            + "\"badge\":\"none\","
            + "\"badges\":[],"
            + "\"cosmetics\":[],"
            + "\"verifiedUuids\":[]"
            + "}"));
        server.createContext("/v1/server", exchange -> sendJson(exchange, 200, "{\"ok\":true}"));
        server.createContext("/v1/social/presence/heartbeat", exchange -> {
            lastHeartbeatBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            sendJson(exchange, 200, "{\"ok\":true,\"presence\":{\"minecraftUuid\":\"" + SELF_ID + "\",\"status\":\"online\",\"clientSurface\":\"mod\",\"hidden\":false}}");
        });
        server.createContext("/v1/social/friends", exchange -> sendJson(exchange, 200, "{"
            + "\"count\":2,"
            + "\"friends\":[{"
            + "\"friendshipId\":\"fr_1\","
            + "\"sinceIso\":\"2026-12-13T12:00:00Z\","
            + "\"player\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"username\":\"BuddyA\",\"mapleVerified\":true,\"primaryRole\":{\"id\":\"player\",\"name\":\"Player\",\"iconColorHex\":\"#E25303\"},\"equippedBadge\":{\"id\":\"creator_partner\",\"name\":\"Creator Partner\",\"colorHex\":\"#A855F7\"}},"
            + "\"presence\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"status\":\"online\",\"clientSurface\":\"mod\",\"serverAddress\":\"play.mapleclient.net:25565\",\"hidden\":false}"
            + "},{"
            + "\"friendshipId\":\"fr_2\","
            + "\"sinceIso\":\"2026-12-13T12:00:00Z\","
            + "\"player\":{\"minecraftUuid\":\"" + BUDDY_B + "\",\"username\":\"BuddyB\",\"mapleVerified\":true},"
            + "\"presence\":{\"minecraftUuid\":\"" + BUDDY_B + "\",\"status\":\"away\",\"clientSurface\":\"launcher\",\"hidden\":false}"
            + "}]}"));
        server.createContext("/v1/social/friends/requests", exchange -> sendJson(exchange, 200, "{\"incoming\":[],\"outgoing\":[]}"));
        server.createContext("/v1/social/conversations", exchange -> sendJson(exchange, 200, "{"
            + "\"conversations\":[{"
            + "\"id\":\"dm_1\","
            + "\"peerUuid\":\"" + BUDDY_A + "\","
            + "\"peer\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"username\":\"BuddyA\",\"mapleVerified\":true},"
            + "\"peerPresence\":{\"minecraftUuid\":\"" + BUDDY_A + "\",\"status\":\"online\",\"clientSurface\":\"mod\",\"serverAddress\":\"play.mapleclient.net:25565\",\"hidden\":false},"
            + "\"lastMessagePreview\":\"Wanna play?\","
            + "\"unreadCount\":2,"
            + "\"canSendDirectMessage\":true"
            + "}]}"));
        server.createContext("/v1/social/conversations/messages", exchange -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                if (forceDmForbidden.get()) {
                    sendJson(exchange, 403, "{\"error\":\"Direct messages are friends-only.\",\"code\":\"FRIENDS_ONLY_DM\",\"status\":403}");
                    return;
                }
                sendJson(exchange, 200, "{"
                    + "\"ok\":true,\"deduplicated\":false,"
                    + "\"message\":{\"id\":\"msg_2\",\"conversationId\":\"dm_1\",\"senderUuid\":\"" + SELF_ID + "\",\"recipientUuid\":\"" + BUDDY_A + "\",\"body\":\"On my way!\",\"clientNonce\":\"n1\",\"createdAtIso\":\"2026-12-13T12:01:00Z\"}"
                    + "}");
            } else {
                sendJson(exchange, 200, "{"
                    + "\"ok\":true,\"conversationId\":\"dm_1\",\"hasMore\":false,"
                    + "\"messages\":[{\"id\":\"msg_1\",\"conversationId\":\"dm_1\",\"senderUuid\":\"" + BUDDY_A + "\",\"recipientUuid\":\"" + SELF_ID + "\",\"body\":\"Wanna play?\",\"createdAtIso\":\"2026-12-13T12:00:00Z\"}]"
                    + "}");
            }
        });
        server.createContext("/v1/social/events", exchange -> sendJson(exchange, 200, "{"
            + "\"ok\":true,\"cursorIso\":\"2026-12-13T12:05:00Z\",\"serverTimeIso\":\"2026-12-13T12:05:00Z\",\"hasMore\":false,\"events\":[]"
            + "}"));
        server.start();

        MapleBridgeClient.startWithEndpoint("http://127.0.0.1:" + server.getAddress().getPort(), bridgeSecret);
        awaitCondition(3000, () -> !MapleBridgeClient.currentSocial().friends().isEmpty());

        List<FriendEntry> coreFriends = SocialData.friends();
        assertEquals(2, coreFriends.size());
        assertEquals("BuddyA", coreFriends.get(0).name());
        assertEquals(FriendEntry.Presence.IN_GAME, coreFriends.get(0).presence());
        assertEquals("play.mapleclient.net:25565", coreFriends.get(0).detail());
        assertEquals(FriendEntry.Presence.AWAY, coreFriends.get(1).presence());
        assertEquals(2, MapleBridgeClient.currentSocial().unreadMessagesCount());

        var pageRes = MapleBridgeClient.fetchMessagesAsync("dm_1", null, null).get(3, TimeUnit.SECONDS);
        assertTrue(pageRes.ok());
        assertEquals("Wanna play?", pageRes.data().messages().get(0).body());

        var sendOk = MapleBridgeClient.sendDirectMessageAsync("dm_1", "On my way!", "n1").get(3, TimeUnit.SECONDS);
        assertTrue(sendOk.ok());
        assertEquals("msg_2", sendOk.data().id());

        // Privacy rejection (403 FRIENDS_ONLY_DM) surfaces the code without tearing down the mod session.
        forceDmForbidden.set(true);
        var sendDenied = MapleBridgeClient.sendDirectMessageAsync("dm_1", "Test", "n2").get(3, TimeUnit.SECONDS);
        assertFalse(sendDenied.ok());
        assertEquals(403, sendDenied.status());
        assertEquals("FRIENDS_ONLY_DM", sendDenied.errorCode());
        assertTrue(MapleBridgeClient.currentSession().signedIn());

        // Reporting a multiplayer server triggers presence heartbeat with that server address.
        MapleBridgeClient.reportServer("play.hypixel.net");
        awaitCondition(3000, () -> lastHeartbeatBody.get().contains("play.hypixel.net"));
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
