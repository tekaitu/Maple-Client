package dev.mapleclient.core.hud;

import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.module.ModStatus;
import dev.mapleclient.core.social.FriendEntry;
import dev.mapleclient.core.social.SocialData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Social HUD availability and the still-gated cosmetic HUD. */
class OnHoldHudTest {
    private TestContext ctx;
    private final FriendsListMod friends = new FriendsListMod();
    private final CosmeticsMod cosmetics = new CosmeticsMod();

    @BeforeEach void setUp() { ModRegistry.reset(); HudElementRegistry.reset(); ctx = new TestContext(); ModRegistry.bind(ctx); }
    @AfterEach void tearDown() { SocialData.setFriends(null); SocialData.setCosmetics(null); ModRegistry.reset(); HudElementRegistry.reset(); }

    @Test void friendsHudIsAvailableAndCosmeticsHudRemainsGated() {
        assertEquals(ModStatus.AVAILABLE, friends.status());
        assertTrue(friends.available());
        friends.setEnabled(ctx.config(), true);
        assertTrue(friends.enabled(ctx.config()));
        assertFalse(friends.note().isEmpty());

        assertEquals(ModStatus.ON_HOLD, cosmetics.status());
        assertEquals("On hold", cosmetics.statusLabel());
        assertFalse(cosmetics.available());
        cosmetics.setEnabled(ctx.config(), true);
        assertFalse(cosmetics.enabled(ctx.config()), "Cosmetics HUD stays gated");
        assertFalse(cosmetics.note().isEmpty(), "says what it waits for");
        assertEquals(ModCategory.SOCIAL, friends.category());
        assertEquals(ModCategory.PLAYER, cosmetics.category());
    }

    @Test void withNoPlatformThereAreNoFriendsAndNoCosmeticsAndNothingIsInvented() {
        assertTrue(SocialData.friends().isEmpty());
        assertTrue(SocialData.equippedCosmetics().isEmpty());
        assertTrue(friends.rows(ctx.config()).isEmpty());
        TestContext.Rec rec = new TestContext.Rec();
        friends.render(rec, 0, 0, 0f, ctx);
        assertTrue(rec.line().contains("No friends online"));
        TestContext.Rec rec2 = new TestContext.Rec();
        cosmetics.render(rec2, 0, 0, 0f, ctx);
        assertTrue(rec2.line().contains("Nothing equipped"));
    }

    @Test void theFriendsListShowsOnlineFriendsFirstAndHonoursItsOptions() {
        SocialData.setFriends(() -> Arrays.asList(
            new FriendEntry("Off1", FriendEntry.Presence.OFFLINE, ""),
            new FriendEntry("On1", FriendEntry.Presence.ONLINE, ""),
            new FriendEntry("On2", FriendEntry.Presence.IN_GAME, "Some server"),
            new FriendEntry("Away1", FriendEntry.Presence.AWAY, "")));
        List<FriendEntry> rows = friends.rows(ctx.config());
        assertEquals(3, rows.size(), "offline friends are hidden by default");
        assertEquals("On1", rows.get(0).name());
        dev.mapleclient.core.settings.ModSettings.set(ctx.config(), "friends", dev.mapleclient.core.settings.ModSettings.find(friends.settings(), "maxrows"), "5");
        dev.mapleclient.core.settings.ModSettings.set(ctx.config(), "friends", dev.mapleclient.core.settings.ModSettings.find(friends.settings(), "offline"), "true");
        assertEquals(4, friends.rows(ctx.config()).size());
        assertEquals("Off1", friends.rows(ctx.config()).get(3).name(), "offline ones come last");
        dev.mapleclient.core.settings.ModSettings.set(ctx.config(), "friends", dev.mapleclient.core.settings.ModSettings.find(friends.settings(), "maxrows"), "3");
        assertEquals(3, friends.rows(ctx.config()).size(), "at most 'Friends shown'");
        TestContext.Rec rec = new TestContext.Rec();
        friends.render(rec, 0, 0, 0f, ctx);
        assertTrue(rec.line().contains("On1") && rec.line().contains("3 online"), rec.line());
    }

    @Test void cosmeticsListIsCappedAndTitleCanBeHidden() {
        SocialData.setCosmetics(() -> Arrays.asList("A", "B", "C", "D", "E", "F"));
        assertEquals(4, cosmetics.rows(ctx.config()).size(), "default cap");
        int withTitle = cosmetics.height();
        dev.mapleclient.core.settings.ModSettings.set(ctx.config(), "cosmetics", dev.mapleclient.core.settings.ModSettings.find(cosmetics.settings(), "title"), "false");
        assertTrue(cosmetics.height() < withTitle);
    }

    @Test void presenceColoursDiffer() {
        java.util.Set<Integer> seen = new java.util.HashSet<Integer>();
        for (FriendEntry.Presence p : FriendEntry.Presence.values()) assertTrue(seen.add(FriendsListMod.dotColor(p)), p.name());
    }
}
