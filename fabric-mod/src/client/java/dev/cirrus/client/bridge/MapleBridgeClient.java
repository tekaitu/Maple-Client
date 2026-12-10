package dev.cirrus.client.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cirrus.core.identity.MapleIdentity;
import dev.cirrus.core.log.CoreLog;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Connects Maple Core inside Minecraft to the Maple Launcher's authenticated loopback IPC bridge
 * ({@code MAPLE_BRIDGE_URL} + {@code MAPLE_BRIDGE_TOKEN}).
 *
 * <p>Falls back cleanly when launched standalone without the bridge, leaving {@link MapleIdentity}
 * at its fail-closed default ({@code NOBODY}).
 */
public final class MapleBridgeClient {
    public record EquippedCosmetic(String id, String kind, String name, String textureUrl) { }

    public record SessionSnapshot(
        boolean signedIn,
        String accountId,
        String username,
        String minecraftUuid,
        boolean verifiedPlayer,
        boolean maplePlus,
        String badge,
        List<EquippedCosmetic> cosmetics
    ) {
        public static final SessionSnapshot OFFLINE = new SessionSnapshot(false, null, null, null, false, false, "none", List.of());
    }

    private static volatile SessionSnapshot current = SessionSnapshot.OFFLINE;
    private static final Set<String> VERIFIED_CACHE = ConcurrentHashMap.newKeySet();
    private static final Set<String> LOOKUP_IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static volatile String bridgeUrl;
    private static volatile String bridgeToken;
    private static volatile HttpClient http;
    private static ScheduledExecutorService executor;

    private MapleBridgeClient() { }

    public static synchronized void startFromEnv() {
        String url = System.getenv("MAPLE_BRIDGE_URL");
        String token = System.getenv("MAPLE_BRIDGE_TOKEN");
        if (url == null || url.isBlank() || token == null || token.isBlank()) {
            MapleIdentity.setProvider(null);
            return;
        }
        bridgeUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        bridgeToken = token.trim();
        synchronized (SERVER_REPORT_LOCK) {
            lastReportedServer = null;
        }
        http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

        MapleIdentity.setProvider(uuid -> {
            if (uuid == null) return false;
            String normalized = normalizeUuid(uuid);
            if (VERIFIED_CACHE.contains(normalized)) return true;
            schedulePlayerLookup(uuid.toString());
            return false;
        });

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "MapleBridgeClient");
            t.setDaemon(true);
            return t;
        });
        executor.execute(MapleBridgeClient::refreshSession);
        executor.scheduleWithFixedDelay(MapleBridgeClient::refreshSession, 20, 20, java.util.concurrent.TimeUnit.SECONDS);
    }

    public static SessionSnapshot currentSession() {
        return current;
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
            if (resp.statusCode() != 200) return;

            JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
            boolean signedIn = boolField(root, "signedIn");
            String accountId = strField(root, "accountId");
            String username = strField(root, "username");
            String mcUuid = strField(root, "minecraftUuid");
            boolean verified = boolField(root, "verifiedPlayer");
            boolean maplePlus = boolField(root, "maplePlus");
            String badge = strField(root, "badge");
            if (badge == null || badge.isBlank()) badge = "none";

            List<EquippedCosmetic> cosmetics = new CopyOnWriteArrayList<>();
            if (root.has("cosmetics") && root.get("cosmetics").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("cosmetics")) {
                    if (!el.isJsonObject()) continue;
                    JsonObject obj = el.getAsJsonObject();
                    cosmetics.add(new EquippedCosmetic(
                        strField(obj, "id"),
                        strField(obj, "kind"),
                        strField(obj, "name"),
                        strField(obj, "textureUrl")
                    ));
                }
            }

            if (root.has("verifiedUuids") && root.get("verifiedUuids").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("verifiedUuids")) {
                    if (el.isJsonPrimitive()) {
                        VERIFIED_CACHE.add(normalizeUuid(el.getAsString()));
                    }
                }
            }
            if (verified && mcUuid != null && !mcUuid.isBlank()) {
                VERIFIED_CACHE.add(normalizeUuid(mcUuid));
            }

            current = new SessionSnapshot(signedIn, accountId, username, mcUuid, verified, maplePlus, badge, List.copyOf(cosmetics));
        } catch (Exception e) {
            CoreLog.warn("Maple bridge session check could not reach launcher", e);
        }
    }

    private static void schedulePlayerLookup(String rawUuid) {
        if (bridgeUrl == null || bridgeToken == null || http == null || executor == null) return;
        String key = normalizeUuid(rawUuid);
        if (!LOOKUP_IN_FLIGHT.add(key)) return;
        executor.execute(() -> {
            try {
                JsonObject payload = new JsonObject();
                JsonArray arr = new JsonArray();
                arr.add(rawUuid);
                payload.add("uuids", arr);

                HttpRequest req = HttpRequest.newBuilder(URI.create(bridgeUrl + "/v1/verified-players"))
                    .timeout(Duration.ofSeconds(3))
                    .header("Authorization", "Bearer " + bridgeToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                    .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                    if (obj.has("verifiedUuids") && obj.get("verifiedUuids").isJsonArray()) {
                        for (JsonElement el : obj.getAsJsonArray("verifiedUuids")) {
                            if (el.isJsonPrimitive()) {
                                VERIFIED_CACHE.add(normalizeUuid(el.getAsString()));
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
                // Retry naturally only when cache expires/restarts; fail closed in UI.
            }
        });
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
}
