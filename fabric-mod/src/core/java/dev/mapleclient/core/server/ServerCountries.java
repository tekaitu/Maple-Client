package dev.mapleclient.core.server;

import dev.mapleclient.core.log.CoreLog;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * The country of each server in the list. {@link #of} never waits: the first question about a server starts a lookup on another thread, and
 * answers are kept in a file for a week. A server whose address can't be resolved, is private, or belongs to no country has none.
 */
final class ServerCountries {
    /** Turns an address into the machine the game would connect to. */
    interface Resolver { InetAddress resolve(ServerAddress address) throws Exception; }

    interface Clock { long millis(); }

    static final long KEEP = 7 * 24 * 60 * 60 * 1000L, TRY_AGAIN = 5 * 60 * 1000L;
    private static final int MAX_LINES = 300;

    private static final class Entry {
        volatile Country country;
        volatile long until;
        volatile boolean asking;
    }

    private static final class Saved {
        final String code;
        final long until;
        Saved(String code, long until) { this.code = code; this.until = until; }
    }

    private final Path file;
    private final Resolver resolver;
    private final Executor threads;
    private final Clock clock;
    private final Map<ServerAddress, Entry> entries = new ConcurrentHashMap<ServerAddress, Entry>();
    /** What the file holds; null until it was read. Guarded by this. */
    private Map<String, Saved> saved;

    ServerCountries(Path file, Resolver resolver, Executor threads, Clock clock) {
        this.file = file;
        this.resolver = resolver;
        this.threads = threads;
        this.clock = clock;
    }

    /** Null while it isn't known, and when there is none. */
    Country of(final ServerAddress address) {
        Entry entry = entries.get(address);
        if (entry == null) entries.put(address, entry = new Entry());
        if (!entry.asking && clock.millis() >= entry.until) {
            entry.asking = true;
            final Entry asked = entry;
            threads.execute(new Runnable() {
                @Override public void run() { ask(address, asked); }
            });
        }
        return entry.country;
    }

    private void ask(ServerAddress address, Entry entry) {
        long now = clock.millis();
        try {
            Saved known = saved(address);
            if (known != null) entry.country = Country.of(known.code);
            if (known != null && entry.country != null && known.until > now) {
                entry.until = known.until;
                return;
            }
            String code = CountryTable.find(resolver.resolve(address).getAddress());
            entry.country = Country.of(code);
            entry.until = now + KEEP;
            save(address, entry.country == null ? null : new Saved(code, entry.until));
        } catch (Exception | LinkageError unknown) {
            // Offline, or no such server. A country that is already shown stays, because the server did not move.
            entry.until = now + TRY_AGAIN;
        } finally {
            entry.asking = false;
        }
    }

    private synchronized Saved saved(ServerAddress address) {
        if (saved == null) {
            saved = new HashMap<String, Saved>();
            try {
                if (Files.isRegularFile(file)) for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String[] part = line.split(" ");
                    if (part.length != 3) continue;
                    try {
                        saved.put(part[0], new Saved(part[1], Math.min(Long.parseLong(part[2]), clock.millis() + KEEP)));
                    } catch (NumberFormatException damaged) {
                        // The country is looked up again.
                    }
                }
            } catch (IOException unreadable) {
                CoreLog.warn("Could not read the countries of servers; they are looked up again.", unreadable);
            }
        }
        return saved.get(address.toString());
    }

    private synchronized void save(ServerAddress address, Saved entry) {
        if (entry == null && saved.remove(address.toString()) == null) return;
        if (entry != null) saved.put(address.toString(), entry);
        List<String> lines = new ArrayList<String>();
        for (Map.Entry<String, Saved> line : saved.entrySet()) {
            boolean old = line.getValue().until < clock.millis() - KEEP;
            if (!old && lines.size() < MAX_LINES) lines.add(line.getKey() + " " + line.getValue().code + " " + line.getValue().until);
        }
        try {
            Files.createDirectories(file.getParent());
            Path next = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(next, lines, StandardCharsets.UTF_8);
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException unwritable) {
            CoreLog.warn("Could not save the countries of servers.", unwritable);
        }
    }
}
