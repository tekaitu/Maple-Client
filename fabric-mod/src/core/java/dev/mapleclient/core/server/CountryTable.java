package dev.mapleclient.core.server;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Says which country an IPv4 address belongs to, from a table inside the mod (IP to Country Lite by DB-IP, packed by
 * {@code tools/CountryTable.java}). No other service hears about the servers of a player. The table is read from the jar for each question
 * instead of being kept in memory, because answers are kept for days.
 *
 * <p>Format: the number of countries in one byte, their two-letter codes, then for each range the distance from the start of the range before
 * it (7 bits per byte, lowest first, the top bit set on all but the last) and the number of its country, 0 for none.
 */
final class CountryTable {
    private static final String RESOURCE = "/assets/maple_core/geo/countries.bin";

    private CountryTable() { }

    /** The two-letter code, or null for addresses that belong to no country, such as private ones, and for IPv6. */
    static String find(byte[] address) throws IOException {
        if (address.length != 4) return null;
        long wanted = 0;
        for (byte part : address) wanted = wanted << 8 | part & 0xFF;
        try (InputStream file = CountryTable.class.getResourceAsStream(RESOURCE)) {
            if (file == null) throw new IOException("The table of countries is missing");
            Reader in = new Reader(file);
            String[] codes = new String[in.next() + 1];
            for (int i = 1; i < codes.length; i++) codes[i] = "" + (char) in.next() + (char) in.next();
            long start = 0;
            int country = 0;
            while (true) {
                int first = in.read();
                if (first < 0) return codes[country];
                long step = first & 127;
                for (int shift = 7, part = first; part > 127; shift += 7) step |= (long) ((part = in.next()) & 127) << shift;
                start += step;
                if (start > wanted) return codes[country];
                country = in.next();
            }
        }
    }

    /** Reads byte by byte without the lock of Java's own buffered stream, which took most of the time. */
    private static final class Reader {
        private final InputStream file;
        private final byte[] part = new byte[1 << 14];
        private int at, end;

        Reader(InputStream file) { this.file = file; }

        /** -1 at the end of the file. */
        int read() throws IOException {
            if (at == end) {
                at = 0;
                end = file.read(part);
                if (end <= 0) {
                    end = 0;
                    return -1;
                }
            }
            return part[at++] & 0xFF;
        }

        int next() throws IOException {
            int value = read();
            if (value < 0) throw new EOFException("The table of countries is cut off");
            return value;
        }
    }
}
