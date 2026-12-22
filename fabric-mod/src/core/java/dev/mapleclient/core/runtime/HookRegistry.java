package dev.mapleclient.core.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe circuit breaker and health registry for Maple runtime hooks.
 *
 * <p>Optional hooks that are skipped at transform time or throw unexpectedly at runtime are disabled
 * safely instead of crashing Minecraft or spamming logs every frame. User-saved module settings are never
 * erased when a hook degrades.
 */
public final class HookRegistry {
    public enum State {
        PENDING,
        APPLIED,
        SKIPPED_TRANSFORM,
        FAILED_RUNTIME,
        DISABLED
    }

    public static final class Status {
        private final HookId id;
        private final State state;
        private final String detail;
        private final long invocations;

        public Status(HookId id, State state, String detail, long invocations) {
            this.id = id;
            this.state = state;
            this.detail = detail;
            this.invocations = invocations;
        }

        public HookId id() { return id; }
        public State state() { return state; }
        public String detail() { return detail; }
        public long invocations() { return invocations; }

        public boolean healthy() {
            return state == State.PENDING || state == State.APPLIED;
        }
    }

    private static final class Entry {
        volatile State state = State.PENDING;
        volatile String detail = "";
        final AtomicLong invocations = new AtomicLong(0L);
        volatile boolean reported = false;
    }

    private static final Map<HookId, Entry> ENTRIES = new EnumMap<HookId, Entry>(HookId.class);

    static {
        for (HookId id : HookId.values()) {
            ENTRIES.put(id, new Entry());
        }
    }

    private HookRegistry() { }

    /** Marks a hook as having executed successfully. Safe to call on hot render paths. */
    public static void recordRan(HookId id) {
        if (id == null) return;
        Entry e = ENTRIES.get(id);
        if (e.state == State.PENDING) {
            e.state = State.APPLIED;
        }
        e.invocations.incrementAndGet();
    }

    /** Marks a hook as skipped during bytecode transform / mixin application. Returns true on first report. */
    public static boolean recordSkipped(HookId id, String reason) {
        if (id == null) return false;
        Entry e = ENTRIES.get(id);
        synchronized (e) {
            if (e.reported) return false;
            e.state = State.SKIPPED_TRANSFORM;
            e.detail = reason == null ? "target signature not matched" : reason;
            e.reported = true;
            return true;
        }
    }

    /**
     * Opens the circuit breaker for a hook that threw an unexpected exception at runtime.
     * Returns {@code true} only the first time so callers log the stack trace once.
     */
    public static boolean recordFailure(HookId id, Throwable error) {
        if (id == null) return false;
        Entry e = ENTRIES.get(id);
        synchronized (e) {
            if (e.reported) return false;
            e.state = State.FAILED_RUNTIME;
            String msg = error == null ? "unknown error" : (error.getClass().getSimpleName()
                + (error.getMessage() == null ? "" : ": " + error.getMessage()));
            e.detail = msg;
            e.reported = true;
            return true;
        }
    }

    /** Explicitly disables a hook (e.g. safe mode or user override). */
    public static void disable(HookId id, String reason) {
        if (id == null) return;
        Entry e = ENTRIES.get(id);
        e.state = State.DISABLED;
        e.detail = reason == null ? "disabled" : reason;
    }

    /** False once a hook has been skipped, tripped by a runtime error, or explicitly disabled. */
    public static boolean isAvailable(HookId id) {
        if (id == null) return false;
        State s = ENTRIES.get(id).state;
        return s == State.PENDING || s == State.APPLIED;
    }

    public static boolean hasRun(HookId id) {
        return id != null && ENTRIES.get(id).invocations.get() > 0L;
    }

    /** Returns false when any required hook for {@code moduleId} has degraded or been disabled. */
    public static boolean isModuleAvailable(String moduleId) {
        if (moduleId == null || moduleId.trim().isEmpty()) return true;
        for (HookId id : HookId.values()) {
            if (id.moduleIds().contains(moduleId) && !isAvailable(id)) {
                return false;
            }
        }
        return true;
    }

    public static Status status(HookId id) {
        Entry e = ENTRIES.get(id);
        return new Status(id, e.state, e.detail, e.invocations.get());
    }

    /** All world-expected hooks that still have zero invocations after entering a world. */
    public static List<HookId> missingExpectedInWorldHooks() {
        List<HookId> missing = new ArrayList<HookId>();
        for (HookId id : HookId.values()) {
            Entry e = ENTRIES.get(id);
            if (id.expectInWorld() && (e.invocations.get() == 0L || !isAvailable(id))) {
                missing.add(id);
            }
        }
        return missing;
    }

    public static List<Status> snapshot() {
        List<Status> out = new ArrayList<Status>(HookId.values().length);
        for (HookId id : HookId.values()) {
            out.add(status(id));
        }
        return Collections.unmodifiableList(out);
    }

    public static void resetForTest() {
        for (Entry e : ENTRIES.values()) {
            e.state = State.PENDING;
            e.detail = "";
            e.invocations.set(0L);
            e.reported = false;
        }
    }
}
