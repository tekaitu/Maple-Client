package dev.mapleclient.core.identity;

import dev.mapleclient.core.cosmetics.MiniJson;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Finds out which of the players around this one are in game with Maple Client now, on whatever server either of them plays, and
 * lets them find this player. Shared by all Minecraft versions.
 *
 * <p>The answers come from the Maple website through the launcher. {@link #isVerified} is asked for every name in every frame: it
 * only looks into memory. A name that is not known yet is collected with the others of the moment and looked up in the background,
 * up to {@value #BATCH} in one request. An answer is asked for again while the player stays in view, and it stops counting
 * {@value #KEEP} ms after it was given, whatever happens to the website.
 */
public final class PlayerRecognition implements VerifiedPlayers {
    static final int BATCH = 50;
    /** How long a player keeps the leaf when no newer answer can be had. */
    static final long KEEP = 90_000L;
    static final long REFRESH = 45_000L, REFRESH_OTHERS = 30_000L, WAITING = 15_000L;
    static final long FIRST_PAUSE = 10_000L, LONGEST_PAUSE = 300_000L;
    static final long COLLECT = 150L, PRESENCE_CHECK = 5_000L, PRESENCE_REPORT = 20_000L;
    private static final int MOST_PLAYERS = 2048;

    /** The launcher's local address. Called on a background thread only. */
    public interface Bridge {
        Answer post(String path, String json) throws IOException;
    }

    public static final class Answer {
        public final int status;
        public final String body;
        public Answer(int status, String body) { this.status = status; this.body = body; }
    }

    /** Called on a background thread. */
    public interface Observer {
        /** A lookup was answered; the text also describes the ranks and cosmetics of the players. */
        void answered(String json);
        /** The launcher does not accept this game any more. */
        void refused();
    }

    /** Whether the player lets others see that they use Maple. */
    public interface Visibility {
        boolean visible();
    }

    interface Clock {
        long millis();
    }

    /** What is known about a player. Never changes, so the render thread can read it without a lock. */
    private static final class Known {
        final long activeUntil, askAgain;
        Known(long activeUntil, long askAgain) { this.activeUntil = activeUntil; this.askAgain = askAgain; }
    }

    private final Bridge bridge;
    private final ScheduledExecutorService thread;
    private final Observer observer;
    private final Clock clock;
    private final ConcurrentHashMap<UUID, Known> known = new ConcurrentHashMap<UUID, Known>();
    private final LinkedHashSet<UUID> waiting = new LinkedHashSet<UUID>();
    private boolean flushing;
    private volatile long pausedUntil;
    private int failures;
    private volatile Visibility visibility;
    private boolean reported;
    private long reportedAt;

    /** @param thread one thread; also runs the requests, so it must not be the game's */
    public PlayerRecognition(Bridge bridge, ScheduledExecutorService thread, Observer observer) {
        this(bridge, thread, observer, new Clock() {
            @Override public long millis() { return System.nanoTime() / 1_000_000L; }
        });
    }

    PlayerRecognition(Bridge bridge, ScheduledExecutorService thread, Observer observer, Clock clock) {
        this.bridge = bridge;
        this.thread = thread;
        this.observer = observer;
        this.clock = clock;
        this.pausedUntil = clock.millis();
    }

    // ---- Recognizing others --------------------------------------------------------------------------------------------------

    @Override public boolean isVerified(UUID player) {
        // Version 2 is what servers give to their own characters.
        if (player == null || player.version() == 2 || player.version() == 3) return false;
        Known now = known.get(player);
        long time = clock.millis();
        if (now == null || time >= now.askAgain) ask(player, now, time);
        return now != null && time < now.activeUntil;
    }

    private void ask(UUID player, Known before, long time) {
        long activeUntil = before == null ? time : before.activeUntil;
        if (time < pausedUntil) {
            known.put(player, new Known(activeUntil, pausedUntil));
            return;
        }
        known.put(player, new Known(activeUntil, time + WAITING));
        synchronized (waiting) {
            waiting.add(player);
            if (flushing) return;
            flushing = true;
        }
        later(COLLECT);
    }

    private void later(long delay) {
        try {
            thread.schedule(new Runnable() {
                @Override public void run() { flush(); }
            }, delay, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closing) {
            synchronized (waiting) { waiting.clear(); flushing = false; }
        }
    }

    private void flush() {
        List<UUID> batch = new ArrayList<UUID>(BATCH);
        synchronized (waiting) {
            for (Iterator<UUID> next = waiting.iterator(); next.hasNext() && batch.size() < BATCH; next.remove()) batch.add(next.next());
        }
        boolean answered = batch.isEmpty() || lookUp(batch);
        synchronized (waiting) {
            if (!answered) waiting.clear();
            flushing = !waiting.isEmpty();
            if (!flushing) return;
        }
        later(0);
    }

    /** False when nobody answered, and it is better to wait before the next request. */
    private boolean lookUp(List<UUID> batch) {
        StringBuilder json = new StringBuilder("{\"uuids\":[");
        for (UUID player : batch) json.append(json.charAt(json.length() - 1) == '[' ? "\"" : ",\"").append(player).append('"');
        Answer answer;
        Set<UUID> active;
        try {
            answer = bridge.post("/v1/verified-players", json.append("]}").toString());
            if (answer.status == 401 || answer.status == 403) {
                clear();
                failed();
                observer.refused();
                return false;
            }
            if (answer.status != 200) throw new IOException("HTTP " + answer.status);
            active = activeIn(answer.body);
        } catch (IOException | RuntimeException unavailable) {
            failed();
            return false;
        }
        failures = 0;
        long time = clock.millis();
        for (UUID player : batch) {
            if (active == null) { // the launcher answered, but could not ask the website
                Known before = known.get(player);
                known.put(player, new Known(before == null ? time : before.activeUntil, time + REFRESH_OTHERS));
            } else if (active.contains(player)) {
                known.put(player, new Known(time + KEEP, time + REFRESH));
            } else {
                known.put(player, new Known(time, time + REFRESH_OTHERS));
            }
        }
        if (known.size() > MOST_PLAYERS) {
            for (Iterator<Known> each = known.values().iterator(); each.hasNext(); ) {
                Known one = each.next();
                if (time >= one.askAgain && time >= one.activeUntil) each.remove();
            }
            if (known.size() > MOST_PLAYERS) known.clear();
        }
        try {
            observer.answered(answer.body);
        } catch (RuntimeException unreadable) {
            // Only the ranks and cosmetics are missing then.
        }
        return true;
    }

    private void failed() {
        pausedUntil = clock.millis() + Math.min(LONGEST_PAUSE, FIRST_PAUSE << Math.min(failures++, 5));
    }

    /** Null when the answer does not say who is in game. */
    static Set<UUID> activeIn(String json) {
        Object root = MiniJson.parse(json);
        Object list = root instanceof Map ? ((Map<?, ?>) root).get("activeUuids") : null;
        if (!(list instanceof List)) return null;
        Set<UUID> active = new HashSet<UUID>();
        for (Object each : (List<?>) list) {
            UUID player = each instanceof String ? uuid((String) each) : null;
            if (player != null) active.add(player);
        }
        return active;
    }

    /** With or without dashes; null for anything else. */
    static UUID uuid(String text) {
        String hex = text.replace("-", "");
        if (hex.length() != 32) return null;
        try {
            return UUID.fromString(hex.substring(0, 8) + '-' + hex.substring(8, 12) + '-' + hex.substring(12, 16) + '-' + hex.substring(16, 20) + '-' + hex.substring(20));
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }

    /** Forgets everyone at once, for example when the player signs out. */
    public void clear() {
        synchronized (waiting) { waiting.clear(); }
        known.clear();
    }

    // ---- Being recognized ----------------------------------------------------------------------------------------------------

    /**
     * Starts to tell the launcher whether the player may be seen. The launcher passes it on and ends it when the game closes. A
     * player who never allowed it is never mentioned to anyone.
     */
    public void announce(Visibility visible) {
        visibility = visible;
        try {
            thread.scheduleWithFixedDelay(new Runnable() {
                @Override public void run() { report(); }
            }, 0, PRESENCE_CHECK, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closing) {
            // The game is closing.
        }
    }

    private void report() {
        try {
            boolean visible = visibility.visible();
            long time = clock.millis();
            if (visible ? reported && time - reportedAt < PRESENCE_REPORT : !reported) return;
            // From here on the website may know, also when the answer gets lost.
            if (visible) { reported = true; reportedAt = time; }
            if (bridge.post("/v1/presence", "{\"visible\":" + visible + "}").status == 200 && !visible) reported = false;
        } catch (IOException | RuntimeException unavailable) {
            // Tried again at the next check.
        }
    }
}
