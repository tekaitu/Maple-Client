package dev.mapleclient.core.identity;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PlayerRecognitionTest {
    private static UUID player(int n) { return new UUID((long) n << 32 | 0x4000, 0x8000000000000000L | n); }

    /** Runs what is due when the test moves the time on, in the test's own thread. */
    private static final class Time extends ScheduledThreadPoolExecutor implements PlayerRecognition.Clock {
        private record Job(long at, long every, Runnable work) { }
        private final List<Job> jobs = new ArrayList<>();
        long now = 1_000_000;
        Time() { super(0); }
        @Override public long millis() { return now; }
        @Override public ScheduledFuture<?> schedule(Runnable work, long delay, TimeUnit unit) { jobs.add(new Job(now + unit.toMillis(delay), 0, work)); return null; }
        @Override public ScheduledFuture<?> scheduleWithFixedDelay(Runnable work, long first, long every, TimeUnit unit) { jobs.add(new Job(now + unit.toMillis(first), unit.toMillis(every), work)); return null; }
        void pass(long millis) {
            long end = now + millis;
            while (true) {
                Job next = jobs.stream().filter(job -> job.at <= end).min(java.util.Comparator.comparingLong(Job::at)).orElse(null);
                if (next == null) break;
                jobs.remove(next);
                now = Math.max(now, next.at);
                next.work.run();
                if (next.every > 0) jobs.add(new Job(now + next.every, next.every, next.work));
            }
            now = end;
        }
    }

    private final Time time = new Time();
    private final Set<UUID> inGame = new HashSet<>();
    private final List<String> requests = new ArrayList<>();
    private int status = 200;
    private boolean websiteDown;
    private boolean refused;
    private final PlayerRecognition players = new PlayerRecognition((path, json) -> {
        requests.add(path + " " + json);
        if (status == 0) throw new IOException("no launcher");
        String active = websiteDown ? "null" : inGame.stream().filter(p -> json.contains(p.toString())).map(p -> '"' + p.toString().replace("-", "") + '"').collect(Collectors.joining(",", "[", "]"));
        return new PlayerRecognition.Answer(status, "{\"verifiedUuids\":[\"" + player(99).toString() + "\"],\"activeUuids\":" + active + ",\"players\":{}}");
    }, time, new PlayerRecognition.Observer() {
        @Override public void answered(String json) { throw new IllegalStateException("a listener that fails changes nothing"); }
        @Override public void refused() { refused = true; }
    }, time);

    @AfterEach void reset() { MapleIdentity.setProvider(null); MaplePlatformState.clear(); time.shutdownNow(); }

    private boolean seen(int n) { return players.isVerified(player(n)); }

    /** The player stays in view: asked for in every tick. */
    private void watch(int n, long millis) {
        for (long at = 0; at < millis; at += 50) { seen(n); time.pass(50); }
    }

    @Test void onlyPlayersWhoAreInGameNowAreRecognized() {
        inGame.add(player(1));
        assertFalse(seen(1), "nobody before the answer");
        assertFalse(seen(99));
        time.pass(200);
        assertTrue(seen(1));
        assertFalse(seen(99), "known to Maple is not enough");
        assertFalse(players.isVerified(null));
        assertFalse(players.isVerified(UUID.nameUUIDFromBytes("OfflinePlayer:x".getBytes(StandardCharsets.UTF_8))));
        assertEquals(1, requests.size());
    }

    @Test void aFullServerNeedsFewRequestsAndTheRenderThreadNone() {
        for (int frame = 0; frame < 60; frame++) for (int n = 0; n < 230; n++) seen(n);
        assertEquals(0, requests.size(), "asking only looks into memory");
        time.pass(200);
        assertEquals(5, requests.size(), "230 players in batches of 50");
        assertTrue(requests.stream().allMatch(r -> r.split("-4000-").length - 1 <= PlayerRecognition.BATCH));
        for (int n = 0; n < 230; n++) assertTrue(requests.toString().contains(player(n).toString()));
        for (int frame = 0; frame < 60; frame++) for (int n = 0; n < 230; n++) seen(n);
        time.pass(20_000);
        assertEquals(5, requests.size(), "answers are kept");

        long started = System.nanoTime();
        for (int i = 0; i < 1_000_000; i++) seen(i % 230);
        long each = (System.nanoTime() - started) / 1_000_000;
        System.out.println("A name in a frame costs " + each + " ns");
        assertTrue(each < 5_000, each + " ns");
    }

    @Test void aPlayerWhoLeavesLosesTheLeafAndOneWhoComesBackGetsItAgain() {
        inGame.add(player(1));
        seen(1);
        time.pass(200);
        watch(1, 120_000);
        assertTrue(seen(1), "stays while in game");
        inGame.clear();
        watch(1, PlayerRecognition.REFRESH + 1_000);
        assertFalse(seen(1));
        inGame.add(player(1));
        watch(1, PlayerRecognition.REFRESH_OTHERS + 1_000);
        assertTrue(seen(1));
    }

    @Test void anOldAnswerIsNotShownWhenSomeoneComesBackIntoView() {
        inGame.add(player(1));
        seen(1);
        time.pass(200);
        assertTrue(seen(1));
        inGame.clear();
        time.pass(PlayerRecognition.KEEP);
        assertFalse(seen(1), "not even for one frame");
    }

    @Test void anOutageKeepsTheLeafForAShortWhileOnlyAndAsksLessAndLess() {
        inGame.add(player(1));
        seen(1);
        time.pass(200);
        status = 0;
        watch(1, 60_000);
        assertTrue(seen(1), "a hiccup does not blink");
        watch(1, 40_000);
        assertFalse(seen(1), "but nothing stale stays");
        int before = requests.size();
        watch(1, 3_600_000);
        assertTrue(requests.size() - before <= 14, (requests.size() - before) + " requests in an hour without an answer");
        status = 200;
        watch(1, PlayerRecognition.LONGEST_PAUSE + 1_000);
        assertTrue(seen(1), "recovers by itself");
    }

    @Test void theWebsiteBeingDownIsNotAnAnswer() {
        inGame.add(player(1));
        seen(1);
        time.pass(200);
        websiteDown = true;
        watch(1, 60_000);
        assertTrue(seen(1));
        watch(1, 40_000);
        assertFalse(seen(1));
    }

    @Test void signingOutForgetsEveryoneAtOnce() {
        inGame.add(player(1));
        seen(1);
        time.pass(200);
        status = 401;
        watch(1, PlayerRecognition.REFRESH + 1_000);
        assertTrue(refused);
        assertFalse(seen(1));
    }

    @Test void presenceFollowsThePrivacySetting() {
        AtomicBoolean visible = new AtomicBoolean(false);
        players.announce(visible::get);
        time.pass(600_000);
        assertEquals(List.of(), requests, "a hidden player is never mentioned");
        visible.set(true);
        time.pass(5_000);
        assertEquals(List.of("/v1/presence {\"visible\":true}"), requests);
        time.pass(60_000);
        assertEquals(4, requests.size(), "every 20 seconds");
        requests.clear();
        status = 503;
        visible.set(false);
        time.pass(10_000);
        status = 200;
        time.pass(60_000);
        assertEquals(3, requests.size(), "hides within 5 seconds, repeats it until it worked, and is silent after that");
        assertTrue(requests.stream().allMatch(r -> r.equals("/v1/presence {\"visible\":false}")));
    }

    @Test void theLauncherIsAskedOverItsLocalAddress() throws Exception {
        List<String> got = new CopyOnWriteArrayList<>();
        HttpServer launcher = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        launcher.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            got.add(exchange.getRequestURI() + " " + exchange.getRequestHeaders().getFirst("Authorization") + " " + body);
            byte[] answer = ("{\"activeUuids\":[\"" + player(1) + "\"],\"players\":{\"" + player(1).toString().replace("-", "") + "\":{\"role\":\"developer\",\"maplePlusActive\":false}}}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        launcher.start();
        String url = "http://127.0.0.1:" + launcher.getAddress().getPort();
        assertNull(LauncherRecognition.start(null, "secret", () -> true));
        assertNull(LauncherRecognition.start("http://elsewhere.example", "secret", () -> true));
        ScheduledExecutorService thread = LauncherRecognition.start(url, "secret", () -> true);
        try {
            await(() -> MapleIdentity.isVerified(player(1)));
            assertEquals(MapleRank.DEVELOPMENT, MaplePlatformState.rankFor(player(1)));
            await(() -> got.contains("/v1/presence Bearer secret {\"visible\":true}"));
            assertTrue(got.contains("/v1/verified-players Bearer secret {\"uuids\":[\"" + player(1) + "\"]}"));
        } finally {
            thread.shutdownNow();
            launcher.stop(0);
        }
    }

    private static void await(Callable<Boolean> done) throws Exception {
        for (long end = System.nanoTime() + 5_000_000_000L; !done.call(); Thread.sleep(20)) assertTrue(System.nanoTime() < end, "too slow");
    }
}
