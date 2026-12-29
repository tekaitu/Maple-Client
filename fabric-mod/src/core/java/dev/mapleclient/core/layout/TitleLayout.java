package dev.mapleclient.core.layout;

import dev.mapleclient.core.layout.MenuLayout.Rect;

/**
 * Where everything on the title screen goes: the main buttons in the middle, and on wide screens quick access at the left and the
 * player at the right. A small screen has one column, and {@link #leftPanel}, {@link #rightPanel}, {@link #preview},
 * {@link #settings} and {@link #mods} are null; the last two are the first and the last of {@link #icons} there.
 */
public final class TitleLayout {
    public final Rect panel, leftPanel, rightPanel, preview, logoMark, profile, bell, quit, settings, mods;
    /** 0 and 1 are in the middle, 2 is under the player, 3 and 4 are at the left; or all in one column. */
    public final Rect[] buttons = new Rect[5], icons = new Rect[6];
    /** Around the small buttons at the upper right; in one column also around the player's name. */
    public final Rect bar;
    public final int width, height, versionY, titleY;
    /** Room for larger text. */
    public final boolean spacious;

    public TitleLayout(int width, int height, int nameWidth) { this(width, height, nameWidth, false); }

    /** @param extra one more of {@link #icons}, after the 3 beside wide pages and the 5 of a column */
    public TitleLayout(int width, int height, int nameWidth, boolean extra) {
        boolean sides = width >= 470 && height >= 235;
        int margin = width < 400 ? 5 : 14;
        this.width = width;
        this.height = height;
        spacious = height >= 500 && width >= 850;
        int side = width < 400 ? 18 : spacious ? 30 : 24;
        int gap = width < 400 ? 3 : 5, tiles = (sides ? 3 : 5) + (extra ? 1 : 0);
        int chip = width < 400 ? Math.min(width - 2 * margin - (tiles + 1) * (side + gap), Math.min(110, Math.max(62, nameWidth + 28))) : Math.min(144, Math.max(90, nameWidth + 46));
        int cluster = (tiles + 1) * side + tiles * gap + (sides ? 0 : gap + chip);
        int x = Math.max(margin, width - margin - cluster);
        bell = new Rect(sides ? x : x + chip + gap, margin, side, side);
        for (int i = 0; i < tiles; i++)
            icons[i] = new Rect(bell.right() + gap + i * (side + gap), margin, side, side);
        bar = new Rect(x - 3, margin - 3, icons[tiles - 1].right() - x + 6, side + 6);

        int centerW = spacious ? Math.min(410, Math.max(220, width * 42 / 100))
            : Math.min(210, Math.max(130, width * 32 / 100));
        int centerX = (width - centerW) / 2;
        boolean tight = height < 215;
        int buttonH = sides ? spacious ? 40 : 24 : tight ? 14 : 17;
        int rowGap = sides ? spacious ? 9 : 5 : tight ? 2 : 4;
        int mark = sides ? spacious ? 100 : 64 : tight ? 24 : 40;
        int topLimit = margin + side + 5;
        int titleSpace = sides ? spacious ? 36 : 26 : 20;
        int centerH = mark + titleSpace + (sides ? 3 : 5) * buttonH + (sides ? 2 : 4) * rowGap;
        int top = Math.max(topLimit, (height - centerH) / 2);
        panel = new Rect(centerX, top, centerW, centerH);
        logoMark = new Rect((width - mark) / 2, top, mark, mark);
        titleY = logoMark.bottom() + 1;
        int buttonsY = top + mark + titleSpace;
        for (int i = 0; i < 2; i++) buttons[i] = new Rect(centerX, buttonsY + i * (buttonH + rowGap), centerW, buttonH);

        if (sides) {
            int sideMargin = spacious ? 48 : margin;
            int sideW = Math.min(spacious ? 270 : 154, (width - centerW - sideMargin * 2 - 24) / 2);
            int half = (centerW - rowGap) / 2;
            int extraY = buttonsY + 2 * (buttonH + rowGap);
            settings = new Rect(centerX, extraY, half, buttonH);
            mods = new Rect(settings.right() + rowGap, extraY, centerW - half - rowGap, buttonH);
            int leftHeader = spacious ? 28 : 20;
            int leftH = leftHeader + 2 * buttonH + rowGap;
            // Both sides share the rows of the main buttons, so all of them line up.
            leftPanel = new Rect(sideMargin, buttonsY - leftHeader, sideW, leftH);
            rightPanel = new Rect(width - sideMargin - sideW, topLimit, sideW, settings.bottom() - topLimit);
            profile = new Rect(rightPanel.x() + 6, buttons[1].y(), sideW - 12, buttonH);
            int previewBottom = profile.y() - rowGap, previewH = Math.min(previewBottom - topLimit, spacious ? 250 : 150);
            preview = new Rect(rightPanel.x() + 8, previewBottom - previewH, sideW - 16, previewH);
            buttons[2] = new Rect(profile.x(), profile.bottom() + rowGap, profile.w(), buttonH);
            for (int i = 0; i < 2; i++)
                buttons[i + 3] = new Rect(leftPanel.x() + 6, buttonsY + i * (buttonH + rowGap), sideW - 12, buttonH);
        } else {
            leftPanel = rightPanel = preview = null;
            settings = mods = null;
            profile = new Rect(x, margin, chip, side);
            for (int i = 2; i < 5; i++)
                buttons[i] = new Rect(centerX, buttonsY + i * (buttonH + rowGap), centerW, buttonH);
        }
        quit = new Rect(margin, Math.max(topLimit, height - 20), 64, 15);
        versionY = Math.max(topLimit, height - 14);
    }
}
