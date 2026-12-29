package dev.mapleclient.core.identity;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Authorized Maple platform roles, partner badges, and entitlement/catalog badges normalized
 * from backend snapshots.
 *
 * <p>Fail-closed rule: unknown strings and local config values never map to a badge.
 * Pure Java 8 compatible.
 */
public final class MapleBadge {
    public enum Category {
        ROLE,
        PARTNER,
        SUBSCRIPTION,
        PURCHASABLE,
        EARNED,
        EVENT,
        SPECIAL,
        CREATOR,
        COMMUNITY
    }

    public enum Color {
        RED(0xFFEF4444),
        BLUE(0xFF3B82F6),
        GREEN(0xFF22C55E),
        PURPLE(0xFFA855F7),
        PARTNER(0xFFF59E0B),
        ORANGE(0xFFE25303),
        YELLOW(0xFFE3DF74),
        CYAN(0xFF73E6CF),
        PINK(0xFFFF74DC);

        private final int argb;

        Color(int argb) {
            this.argb = argb;
        }

        public int argb() {
            return argb;
        }
    }

    private final String id;
    private final String label;
    private final Category category;
    private final Color color;
    private final int priority;
    private final String iconUrl;
    private final String partnerId;

    private MapleBadge(
        String id,
        String label,
        Category category,
        Color color,
        int priority,
        String iconUrl,
        String partnerId
    ) {
        this.id = id;
        this.label = label;
        this.category = category;
        this.color = color;
        this.priority = priority;
        this.iconUrl = iconUrl;
        this.partnerId = partnerId;
    }

    public String id() { return id; }
    public String label() { return label; }
    public Category category() { return category; }
    public Color color() { return color; }
    public int priority() { return priority; }
    public String iconUrl() { return iconUrl; }
    public String partnerId() { return partnerId; }

    /**
     * Rank and +Maple entries govern the pre-name Maple leaf only and must not be
     * rendered as an additional post-name badge slot.
     */
    public boolean isRankOnly() {
        return category == Category.ROLE || category == Category.SUBSCRIPTION;
    }

    public static MapleBadge fromId(String raw) {
        if (raw == null) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        switch (norm) {
            case "owner":
                return new MapleBadge("owner", "Owner", Category.ROLE, Color.RED, 10, null, null);
            case "manager":
                return new MapleBadge("manager", "Manager", Category.ROLE, Color.RED, 20, null, null);
            case "admin":
            case "administrator":
            case "administration":
                return new MapleBadge("admin", "Admin", Category.ROLE, Color.RED, 30, null, null);
            case "head":
                return new MapleBadge("head", "Head", Category.ROLE, Color.YELLOW, 35, null, null);
            case "developer":
            case "dev":
                return new MapleBadge("developer", "Developer", Category.ROLE, Color.BLUE, 40, null, null);
            case "development":
            case "developement":
                return new MapleBadge("development", "Development", Category.ROLE, Color.BLUE, 42, null, null);
            case "moderation":
            case "moderator":
            case "mod":
                return new MapleBadge("moderation", "Moderation", Category.ROLE, Color.CYAN, 45, null, null);
            case "production":
                return new MapleBadge("production", "Production", Category.ROLE, Color.GREEN, 48, null, null);
            case "helper":
            case "support":
                return new MapleBadge("helper", "Helper", Category.ROLE, Color.GREEN, 49, null, null);
            case "maple_team":
            case "team":
            case "staff":
                return new MapleBadge("maple_team", "Maple Team", Category.ROLE, Color.GREEN, 50, null, null);
            case "creator_partner":
            case "creator":
                return new MapleBadge("creator_partner", "Creator Partner", Category.PARTNER, Color.PURPLE, 60, null, null);
            case "partner":
                return new MapleBadge("partner", "Partner", Category.PARTNER, Color.PURPLE, 65, null, null);
            case "server_partner":
                return new MapleBadge("server_partner", "Server Partner", Category.PARTNER, Color.PARTNER, 70, null, null);
            case "booster":
                return new MapleBadge("booster", "Booster", Category.EARNED, Color.PINK, 75, null, null);
            case "maple_plus":
            case "maple+":
            case "maple_+":
                return new MapleBadge("maple_plus", "Maple+", Category.SUBSCRIPTION, Color.ORANGE, 80, null, null);
            default:
                return null;
        }
    }

    public static MapleBadge fromDescriptor(
        String rawId,
        String rawLabel,
        String rawCategory,
        String rawColorToken,
        int priority,
        boolean equipped,
        String expiresAtIso
    ) {
        return fromDescriptorAt(
            rawId, rawLabel, rawCategory, rawColorToken, priority, equipped, expiresAtIso,
            System.currentTimeMillis(), null, null
        );
    }

    public static MapleBadge fromDescriptor(
        String rawId,
        String rawLabel,
        String rawCategory,
        String rawColorToken,
        int priority,
        boolean equipped,
        String expiresAtIso,
        String rawIconUrl,
        String rawPartnerId
    ) {
        return fromDescriptorAt(
            rawId, rawLabel, rawCategory, rawColorToken, priority, equipped, expiresAtIso,
            System.currentTimeMillis(), rawIconUrl, rawPartnerId
        );
    }

    public static MapleBadge fromDescriptorAt(
        String rawId,
        String rawLabel,
        String rawCategory,
        String rawColorToken,
        int priority,
        boolean equipped,
        String expiresAtIso,
        long nowEpochMillis
    ) {
        return fromDescriptorAt(
            rawId, rawLabel, rawCategory, rawColorToken, priority, equipped, expiresAtIso,
            nowEpochMillis, null, null
        );
    }

