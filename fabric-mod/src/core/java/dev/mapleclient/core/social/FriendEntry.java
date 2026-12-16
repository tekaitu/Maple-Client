package dev.mapleclient.core.social;

/** One row of the Friends List HUD. Plain data: where friends come from (the Maple platform) is not decided in this mod. */
public final class FriendEntry {
    /** How the friend shows up; the HUD draws a dot in the matching colour. */
    public enum Presence { ONLINE, IN_GAME, AWAY, IDLE, DND, OFFLINE }

    private final String name, detail;
    private final Presence presence;

    public FriendEntry(String name, Presence presence, String detail) {
        this.name = name == null ? "" : name;
        this.presence = presence == null ? Presence.OFFLINE : presence;
        this.detail = detail == null ? "" : detail;
    }

    public String name() { return name; }
    public Presence presence() { return presence; }
    /** What they are doing, for example a server name; may be empty. */
    public String detail() { return detail; }
    public boolean online() { return presence != Presence.OFFLINE; }
}
