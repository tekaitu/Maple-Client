package dev.mapleclient.core.module;

/** One boss bar as the HUD needs it. Immutable. */
public final class BossBarInfo {
    private final ScoreboardInfo.Line name;
    private final float progress;
    private final int color, notches;

    /**
     * @param progress how full the bar is, 0 to 1
     * @param color    opaque ARGB the server chose
     * @param notches  how many parts the server divided the bar into; 0 for none
     */
    public BossBarInfo(ScoreboardInfo.Line name, float progress, int color, int notches) {
        this.name = name;
        this.progress = Math.max(0f, Math.min(1f, progress));
        this.color = color;
        this.notches = notches;
    }

    public ScoreboardInfo.Line name() { return name; }
    public float progress() { return progress; }
    public int color() { return color; }
    public int notches() { return notches; }
}
