package dev.mapleclient.core.social;

import java.util.Collections;
import java.util.List;

/**
 * Where the Friends List and Cosmetics HUDs get their data. Nothing is invented here: both sources are empty until the launcher or
 * the Maple platform installs a real one (account, friendship and cosmetic ownership are decided by the backend, never by this mod).
 */
public final class SocialData {
    private SocialData() { }

    /** The player's friends, most relevant first. */
    public interface Friends { List<FriendEntry> friends(); }

    /** The cosmetics the player has equipped, as display names. */
    public interface Cosmetics { List<String> equipped(); }

    private static final Friends NO_FRIENDS = new Friends() { public List<FriendEntry> friends() { return Collections.<FriendEntry>emptyList(); } };
    private static final Cosmetics NO_COSMETICS = new Cosmetics() { public List<String> equipped() { return Collections.<String>emptyList(); } };

    private static volatile Friends friends = NO_FRIENDS;
    private static volatile Cosmetics cosmetics = NO_COSMETICS;

    public static List<FriendEntry> friends() { return friends.friends(); }
    public static List<String> equippedCosmetics() { return cosmetics.equipped(); }

    /** Installs the real friends source, or {@code null} to go back to none. */
    public static void setFriends(Friends source) { friends = source == null ? NO_FRIENDS : source; }
    public static void setCosmetics(Cosmetics source) { cosmetics = source == null ? NO_COSMETICS : source; }
}
