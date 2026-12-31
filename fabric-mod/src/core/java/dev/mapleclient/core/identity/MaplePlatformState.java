package dev.mapleclient.core.identity;

import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative Maple platform session state and multiplayer verified-player profile cache
 * delivered by the launcher bridge.
 * Fail-closed: signed-out and expired entitlements grant zero privileges or cosmetics.
 * Pure Java 8 compatible.
 */
public final class MaplePlatformState {
    private MaplePlatformState() { }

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
        private final String runtimePackageVersion;
        private final SpriteSheetSpec animation;

        public Cosmetic(String id, String kind, String name, String textureUrl) {
            this(id, kind, name, textureUrl, null, null, null, null, null, null);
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
            this(id, kind, name, textureUrl, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, null);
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
            String textureSha256,
            SpriteSheetSpec animation
        ) {
            this(id, kind, name, textureUrl, modelFormat, assetVersion, modelUrl, modelSha256, textureSha256, animation, null);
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
            String textureSha256,
            SpriteSheetSpec animation,
            String runtimePackageVersion
        ) {
            this.id = id;
            this.kind = kind;
            this.name = name;
            this.textureUrl = textureUrl;
            this.modelFormat = trimToNull(modelFormat);
            this.assetVersion = trimToNull(assetVersion);
            this.modelUrl = trimToNull(modelUrl);
            this.modelSha256 = normalizeSha256Hex(modelSha256);
            this.textureSha256 = normalizeSha256Hex(textureSha256);
            this.animation = animation;
            this.runtimePackageVersion = trimToNull(runtimePackageVersion);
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
        public String runtimePackageVersion() { return runtimePackageVersion; }
        public SpriteSheetSpec animation() { return animation; }

        public boolean isCape() {
            return matchesCategory("capes");
        }

        public boolean hasVerified3dModel(List<String> approvedCdnHosts) {
            if (runtimePackageVersion != null) {
                return runtimePackageVersion.matches("sha256:[a-f0-9]{64}");
            }
            if (modelFormat == null || !("bbmodel".equalsIgnoreCase(modelFormat)
                || "maple-model-v1".equalsIgnoreCase(modelFormat))) {
                return false;
            }
            return isApprovedAssetUrl(modelUrl, approvedCdnHosts);
        }

        public boolean hasVerifiedStandaloneCape(List<String> approvedCdnHosts) {
            if (!isCape()) {
                return false;
            }
            if (modelFormat != null && "bbmodel".equalsIgnoreCase(modelFormat)) {
                return false;
            }
            if (SpriteSheetSpec.isGifUrl(textureUrl)) {
                return false;
            }
            return isApprovedAssetUrl(textureUrl, approvedCdnHosts);
        }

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
        private final MapleRank rank;
        private final MapleBadge equippedBadge;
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
            this(
                minecraftUuid, username, mapleVerified, maplePlusActive, maplePlusPlanId,
                deriveRank(null, badges, maplePlusActive, mapleVerified),
                deriveFirstPostNameBadge(badges),
                badges, equippedCosmetics
            );
        }

        public VerifiedPlayerProfile(
            String minecraftUuid,
            String username,
            boolean mapleVerified,
            boolean maplePlusActive,
            String maplePlusPlanId,
            MapleRank rank,
            MapleBadge equippedBadge,
            List<MapleBadge> badges,
            List<Cosmetic> equippedCosmetics
        ) {
            this.minecraftUuid = minecraftUuid;
            this.username = username;
            this.mapleVerified = mapleVerified;
            this.maplePlusActive = mapleVerified && maplePlusActive;
            this.maplePlusPlanId = maplePlusPlanId;
            this.rank = mapleVerified && rank != null ? rank : MapleRank.REGULAR;
            this.equippedBadge = mapleVerified && equippedBadge != null && !equippedBadge.isRankOnly()
                ? equippedBadge
                : null;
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
        public MapleRank rank() { return rank; }
        public MapleBadge equippedBadge() { return equippedBadge; }
        public List<MapleBadge> badges() { return badges; }
        public List<Cosmetic> equippedCosmetics() { return equippedCosmetics; }

        public MapleBadge primaryBadge() {
            return badges.isEmpty() ? null : badges.get(0);
        }
    }

