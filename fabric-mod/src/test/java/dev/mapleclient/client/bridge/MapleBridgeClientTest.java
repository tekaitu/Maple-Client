package dev.mapleclient.client.bridge;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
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
        assertEquals(dev.mapleclient.core.identity.MapleRank.DEVELOPMENT, MaplePlatformState.rankForLocal());
        assertNull(MaplePlatformState.equippedBadgeFor(SELF_ID));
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
