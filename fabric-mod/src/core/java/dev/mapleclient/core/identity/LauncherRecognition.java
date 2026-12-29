package dev.mapleclient.core.identity;

import dev.mapleclient.core.cosmetics.MiniJson;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;

/** {@link PlayerRecognition} for the Minecraft versions that have no other connection to the launcher. */
public final class LauncherRecognition implements PlayerRecognition.Bridge, PlayerRecognition.Observer {
    private static final int MAX_BYTES = 1024 * 1024;

    private final String url, token;

    private LauncherRecognition(String url, String token) { this.url = url; this.token = token; }

    /** Does nothing when the game was not started by the Maple launcher: then nobody can be recognized. */
    public static void start(PlayerRecognition.Visibility visible) {
        start(System.getenv("MAPLE_BRIDGE_URL"), System.getenv("MAPLE_BRIDGE_TOKEN"), visible);
    }

    static ScheduledExecutorService start(String url, String token, PlayerRecognition.Visibility visible) {
        if (url == null || !url.startsWith("http://127.0.0.1:") || token == null || token.isEmpty()) return null;
        ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override public Thread newThread(Runnable work) {
                Thread made = new Thread(work, "Maple recognition");
                made.setDaemon(true);
                return made;
            }
        });
        LauncherRecognition launcher = new LauncherRecognition(url, token);
        PlayerRecognition players = new PlayerRecognition(launcher, thread, launcher);
        MapleIdentity.setProvider(players);
        players.announce(visible);
        return thread;
    }

    @Override public PlayerRecognition.Answer post(String path, String json) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url + path).openConnection(Proxy.NO_PROXY);
        try {
            connection.setConnectTimeout(2000);
            connection.setReadTimeout(4000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);
            try (OutputStream out = connection.getOutputStream()) { out.write(json.getBytes(StandardCharsets.UTF_8)); }
            int status = connection.getResponseCode();
            if (status != 200) return new PlayerRecognition.Answer(status, "");
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] part = new byte[8192];
                for (int read; (read = in.read(part)) >= 0; ) {
                    body.write(part, 0, read);
                    if (body.size() > MAX_BYTES) throw new IOException("Larger than " + MAX_BYTES + " bytes");
                }
                return new PlayerRecognition.Answer(status, new String(body.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    /** Keeps the rank of each player, which decides the color of the leaf. */
    @Override public void answered(String json) {
        Object root = MiniJson.parse(json);
        Object players = root instanceof Map ? ((Map<?, ?>) root).get("players") : null;
        if (!(players instanceof Map)) return;
        Map<String, MaplePlatformState.VerifiedPlayerProfile> profiles = new HashMap<String, MaplePlatformState.VerifiedPlayerProfile>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) players).entrySet()) {
            UUID player = PlayerRecognition.uuid(String.valueOf(entry.getKey()));
            if (player == null || !(entry.getValue() instanceof Map)) continue;
            Map<?, ?> one = (Map<?, ?>) entry.getValue();
            boolean plus = Boolean.TRUE.equals(one.get("maplePlusActive"));
            Object role = one.get("role");
            MapleRank rank = MapleRank.fromWire(role instanceof String ? (String) role : null, plus, true);
            profiles.put(player.toString().replace("-", ""), new MaplePlatformState.VerifiedPlayerProfile(player.toString(), null, true, plus, null, rank, null,
                Collections.<MapleBadge>emptyList(), Collections.<MaplePlatformState.Cosmetic>emptyList()));
        }
        MaplePlatformState.putVerifiedPlayers(profiles);
    }

    @Override public void refused() { MaplePlatformState.clear(); }
}
