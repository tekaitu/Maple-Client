import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Packs a list of IPv4 ranges and their countries into the table that the server list looks countries up in. Needs only a JDK:
 * {@code java tools/CountryTable.java ranges.csv} from {@code fabric-mod}.
 *
 * <p>Each line is {@code first address,last address,country}, as in "IP to Country Lite" of db-ip.com. IPv6 lines are skipped.
 * {@code dev.mapleclient.core.server.CountryTable} reads the result and describes its format.
 */
public final class CountryTable {
    private static final long END = 1L << 32;

    private CountryTable() { }

    public static void main(String[] args) throws IOException {
        TreeMap<Long, Object[]> ranges = new TreeMap<>();
        try (BufferedReader in = Files.newBufferedReader(Path.of(args[0]), StandardCharsets.US_ASCII)) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] part = line.replace("\"", "").split(",");
                if (part.length < 3 || part[0].indexOf(':') >= 0) continue;
                ranges.put(address(part[0]), new Object[] {address(part[1]), part[2].matches("[A-Z]{2}") ? part[2] : ""});
            }
        }
        List<long[]> starts = new ArrayList<>();
        TreeMap<String, Integer> codes = new TreeMap<>();
        for (Object[] range : ranges.values()) codes.put((String) range[1], 0);
        codes.remove("ZZ");
        codes.put("", 0);
        int number = 0;
        for (Map.Entry<String, Integer> code : codes.entrySet()) code.setValue(number++);
        if (number > 256) throw new IOException("Too many countries: " + number);

        long next = 0;
        for (Map.Entry<Long, Object[]> range : ranges.entrySet()) {
            if (range.getKey() < next) throw new IOException("Ranges overlap at " + range.getKey());
            if (range.getKey() > next) add(starts, next, 0);
            add(starts, range.getKey(), codes.getOrDefault((String) range.getValue()[1], 0));
            next = (Long) range.getValue()[0] + 1;
        }
        if (next < END) add(starts, next, 0);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(number - 1);
        for (String code : codes.keySet()) if (!code.isEmpty()) out.write(code.getBytes(StandardCharsets.US_ASCII));
        long last = 0;
        for (long[] start : starts) {
            long step = start[0] - last;
            last = start[0];
            for (; step > 127; step >>>= 7) out.write((int) (step & 127 | 128));
            out.write((int) step);
            out.write((int) start[1]);
        }
        Path target = Path.of("src/main/resources/assets/maple_core/geo/countries.bin");
        Files.createDirectories(target.getParent());
        Files.write(target, out.toByteArray());
        System.out.println(starts.size() + " ranges, " + (number - 1) + " countries, " + out.size() + " bytes");
    }

    private static void add(List<long[]> starts, long start, long code) {
        if (starts.isEmpty() || starts.get(starts.size() - 1)[1] != code) starts.add(new long[] {start, code});
    }

    private static long address(String text) {
        long value = 0;
        for (String part : text.trim().split("\\.")) value = value << 8 | Integer.parseInt(part);
        return value;
    }
}
