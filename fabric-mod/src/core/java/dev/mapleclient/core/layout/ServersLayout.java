package dev.mapleclient.core.layout;

import dev.mapleclient.core.layout.MenuLayout.Rect;

/** Where the server list, the details of the selected server beside it, and the buttons below go. A narrow page has no details, and two rows of buttons. */
public final class ServersLayout {
    public static final int BUTTONS = 6;
    private static final int GAP = 4, BUTTON_HEIGHT = 20, ROW = BUTTON_HEIGHT + GAP;

    /** {@link #details} is null when there is no room for it. */
    public final Rect stage, list, details;
    private final int footerY, perRow;

    public ServersLayout(int width, int height) {
        int margin = width < 360 ? 8 : 12, w = Math.min(780, width - margin * 2), x = (width - w) / 2;
        perRow = w >= 490 ? BUTTONS : BUTTONS / 2;
        footerY = height - margin - BUTTONS / perRow * ROW;
        int top = w < 360 ? 42 : 46, h = Math.max(24, footerY - top - 8);
        int listW = w >= 480 ? w - Math.min(182, w / 3) - 8 : w;
        stage = new Rect(x, top, w, h);
        list = new Rect(x, top, listW, h);
        details = listW < w ? new Rect(list.right() + 8, top, w - listW - 8, h) : null;
    }

    /** The place of a button, counted from the left and then down. */
    public Rect button(int index) {
        int w = (stage.w() - GAP * (perRow - 1)) / perRow;
        return new Rect(stage.x() + index % perRow * (w + GAP), footerY + index / perRow * ROW, w, BUTTON_HEIGHT);
    }
}