    public static MapleBadge fromDescriptorAt(
        String rawId,
        String rawLabel,
        String rawCategory,
        String rawColorToken,
        int priority,
        boolean equipped,
        String expiresAtIso,
        long nowEpochMillis,
        String rawIconUrl,
        String rawPartnerId
    ) {
        if (!equipped || rawId == null || rawId.trim().isEmpty()) {
            return null;
        }
        if (expiresAtIso != null && !expiresAtIso.trim().isEmpty()) {
            try {
                long expiresMs = Instant.parse(expiresAtIso.trim()).toEpochMilli();
                if (expiresMs <= nowEpochMillis) {
                    return null;
                }
            } catch (RuntimeException e) {
                return null;
            }
        }

        String safeIconUrl = sanitizeIconUrl(rawIconUrl);
        String safePartnerId = trimToNull(rawPartnerId);

        MapleBadge canonical = fromId(rawId);
        if (canonical != null) {
            String label = rawLabel != null && !rawLabel.trim().isEmpty() ? rawLabel.trim() : canonical.label;
            int resolvedPriority = priority > 0 ? priority : canonical.priority;
            return new MapleBadge(
                canonical.id, label, canonical.category, canonical.color, resolvedPriority, safeIconUrl, safePartnerId
            );
        }

        String cat = rawCategory == null ? "" : rawCategory.trim().toLowerCase(Locale.ROOT);
        Category parsedCategory;
        if ("purchasable".equals(cat)) {
            parsedCategory = Category.PURCHASABLE;
        } else if ("earned".equals(cat) || "badge".equals(cat)) {
            parsedCategory = Category.EARNED;
        } else if ("event".equals(cat)) {
            parsedCategory = Category.EVENT;
        } else if ("special".equals(cat)) {
            parsedCategory = Category.SPECIAL;
        } else if ("creator".equals(cat)) {
            parsedCategory = Category.CREATOR;
        } else if ("community".equals(cat)) {
            parsedCategory = Category.COMMUNITY;
        } else if ("subscription".equals(cat)) {
            parsedCategory = Category.SUBSCRIPTION;
        } else if ("partner".equals(cat) && safePartnerId != null) {
            parsedCategory = Category.PARTNER;
        } else {
            // Never accept non-allowlisted role or unanchored partner badges from descriptors.
            return null;
        }

        String normId = rawId.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        String label = rawLabel != null && !rawLabel.trim().isEmpty() ? rawLabel.trim() : normId;
        int resolvedPriority = priority > 0 ? priority : 100;
        return new MapleBadge(
            normId, label, parsedCategory, colorFromToken(rawColorToken), resolvedPriority, safeIconUrl, safePartnerId
        );
    }

    private static Color colorFromToken(String token) {
        if (token == null) return Color.ORANGE;
        switch (token.trim().toLowerCase(Locale.ROOT)) {
            case "red":
                return Color.RED;
            case "blue":
                return Color.BLUE;
            case "green":
                return Color.GREEN;
            case "purple":
                return Color.PURPLE;
            case "yellow":
            case "gold":
                return Color.YELLOW;
            case "cyan":
            case "aqua":
            case "teal":
                return Color.CYAN;
            case "pink":
            case "rose":
            case "magenta":
                return Color.PINK;
            case "amber":
            case "partner":
                return Color.PARTNER;
            default:
                return Color.ORANGE;
        }
    }

    public static List<MapleBadge> normalizeAll(String role, List<String> rawBadges) {
        return normalizeAllBadges(Collections.<MapleBadge>emptyList(), role, rawBadges);
    }

    public static List<MapleBadge> normalizeAllBadges(
        List<MapleBadge> descriptorBadges,
        String role,
        List<String> rawBadges
    ) {
        Map<String, MapleBadge> unique = new LinkedHashMap<String, MapleBadge>();
        if (descriptorBadges != null) {
            for (MapleBadge badge : descriptorBadges) {
                if (badge != null && !unique.containsKey(badge.id())) {
                    unique.put(badge.id(), badge);
                }
            }
        }
        MapleBadge roleBadge = fromId(role);
        if (roleBadge != null && !unique.containsKey(roleBadge.id())) {
            unique.put(roleBadge.id(), roleBadge);
        }
        if (rawBadges != null) {
            for (String raw : rawBadges) {
                MapleBadge parsed = fromId(raw);
                if (parsed != null && !unique.containsKey(parsed.id())) {
                    unique.put(parsed.id(), parsed);
                }
            }
        }
        List<MapleBadge> sorted = new ArrayList<MapleBadge>(unique.values());
        Collections.sort(sorted, new Comparator<MapleBadge>() {
            @Override
            public int compare(MapleBadge a, MapleBadge b) {
                int p = Integer.compare(a.priority(), b.priority());
                return p != 0 ? p : a.label().compareToIgnoreCase(b.label());
            }
        });
        return Collections.unmodifiableList(sorted);
    }

    private static String trimToNull(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String sanitizeIconUrl(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) return null;
        try {
            URI uri = new URI(trimmed);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return null;
            if (uri.getHost() == null || uri.getHost().trim().isEmpty()) return null;
            return trimmed;
        } catch (URISyntaxException e) {
            return null;
        }
    }
}
