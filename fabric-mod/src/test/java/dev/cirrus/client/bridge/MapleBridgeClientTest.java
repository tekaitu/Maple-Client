package dev.cirrus.client.bridge;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.cirrus.core.identity.MapleBadge;
import dev.cirrus.core.identity.MapleIdentity;
import dev.cirrus.core.identity.MaplePlatformState;
import dev.cirrus.core.social.SocialData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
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