    public static final class Snapshot {
        public static final Snapshot OFFLINE = new Snapshot(
            false, null, null, null, false, false, null, "none",
            MapleRank.REGULAR, null,
            Collections.<MapleBadge>emptyList(), Collections.<Cosmetic>emptyList(),
            null, Collections.<String>emptyList(), Collections.<String, Boolean>emptyMap(),
            Collections.<String>emptyList(), null
        );

        private final boolean signedIn;
        private final String accountId;
        private final String username;
        private final String minecraftUuid;
        private final boolean verifiedPlayer;
        private final boolean maplePlus;
        private final String maplePlusExpiresAt;
        private final String badge;
        private final MapleRank rank;
        private final MapleBadge equippedBadge;
        private final List<MapleBadge> badges;
        private final List<Cosmetic> cosmetics;
        private final String tokenScope;
        private final List<String> scopes;
        private final Map<String, Boolean> features;
        private final List<String> approvedCdnHosts;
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
                maplePlusExpiresAt, badge,
                deriveRank(null, badges, maplePlus, signedIn),
                deriveFirstPostNameBadge(badges),
                badges, cosmetics,
                null, Collections.<String>emptyList(), Collections.<String, Boolean>emptyMap(),
                Collections.<String>emptyList(), null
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
            String tokenScope,
            List<String> scopes,
            Map<String, Boolean> features,
            List<String> approvedCdnHosts,
            String syncedAtIso
        ) {
            this(
                signedIn, accountId, username, minecraftUuid, verifiedPlayer, maplePlus,
                maplePlusExpiresAt, badge,
                deriveRank(null, badges, maplePlus, signedIn),
                deriveFirstPostNameBadge(badges),
                badges, cosmetics,
                tokenScope, scopes, features, approvedCdnHosts, syncedAtIso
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
            MapleRank rank,
            MapleBadge equippedBadge,
            List<MapleBadge> badges,
            List<Cosmetic> cosmetics,
            String tokenScope,
            List<String> scopes,
            Map<String, Boolean> features,
            List<String> approvedCdnHosts,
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
            this.rank = signedIn && rank != null ? rank : MapleRank.REGULAR;
            this.equippedBadge = signedIn && equippedBadge != null && !equippedBadge.isRankOnly()
                ? equippedBadge
                : null;
            this.badges = signedIn && badges != null
                ? Collections.unmodifiableList(new ArrayList<MapleBadge>(badges))
                : Collections.<MapleBadge>emptyList();
            this.cosmetics = signedIn && cosmetics != null
                ? Collections.unmodifiableList(new ArrayList<Cosmetic>(cosmetics))
                : Collections.<Cosmetic>emptyList();
            this.tokenScope = signedIn ? trimToNull(tokenScope) : null;
            this.scopes = signedIn && scopes != null
                ? Collections.unmodifiableList(new ArrayList<String>(scopes))
                : Collections.<String>emptyList();
            this.features = signedIn && features != null
                ? Collections.unmodifiableMap(new LinkedHashMap<String, Boolean>(features))
                : Collections.<String, Boolean>emptyMap();
            this.approvedCdnHosts = signedIn && approvedCdnHosts != null
                ? Collections.unmodifiableList(new ArrayList<String>(approvedCdnHosts))
                : Collections.<String>emptyList();
            this.syncedAtIso = signedIn ? trimToNull(syncedAtIso) : null;
        }

        public boolean signedIn() { return signedIn; }
        public String accountId() { return accountId; }
        public String username() { return username; }
        public String minecraftUuid() { return minecraftUuid; }
        public boolean verifiedPlayer() { return verifiedPlayer; }
        public String maplePlusExpiresAt() { return maplePlusExpiresAt; }
        public String badge() { return badge; }
        public MapleRank rank() { return rank; }
        public MapleBadge equippedBadge() { return equippedBadge; }
        public List<MapleBadge> badges() { return badges; }
        public List<Cosmetic> cosmetics() { return cosmetics; }
        public String tokenScope() { return tokenScope; }
        public List<String> scopes() { return scopes; }
        public Map<String, Boolean> features() { return features; }
        public List<String> approvedCdnHosts() { return approvedCdnHosts; }
        public String syncedAtIso() { return syncedAtIso; }

        public boolean isFeatureEnabled(String featureKey) {
            if (!signedIn || featureKey == null) return false;
            Boolean enabled = features.get(featureKey);
            return enabled != null && enabled.booleanValue();
        }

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

    public static List<Cosmetic> allVerifiedPlayerCosmetics() {
        List<Cosmetic> out = new ArrayList<Cosmetic>();
        for (VerifiedPlayerProfile profile : VERIFIED_PLAYERS.values()) {
            if (profile != null && profile.mapleVerified() && profile.equippedCosmetics() != null) {
                out.addAll(profile.equippedCosmetics());
            }
        }
        return Collections.unmodifiableList(out);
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

    public static MapleRank rankForLocal() {
        Snapshot snap = current;
        if (!snap.signedIn()) {
            return MapleRank.REGULAR;
        }
        return snap.rank();
    }

    public static MapleRank rankFor(UUID playerId) {
        if (playerId == null || playerId.version() == 3) return MapleRank.REGULAR;
        Snapshot snap = current;
        String key = normalizeUuid(playerId.toString());
        if (snap.signedIn() && key != null && key.equals(normalizeUuid(snap.minecraftUuid()))) {
            return snap.rank();
        }
        VerifiedPlayerProfile remote = VERIFIED_PLAYERS.get(key);
        return remote != null ? remote.rank() : MapleRank.REGULAR;
    }

    public static MapleBadge equippedBadgeFor(UUID playerId) {
        if (playerId == null || playerId.version() == 3) return null;
        Snapshot snap = current;
        String key = normalizeUuid(playerId.toString());
        if (snap.signedIn() && key != null && key.equals(normalizeUuid(snap.minecraftUuid()))) {
            MapleBadge b = snap.equippedBadge();
            return (b != null && !b.isRankOnly()) ? b : null;
        }
        VerifiedPlayerProfile remote = VERIFIED_PLAYERS.get(key);
        if (remote == null) return null;
        MapleBadge b = remote.equippedBadge();
        return (b != null && !b.isRankOnly()) ? b : null;
    }

    public static MapleRank deriveRank(
        String rawRank,
        List<MapleBadge> badges,
        boolean maplePlusActive,
        boolean authorized
    ) {
        if (!authorized) {
            return MapleRank.REGULAR;
        }
        if (rawRank != null && !rawRank.trim().isEmpty()) {
            MapleRank fromRaw = MapleRank.fromWire(rawRank, maplePlusActive, true);
            if (fromRaw != MapleRank.REGULAR) {
                return fromRaw;
            }
        }
        if (badges != null) {
            for (MapleBadge badge : badges) {
                if (badge == null) continue;
                MapleRank candidate = MapleRank.fromWire(badge.id(), maplePlusActive, true);
                if (candidate != MapleRank.REGULAR && candidate != MapleRank.MAPLE_PLUS) {
                    return candidate;
                }
            }
        }
        return maplePlusActive ? MapleRank.MAPLE_PLUS : MapleRank.REGULAR;
    }

    public static MapleBadge deriveFirstPostNameBadge(List<MapleBadge> badges) {
        if (badges == null) return null;
        for (MapleBadge badge : badges) {
            if (badge != null && !badge.isRankOnly()) {
                return badge;
            }
        }
        return null;
    }

    public static void clear() {
        current = Snapshot.OFFLINE;
        VERIFIED_PLAYERS.clear();
    }

    public static String normalizeUuid(String raw) {
        if (raw == null) return null;
        return raw.replace("-", "").trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidSha256Hex(String raw) {
        if (raw == null) return false;
        String trimmed = raw.trim();
        if (trimmed.length() != 64) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    public static String normalizeSha256Hex(String raw) {
        if (!isValidSha256Hex(raw)) return null;
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isApprovedAssetUrl(String rawUrl, List<String> approvedCdnHosts) {
        String trimmed = trimToNull(rawUrl);
        if (trimmed == null) return false;
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null || !"https".equalsIgnoreCase(scheme)) return false;
        if (uri.getRawUserInfo() != null && !uri.getRawUserInfo().isEmpty()) return false;
        String host = uri.getHost();
        if (host == null) return false;
        String lowerHost = host.trim().toLowerCase(Locale.ROOT);
        if (lowerHost.isEmpty()) return false;
        if ("mapleclient.net".equals(lowerHost) || lowerHost.endsWith(".mapleclient.net")) {
            return true;
        }
        if (approvedCdnHosts != null) {
            for (String candidate : approvedCdnHosts) {
                if (candidate == null) continue;
                String clean = candidate.trim().toLowerCase(Locale.ROOT);
                if (!clean.isEmpty() && clean.indexOf('*') < 0 && clean.equals(lowerHost)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String trimToNull(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
