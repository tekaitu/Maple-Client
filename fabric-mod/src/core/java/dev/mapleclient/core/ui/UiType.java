package dev.mapleclient.core.ui;

/**
 * The five Inter faces of the Maple menu type scale. Maple-UI asks for a logical font size and weight; this is the one place that
 * decides which face that means, so every Minecraft version measures and draws the same text at the same size.
 *
 * <p>Modern Minecraft loads the faces from {@code assets/maple_core/font/ui*.json}; the em sizes here must match those files.
 */
public enum UiType {
    SMALL_REGULAR(9, false, 1),
    BODY_REGULAR(10, false, 1),
    SMALL(9, true, 1),
    BODY(10, true, 1),
    HEADING(12, true, 0);

    /** Line box of every face, in GUI units. */
    public static final int LINE_HEIGHT = 9;
    /** Distance from the top of the line box to the baseline, in GUI units, as in Minecraft's own text layout. */
    public static final int BASELINE = 7;

    /** Em size in GUI units. */
    public final int emSize;
    public final boolean semibold;
    /** Downward shift that optically centres the face in its line box. */
    public final int nudge;

    UiType(int emSize, boolean semibold, int nudge) {
        this.emSize = emSize;
        this.semibold = semibold;
        this.nudge = nudge;
    }

    public static UiType of(float fontSize, int weight) {
        if (weight == UiFrameHost.WEIGHT_REGULAR) return fontSize < 8f ? SMALL_REGULAR : BODY_REGULAR;
        return fontSize < 8f ? SMALL : fontSize > 10f ? HEADING : BODY;
    }
}
