package dev.mapleclient.core.compose;

/**
 * Something the game or the server draws on the HUD that Maple's widgets share the screen with. The version adapter reports where it is
 * drawn ({@link GameHud}); what follows from that is decided here in Core ({@link HudStage}), the same way on every version.
 */
public enum GameArea {
    SIDEBAR("Scoreboard", false, 1200),
    BOSS_BARS("Boss bars", false, 1200),
    EFFECTS("Effects", false, 1200),
    HOTBAR("Hotbar", false, 1200),
    /** Servers repeat or drop this line all the time, so its place is kept longer. */
    ACTION_BAR("Action bar", false, 4000),
    PLAYER_LIST("Player list", true, 0),
    CHAT("Chat", true, 0);

    private final String label;
    private final boolean covers;
    final int holdMillis;

    GameArea(String label, boolean covers, int holdMillis) {
        this.label = label;
        this.covers = covers;
        this.holdMillis = holdMillis;
    }

    public String label() { return label; }
    /** Whether the player opened it for a moment, on top of everything: widgets then hide instead of moving. */
    public boolean covers() { return covers; }

    static final GameArea[] ALL = values();
}
