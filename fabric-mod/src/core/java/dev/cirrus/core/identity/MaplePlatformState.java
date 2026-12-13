package dev.cirrus.core.identity;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative Maple platform session state and multiplayer verified-player profile cache
 * delivered by the launcher bridge.
 * Fail-closed: signed-out and expired entitlements grant zero privileges or cosmetics.
 */
public final class MaplePlatformState {
    private MaplePlatformState() { }

    public static String normalizeSha256Hex(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.length() != 64) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean hex = (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F');
            if (!hex) return null;
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    public static String sha256Hex(byte[] bytes) {
        if (bytes == null) return null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) {
                sb.append(String.format(Locale.ROOT, "%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static boolean verifyAssetSha256(byte[] bytes, String expectedSha256) {
        String expected = normalizeSha256Hex(expectedSha256);
        String actual = sha256Hex(bytes);
        if (expected == null || actual == null) return false;
        return MessageDigest.isEqual(
            actual.getBytes(StandardCharsets.US_ASCII),
            expected.getBytes(StandardCharsets.US_ASCII)
        );
    }

    public static String validateCosmeticAssetUrl(String raw) {
        return validateCosmeticAssetUrl(raw, Collections.<String>emptySet());
    }

    public static String validateCosmeticAssetUrl(String raw, Set<String> approvedCdnHosts) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 2048 || trimmed.contains("..")) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) return null;
        }
        final URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) return null;
        if (uri.getRawUserInfo() != null) return null;
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) return null;
        String lowerHost = host.trim().toLowerCase(Locale.ROOT);
        boolean trusted = "mapleclient.net".equals(lowerHost)
            || lowerHost.endsWith(".mapleclient.net");
        if (!trusted && approvedCdnHosts != null) {
            for (String allowed : approvedCdnHosts) {
                if (allowed != null && lowerHost.equals(allowed.trim().toLowerCase(Locale.ROOT))) {
                    trusted = true;
                    break;
                }
            }
        }
        return trusted ? trimmed : null;
    }

    public static final class Cosmetic {
        private final String id;
        private final String kind;
        private final String name;
        private final String textureUrl;
        private final String modelFormat;
        private final String assetVersion;
        private final String modelUrl;
        private final String modelSha256;
        private final String textureSha256;

        public Cosmetic(String id, String kind, String name, String textureUrl) {
            this(id, kind, name, textureUrl, null, null, null, null, null);
        }

        public Cosmetic(
            String id,
            String kind,
            String name,
            String textureUrl,
            String modelFormat,
            String assetVersion,
            String modelUrl,
            String modelSha256,
            String textureSha256
        ) {
            this.id = id;
            this.kind = kind;
            this.name = name;
            this.modelFormat = modelFormat != null && "bbmodel".equalsIgnoreCase(modelFormat.trim())
                ? "bbmodel"
                : null;
            this.assetVersion = assetVersion != null && !assetVersion.trim().isEmpty()
                ? assetVersion.trim()
                : null;

            String normModelSha = normalizeSha256Hex(modelSha256);
            boolean hadRawModelSha = modelSha256 != null && !modelSha256.trim().isEmpty();
            this.modelSha256 = normModelSha;
            this.modelUrl = (hadRawModelSha && normModelSha == null)
                ? null
                : validateCosmeticAssetUrl(modelUrl);

            String normTexSha = normalizeSha256Hex(textureSha256);
            boolean hadRawTexSha = textureSha256 != null && !textureSha256.trim().isEmpty();
            this.textureSha256 = normTexSha;
            this.textureUrl = (hadRawTexSha && normTexSha == null)
                ? null
                : validateCosmeticAssetUrl(textureUrl);
        }

        public String id() { return id; }
        public String kind() { return kind; }
        public String name() { return name; }
        public String textureUrl() { return textureUrl; }
        public String modelFormat() { return modelFormat; }
        public String assetVersion() { return assetVersion; }
        public String modelUrl() { return modelUrl; }
        public String modelSha256() { return modelSha256; }
        public String textureSha256() { return textureSha256; }

        public boolean matchesCategory(String categoryLabel) {
            if (categoryLabel == null || kind == null) return false;
            String k = kind.trim().toLowerCase(Locale.ROOT);
            String c = categoryLabel.trim().toLowerCase(Locale.ROOT);
            if ("capes".equals(c) || "cape".equals(c) || "cloaks".equals(c) || "cloak".equals(c)) {
                return "cape".equals(k) || "capes".equals(k) || "cloak".equals(k) || "cloaks".equals(k);
            }
            if ("wings".equals(c) || "wing".equals(c)) return "wings".equals(k) || "wing".equals(k);
            if ("hats".equals(c) || "hat".equals(c)) return "hat".equals(k) || "hats".equals(k);
            if ("pets".equals(c) || "pet".equals(c)) return "pet".equals(k) || "pets".equals(k);
            if ("emotes".equals(c) || "emote".equals(c)) return "emote".equals(k) || "emotes".equals(k);
            return c.equals(k);
        }
    }

    public static final class VerifiedPlayerProfile {
        private final String minecraftUuid;
        private final String username;
        private final boolean mapleVerified;
        private final boolean maplePlusActive;
        private final String maplePlusPlanId;
        private final List<MapleBadge> badges;
        private final List<Cosmetic> equippedCosmetics;

        public VerifiedPlayerProfile(
            String minecraftUuid,
            String username,
            boolean mapleVerified,
            boolean maplePlusActive,
            String maplePlusPlanId,
            List<MapleBadge> badges,
            List<Cosmetic> equippedCosmetics
        ) {
            this.minecraftUuid = minecraftUuid;
            this.username = username;
            this.mapleVerified = mapleVerified;
            this.maplePlusActive = mapleVerified && maplePlusActive;
            this.maplePlusPlanId = maplePlusPlanId;
            this.badges = mapleVerified && badges != null
                ? Collections.unmodifiableList(new ArrayList<MapleBadge>(badges))
                : Collections.<MapleBadge>emptyList();
            this.equippedCosmetics = mapleVerified && equippedCosmetics != null
                ? Collections.unmodifiableList(new ArrayList<Cosmetic>(equippedCosmetics))
                : Collections.<Cosmetic>emptyList();
        }

        public String minecraftUuid() { return minecraftUuid; }
        public String username() { return username; }
        public boolean mapleVerified() { return mapleVerified; }
        public boolean maplePlusActive() { return maplePlusActive; }
        public String maplePlusPlanId() { return maplePlusPlanId; }
        public List<MapleBadge> badges() { return badges; }
        public List<Cosmetic> equippedCosmetics() { return equippedCosmetics; }

        public MapleBadge primaryBadge() {
            return badges.isEmpty() ? null : badges.get(0);
        }
    }

    public static final class Snapshot {
        public static final Snapshot OFFLINE = new Snapshot(
            false, null, null, null, false, false, null, "none",
            Collections.<MapleBadge>emptyList(), Collections.<Cosmetic>emptyList()
        );

        private final boolean signedIn;
        private final String accountId;
        private final String username;
        private final String minecraftUuid;
        private final boolean verifiedPlayer;
        private final boolean maplePlus;
        private final String maplePlusExpiresAt;
        private final String badge;
        private final List<MapleBadge> badges;
        private final List<Cosmetic> cosmetics;
        private final Map<String, Boolean> features;
        private final String tokenScope;
        private final List<String> scopes;
        private final String syncedAtIso;

        public Snapshot(
            boolean signedIn,
            String accountId,
            String username,
            String minecraftUuid,
            boolean verifiedPlayer,
            boolean maplePlus,
            String maplePlusExpiresAt,
            String badge,
            List<MapleBadge> badges,
            List<Cosmetic> cosmetics
        ) {
            this(
                signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus,
                maplePlusExpiresAt, badge, badges, cosmetics,
                Collections.<String, Boolean>emptyMap(), null, Collections.<String>emptyList(), null
            );
        }

        public Snapshot(
            boolean signedIn,
            String accountId,
            String username,
            String minecraftUuid,
            boolean verifiedPlayer,
            boolean maplePlus,
            String maplePlusExpiresAt,
            String badge,
            List<MapleBadge> badges,
            List<Cosmetic> cosmetics,
            Map<String, Boolean> features,
            String tokenScope,
            List<String> scopes,
            String syncedAtIso
        ) {
            this.signedIn = signedIn;
            this.accountId = accountId;
            this.username = username;
            this.minecraftUuid = minecraftUuid;
            this.verifiedPlayer = signedIn && verifiedPlayer;
            this.maplePlus = signedIn && maplePlus;
            this.maplePlusExpiresAt = maplePlusExpiresAt;
            this.badge = badge == null || badge.trim().isEmpty() ? "none" : badge;
            this.badges = signedIn && badges != null
                ? Collections.unmodifiableList(new ArrayList<MapleBadge>(badges))
                : Collections.<MapleBadge>emptyList();
            this.cosmetics = signedIn && cosmetics != null
                ? Collections.unmodifiableList(new ArrayList<Cosmetic>(cosmetics))
                : Collections.<Cosmetic>emptyList();
            this.features = signedIn && features != null
                ? Collections.unmodifiableMap(new LinkedHashMap<String, Boolean>(features))
                : Collections.<String, Boolean>emptyMap();
            this.tokenScope = signedIn ? tokenScope : null;
            this.scopes = signedIn && scopes != null
                ? Collections.unmodifiableList(new ArrayList<String>(scopes))
                : Collections.<String>emptyList();
            this.syncedAtIso = signedIn ? syncedAtIso : null;
        }

        public boolean signedIn() { return signedIn; }
        public String accountId() { return accountId; }
        public String username() { return username; }
        public String minecraftUuid() { return minecraftUuid; }
        public boolean verifiedPlayer() { return verifiedPlayer; }
        public String maplePlusExpiresAt() { return maplePlusExpiresAt; }
        public String badge() { return badge; }
        public List<MapleBadge> badges() { return badges; }
        public List<Cosmetic> cosmetics() { return cosmetics; }
        public Map<String, Boolean> features() { return features; }
        public boolean hasFeature(String key) {
            return signedIn && key != null && Boolean.TRUE.equals(features.get(key));
        }
        public String tokenScope() { return tokenScope; }
        public List<String> scopes() { return scopes; }
        public String syncedAtIso() { return syncedAtIso; }

        public boolean isMaplePlusActiveNow() {
            return isMaplePlusActiveAt(System.currentTimeMillis());
        }

        public boolean isMaplePlusActiveAt(long nowEpochMillis) {
            if (!signedIn || !maplePlus) return false;
            if (maplePlusExpiresAt == null || maplePlusExpiresAt.trim().isEmpty()) return true;
            try {
                long expiresMs = Instant.parse(maplePlusExpiresAt.trim()).toEpochMilli();
                return expiresMs > nowEpochMillis;
            } catch (RuntimeException e) {
                return false;
            }
        }

        public MapleBadge primaryBadge() {
            return badges.isEmpty() ? null : badges.get(0);
        }

        public List<String> cosmeticsForCategory(String categoryLabel) {
            List<String> out = new ArrayList<String>();
            for (Cosmetic item : cosmetics) {
                if (item != null && item.matchesCategory(categoryLabel) && item.name() != null) {
                    out.add(item.name());
                }
            }
            return Collections.unmodifiableList(out);
        }

        public List<String> allEquippedCosmeticNames() {
            List<String> out = new ArrayList<String>();
            for (Cosmetic item : cosmetics) {
                if (item != null && item.name() != null) {
                    out.add(item.name());
                }
            }
            return Collections.unmodifiableList(out);
        }
    }

    private static volatile Snapshot current = Snapshot.OFFLINE;
    private static final ConcurrentHashMap<String, VerifiedPlayerProfile> VERIFIED_PLAYERS =
        new ConcurrentHashMap<String, VerifiedPlayerProfile>();

    public static Snapshot current() { return current; }

    public static void setSnapshot(Snapshot snapshot) {
        current = snapshot == null ? Snapshot.OFFLINE : snapshot;
    }

    public static void putVerifiedPlayers(Map<String, VerifiedPlayerProfile> profiles) {
        if (profiles == null || profiles.isEmpty()) return;
        for (Map.Entry<String, VerifiedPlayerProfile> entry : profiles.entrySet()) {
            String key = normalizeUuid(entry.getKey());
            VerifiedPlayerProfile value = entry.getValue();
            if (key != null && !key.isEmpty() && value != null && value.mapleVerified()) {
                VERIFIED_PLAYERS.put(key, value);
            }
        }
    }

    public static VerifiedPlayerProfile verifiedPlayer(UUID playerId) {
        if (playerId == null || playerId.version() == 3) return null;
        return verifiedPlayer(playerId.toString());
    }

    public static VerifiedPlayerProfile verifiedPlayer(String rawUuid) {
        String key = normalizeUuid(rawUuid);
        if (key == null || key.isEmpty()) return null;
        return VERIFIED_PLAYERS.get(key);
    }

    public static List<MapleBadge> badgesFor(UUID playerId) {
        if (playerId == null || playerId.version() == 3) return Collections.<MapleBadge>emptyList();
        Snapshot snap = current;
        String key = normalizeUuid(playerId.toString());
        if (snap.signedIn() && key != null && key.equals(normalizeUuid(snap.minecraftUuid()))) {
            return snap.badges();
        }
        VerifiedPlayerProfile remote = VERIFIED_PLAYERS.get(key);
        return remote != null ? remote.badges() : Collections.<MapleBadge>emptyList();
    }

    public static MapleBadge primaryBadgeFor(UUID playerId) {
        List<MapleBadge> list = badgesFor(playerId);
        return list.isEmpty() ? null : list.get(0);
    }

    public static void clear() {
        current = Snapshot.OFFLINE;
        VERIFIED_PLAYERS.clear();
    }

    public static String normalizeUuid(String raw) {
        if (raw == null) return null;
        return raw.replace("-", "").trim().toLowerCase(Locale.ROOT);
    }
}
