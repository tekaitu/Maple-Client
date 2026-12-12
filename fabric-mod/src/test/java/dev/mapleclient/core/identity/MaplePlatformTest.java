package dev.mapleclient.core.identity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MaplePlatformTest {
    @AfterEach
    void reset() {
        MaplePlatformState.clear();
    }

    @Test
    void roleAndPartnerBadgesEnforceExpectedColorsAndRejectUnknownValues() {
        List<MapleBadge> parsed = MapleBadge.normalizeAll(
            "Owner",
            Arrays.asList("Manager", "Admin", "Developer", "Maple Team", "Creator Partner", "Server Partner", "Maple+", "FakeAdmin", "")
        );

        assertEquals(8, parsed.size());
        assertEquals(MapleBadge.Color.RED, parsed.get(0).color());
        assertEquals(MapleBadge.Color.RED, parsed.get(1).color());
        assertEquals(MapleBadge.Color.RED, parsed.get(2).color());
        assertEquals(MapleBadge.Color.BLUE, parsed.get(3).color());
        assertEquals(MapleBadge.Color.GREEN, parsed.get(4).color());
        assertEquals(MapleBadge.Color.PURPLE, parsed.get(5).color());
        assertEquals(MapleBadge.Color.PARTNER, parsed.get(6).color());
        assertEquals(MapleBadge.Color.ORANGE, parsed.get(7).color());
        assertNull(MapleBadge.fromId("local_override"));
        assertNull(MapleBadge.fromId(null));
        assertNull(MapleBadge.fromId("shards_vip"));
        assertEquals(MapleBadge.Color.RED, MapleBadge.fromId("administrator").color());
        assertEquals(MapleBadge.Color.BLUE, MapleBadge.fromId("dev").color());
        assertEquals(MapleBadge.Color.GREEN, MapleBadge.fromId("team").color());
        assertEquals(MapleBadge.Color.GREEN, MapleBadge.fromId("staff").color());
        assertEquals(MapleBadge.Color.ORANGE, MapleBadge.fromId("maple+").color());
        assertEquals(MapleBadge.Color.ORANGE, MapleBadge.fromId("Maple +").color());
        assertEquals(MapleBadge.Color.ORANGE, MapleBadge.fromId("maple_plus").color());
    }

    @Test
    void badgeDescriptorsRespectEquippedExpiryAllowlistAndPriority() {
        long now = 1_765_000_000_000L;
        MapleBadge creator = MapleBadge.fromDescriptorAt(
            "creator_partner", "Creator Partner", "partner", "purple", 60, true, null, now
        );
        MapleBadge unequipped = MapleBadge.fromDescriptorAt(
            "beta_tester", "Beta Tester", "earned", "green", 5, false, null, now
        );
        MapleBadge expired = MapleBadge.fromDescriptorAt(
            "seasonal", "Winter Badge", "purchasable", "blue", 15, true, "2024-01-01T00:00:00Z", now
        );
        MapleBadge spoofedRole = MapleBadge.fromDescriptorAt(
            "spoofed_admin", "Spoofed Admin", "role", "red", 1, true, null, now
        );
        MapleBadge earned = MapleBadge.fromDescriptorAt(
            "founder", "Founder", "earned", "amber", 25, true, "2099-01-01T00:00:00Z", now
        );

        assertNotNull(creator);
        assertEquals(MapleBadge.Color.PURPLE, creator.color());
        assertNull(unequipped);
        assertNull(expired);
        assertNull(spoofedRole);
        assertNotNull(earned);

        List<MapleBadge> sorted = MapleBadge.normalizeAllBadges(
            Arrays.asList(creator, earned),
            null,
            Collections.<String>emptyList()
        );
        assertEquals(2, sorted.size());
        assertEquals("founder", sorted.get(0).id());
        assertEquals("creator_partner", sorted.get(1).id());
    }

    @Test
    void signedOutStateIsAlwaysFailClosed() {
        MaplePlatformState.Snapshot snap = new MaplePlatformState.Snapshot(
            false,
            "acct-1",
            "Player",
            "069a79f4-44e9-4726-a5be-fca90e38aaf5",
            true,
            true,
            "2099-01-01T00:00:00Z",
            "maple_plus",
            MapleBadge.normalizeAll("owner", Collections.<String>emptyList()),
            Collections.singletonList(new MaplePlatformState.Cosmetic("c1", "cape", "Autumn Cape", null))
        );

        assertFalse(snap.signedIn());
        assertFalse(snap.verifiedPlayer());
        assertFalse(snap.isMaplePlusActiveNow());
        assertTrue(snap.badges().isEmpty());
        assertTrue(snap.cosmetics().isEmpty());
    }

    @Test
    void expiredOrInvalidMaplePlusExpiryFailsClosed() {
        long now = 1_765_000_000_000L; // 2025-12-06
        MaplePlatformState.Snapshot expired = new MaplePlatformState.Snapshot(
            true, "acct-1", "Steve", null, true, true, "2024-01-01T00:00:00Z", "maple_plus",
            Collections.<MapleBadge>emptyList(), Collections.<MaplePlatformState.Cosmetic>emptyList()
        );
        assertFalse(expired.isMaplePlusActiveAt(now));

        MaplePlatformState.Snapshot corrupt = new MaplePlatformState.Snapshot(
            true, "acct-1", "Steve", null, true, true, "invalid-timestamp", "maple_plus",
            Collections.<MapleBadge>emptyList(), Collections.<MaplePlatformState.Cosmetic>emptyList()
        );
        assertFalse(corrupt.isMaplePlusActiveAt(now));

        MaplePlatformState.Snapshot active = new MaplePlatformState.Snapshot(
            true, "acct-1", "Steve", null, true, true, "2099-01-01T00:00:00Z", "maple_plus",
            Collections.<MapleBadge>emptyList(), Collections.<MaplePlatformState.Cosmetic>emptyList()
        );
        assertTrue(active.isMaplePlusActiveAt(now));
    }

    @Test
    void cosmeticsFilterCleanlyByWardrobeCategoryIncludingCloaks() {
        MaplePlatformState.Snapshot snap = new MaplePlatformState.Snapshot(
            true,
            "acct-1",
            "Steve",
            null,
            true,
            false,
            null,
            "none",
            Collections.<MapleBadge>emptyList(),
            Arrays.asList(
                new MaplePlatformState.Cosmetic("1", "cloaks", "Autumn Cloak", null),
                new MaplePlatformState.Cosmetic("2", "wings", "Frost Wings", null),
                new MaplePlatformState.Cosmetic("3", "hat", "Maple Crown", null),
                new MaplePlatformState.Cosmetic("4", "pet", "Fox Companion", null),
                new MaplePlatformState.Cosmetic("5", "emote", "Wave", null)
            )
        );
        MaplePlatformState.setSnapshot(snap);

        assertEquals(Collections.singletonList("Autumn Cloak"), MaplePlatformState.current().cosmeticsForCategory("Capes"));
        assertEquals(Collections.singletonList("Frost Wings"), MaplePlatformState.current().cosmeticsForCategory("Wings"));
        assertEquals(Collections.singletonList("Maple Crown"), MaplePlatformState.current().cosmeticsForCategory("Hats"));
        assertEquals(Collections.singletonList("Fox Companion"), MaplePlatformState.current().cosmeticsForCategory("Pets"));
        assertEquals(Collections.singletonList("Wave"), MaplePlatformState.current().cosmeticsForCategory("Emotes"));
    }

    @Test
    void multiplayerVerifiedPlayerCacheStoresBadgesCosmeticsAndClearsFailClosed() {
        UUID remoteUuid = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        UUID offlineUuid = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes());

        MaplePlatformState.VerifiedPlayerProfile remoteProfile = new MaplePlatformState.VerifiedPlayerProfile(
            remoteUuid.toString(),
            "Notch",
            true,
            true,
            "maple_plus_monthly",
            MapleBadge.normalizeAll("creator_partner", Collections.singletonList("maple_plus")),
            Collections.singletonList(new MaplePlatformState.Cosmetic("c9", "cloaks", "Creator Cloak", null))
        );

        Map<String, MaplePlatformState.VerifiedPlayerProfile> map =
            new LinkedHashMap<String, MaplePlatformState.VerifiedPlayerProfile>();
        map.put(remoteUuid.toString(), remoteProfile);
        map.put(offlineUuid.toString(), new MaplePlatformState.VerifiedPlayerProfile(
            offlineUuid.toString(), "Cracked", false, true, null,
            MapleBadge.normalizeAll("owner", Collections.<String>emptyList()), Collections.<MaplePlatformState.Cosmetic>emptyList()
        ));
        MaplePlatformState.putVerifiedPlayers(map);

        assertNotNull(MaplePlatformState.verifiedPlayer(remoteUuid));
        assertEquals(MapleBadge.Color.PURPLE, MaplePlatformState.primaryBadgeFor(remoteUuid).color());
        assertEquals(1, MaplePlatformState.verifiedPlayer(remoteUuid).equippedCosmetics().size());
        assertNull(MaplePlatformState.verifiedPlayer(offlineUuid));
        assertTrue(MaplePlatformState.badgesFor(offlineUuid).isEmpty());

        MaplePlatformState.clear();
        assertNull(MaplePlatformState.verifiedPlayer(remoteUuid));
    }

    @Test
    void validatesSha256ApprovedCdnHostsAndBbmodelDescriptors() {
        String validSha = "0123456789ABCDEF0123456789abcdef0123456789abcdef0123456789abcdef";
        assertTrue(MaplePlatformState.isValidSha256Hex(validSha));
        assertFalse(MaplePlatformState.isValidSha256Hex("short"));
        assertFalse(MaplePlatformState.isValidSha256Hex("zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"));
        assertEquals(validSha.toLowerCase(), MaplePlatformState.normalizeSha256Hex(validSha));
        assertNull(MaplePlatformState.normalizeSha256Hex("bad-hash"));

        List<String> cdnHosts = Collections.singletonList("assets.examplecdn.com");
        assertTrue(MaplePlatformState.isApprovedAssetUrl("https://cdn.mapleclient.net/models/cape.bbmodel", null));
        assertTrue(MaplePlatformState.isApprovedAssetUrl("https://assets.examplecdn.com/cape.bbmodel", cdnHosts));
        assertFalse(MaplePlatformState.isApprovedAssetUrl("http://cdn.mapleclient.net/models/cape.bbmodel", cdnHosts));
        assertFalse(MaplePlatformState.isApprovedAssetUrl("https://user:pass@cdn.mapleclient.net/cape.bbmodel", cdnHosts));
        assertFalse(MaplePlatformState.isApprovedAssetUrl("https://evil.example.net/cape.bbmodel", cdnHosts));

        MaplePlatformState.Cosmetic item = new MaplePlatformState.Cosmetic(
            "cape-3d", "cloaks", "Autumn 3D Cape",
            "https://assets.examplecdn.com/cape.png",
            "bbmodel", "v4",
            "https://assets.examplecdn.com/cape.bbmodel",
            validSha, "bad-sha"
        );
        assertEquals(validSha.toLowerCase(), item.modelSha256());
        assertNull(item.textureSha256());
        assertTrue(item.hasVerified3dModel(cdnHosts));
        assertFalse(item.hasVerified3dModel(Collections.<String>emptyList()));
    }

    @Test
    void signedOutSnapshotStripsBootstrapScopesFeaturesAndCdnHosts() {
        Map<String, Boolean> feats = Collections.singletonMap("cosmetics3d", Boolean.TRUE);
        MaplePlatformState.Snapshot offline = new MaplePlatformState.Snapshot(
            false, "acct-1", "Steve", null, true, true, null, "maple_plus",
            Collections.<MapleBadge>emptyList(), Collections.<MaplePlatformState.Cosmetic>emptyList(),
            "mod", Collections.singletonList("mod:read"), feats,
            Collections.singletonList("cdn.mapleclient.net"), "2026-12-11T00:00:00Z"
        );
        assertNull(offline.tokenScope());
        assertTrue(offline.scopes().isEmpty());
        assertFalse(offline.isFeatureEnabled("cosmetics3d"));
        assertTrue(offline.approvedCdnHosts().isEmpty());
        assertNull(offline.syncedAtIso());

        MaplePlatformState.Snapshot online = new MaplePlatformState.Snapshot(
            true, "acct-1", "Steve", null, true, true, null, "maple_plus",
            Collections.<MapleBadge>emptyList(), Collections.<MaplePlatformState.Cosmetic>emptyList(),
            "mod", Collections.singletonList("mod:read"), feats,
            Collections.singletonList("cdn.mapleclient.net"), "2026-12-11T00:00:00Z"
        );
        assertEquals("mod", online.tokenScope());
        assertEquals(Collections.singletonList("mod:read"), online.scopes());
        assertTrue(online.isFeatureEnabled("cosmetics3d"));
        assertFalse(online.isFeatureEnabled("other"));
        assertEquals(Collections.singletonList("cdn.mapleclient.net"), online.approvedCdnHosts());
    }
}
