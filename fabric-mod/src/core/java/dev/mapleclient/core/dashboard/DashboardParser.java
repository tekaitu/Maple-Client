package dev.mapleclient.core.dashboard;

import dev.mapleclient.core.cosmetics.MiniJson;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the dashboard document of Maple's website and trusts nothing in it: unknown fields are ignored, every text has a greatest
 * length, addresses of pages must be https, addresses of servers must look like host[:port], lists have a greatest size, and one bad
 * entry is left out without losing the rest.
 */
public final class DashboardParser {
    public static final int MAX_BYTES = 128 * 1024;
    static final int MAX_PARTNERS = 12, MAX_PROMOS = 4, MAX_NEWS = 8;
    private static final int MAX_URL = 300;
    private static final Pattern HOST = Pattern.compile("^(?=.{1,253}(?::\\d{1,5})?$)[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*(:\\d{1,5})?$");
    private static final Pattern ID = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,39}$");
    private static final Pattern COLOR = Pattern.compile("^#?([0-9a-fA-F]{6})$");

    private DashboardParser() { }

    /** One entry of a list; null when it makes no sense. */
    private interface Entry<T> {
        T read(Map<?, ?> from, String id);
    }

    /** @throws IllegalArgumentException when the document can't be used at all: not JSON, another schema, or too large. */
    public static DashboardConfig parse(String json) {
        if (json == null || json.length() > MAX_BYTES) throw new IllegalArgumentException("The dashboard document is missing or too large");
        Object document = MiniJson.parse(json);
        if (!(document instanceof Map)) throw new IllegalArgumentException("The dashboard document is not an object");
        Map<?, ?> root = (Map<?, ?>) document;
        int schema = whole(root, "schema", -1);
        if (schema != DashboardConfig.SCHEMA) throw new IllegalArgumentException("Unsupported dashboard schema " + schema);

        Object store = root.get("store");
        return new DashboardConfig(whole(root, "revision", 0), store(store instanceof Map ? (Map<?, ?>) store : Collections.emptyMap()),
            list(root, "partners", MAX_PARTNERS, new Entry<DashboardConfig.Partner>() {
                @Override public DashboardConfig.Partner read(Map<?, ?> o, String id) {
                    String name = text(o, "name", 32), address = raw(o, "address", 260).trim();
                    return name.isEmpty() || !validAddress(address) ? null
                        : new DashboardConfig.Partner(id, name, address, text(o, "tagline", 80), color(o, "color", 0x286FE8), https(raw(o, "iconUrl", MAX_URL)), order(o));
                }
            }, new Comparator<DashboardConfig.Partner>() {
                @Override public int compare(DashboardConfig.Partner a, DashboardConfig.Partner b) { return Integer.compare(a.order(), b.order()); }
            }),
            list(root, "news", MAX_NEWS, new Entry<DashboardConfig.News>() {
                @Override public DashboardConfig.News read(Map<?, ?> o, String id) {
                    String title = text(o, "title", 80);
                    return title.isEmpty() ? null : new DashboardConfig.News(id, title, text(o, "body", 300), https(raw(o, "url", MAX_URL)), order(o));
                }
            }, new Comparator<DashboardConfig.News>() {
                @Override public int compare(DashboardConfig.News a, DashboardConfig.News b) { return Integer.compare(a.order(), b.order()); }
            }),
            list(root, "storePromos", MAX_PROMOS, new Entry<DashboardConfig.StorePromo>() {
                @Override public DashboardConfig.StorePromo read(Map<?, ?> o, String id) {
                    String text = text(o, "text", 80);
                    return text.isEmpty() ? null : new DashboardConfig.StorePromo(id, text, order(o));
                }
            }, new Comparator<DashboardConfig.StorePromo>() {
                @Override public int compare(DashboardConfig.StorePromo a, DashboardConfig.StorePromo b) { return Integer.compare(a.order(), b.order()); }
            }));
    }

    private static DashboardConfig.Store store(Map<?, ?> o) {
        String label = text(o, "label", 24), url = https(raw(o, "url", MAX_URL));
        return new DashboardConfig.Store(label.isEmpty() ? "STORE" : label, url, !Boolean.FALSE.equals(o.get("enabled")) && !url.isEmpty());
    }

    private static <T> List<T> list(Map<?, ?> root, String key, int most, Entry<T> entry, Comparator<T> order) {
        List<T> found = new ArrayList<T>();
        Object entries = root.get(key);
        if (!(entries instanceof List)) return Collections.emptyList();
        Set<String> seen = new HashSet<String>();
        for (Object each : (List<?>) entries) {
            if (found.size() == most) break;
            if (!(each instanceof Map)) continue;
            String id = raw((Map<?, ?>) each, "id", 40).toLowerCase(Locale.ROOT);
            T read = ID.matcher(id).matches() && !seen.contains(id) ? entry.read((Map<?, ?>) each, id) : null;
            if (read == null) continue;
            seen.add(id);
            found.add(read);
        }
        Collections.sort(found, order);
        return Collections.unmodifiableList(found);
    }

    static boolean validAddress(String address) {
        if (address == null || !HOST.matcher(address).matches()) return false;
        int colon = address.lastIndexOf(':');
        if (colon < 0) return true;
        int port = Integer.parseInt(address.substring(colon + 1));
        return port >= 1 && port <= 65535;
    }

    /** The address when it is https with a host and without a password, otherwise empty. */
    static String https(String value) {
        if (value == null) return "";
        try {
            URI uri = URI.create(value.trim());
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null ? uri.toString() : "";
        } catch (IllegalArgumentException bad) {
            return "";
        }
    }

    private static String raw(Map<?, ?> o, String key, int most) {
        Object value = o.get(key);
        if (!(value instanceof String)) return "";
        String text = (String) value;
        return text.length() > most ? text.substring(0, most) : text;
    }

    /** Without control characters and Minecraft's formatting, so that text from outside can't change how it looks. */
    private static String text(Map<?, ?> o, String key, int most) {
        String value = raw(o, key, most);
        StringBuilder clean = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\n' || c == '\t') clean.append(' ');
            else if (c >= 32 && c != 127 && c != '\u00a7') clean.append(c);
        }
        return clean.toString().trim();
    }

    private static int color(Map<?, ?> o, String key, int otherwise) {
        Matcher m = COLOR.matcher(raw(o, key, 7));
        return m.matches() ? Integer.parseInt(m.group(1), 16) : otherwise;
    }

    private static int order(Map<?, ?> o) { return whole(o, "order", 100); }

    private static int whole(Map<?, ?> o, String key, int otherwise) {
        Object value = o.get(key);
        return value instanceof Double ? ((Double) value).intValue() : otherwise;
    }
}
