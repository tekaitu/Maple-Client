package dev.mapleclient.client;

import dev.mapleclient.core.layout.MenuLayout.Rect;

final class SceneMenuLayout {
    final Rect panel, logoMark, profile, bell, quit;
    final Rect[] buttons = new Rect[5], icons = new Rect[5];
    final boolean logoText = false;
    final int logoTextX = 0, logoTextY = 0, versionY;

    SceneMenuLayout(int width, int height, int ignored, int logoWidth, int nameWidth) {
        boolean compact = width < 480 || height < 220;
        int margin = compact ? 5 : 16;
        int bar = compact ? 18 : 26;
        int gap = compact ? 3 : 5;
        int chip = compact ? 46 : Math.min(120, Math.max(70, nameWidth + 30));
        int cluster = 6 * bar + 6 * gap + chip;
        int x = Math.max(margin, width - margin - cluster);
        profile = new Rect(x, margin, chip, bar);
        bell = new Rect(x + chip + gap, margin, bar, bar);
        for (int i = 0; i < 5; i++)
            icons[i] = new Rect(bell.right() + gap + i * (bar + gap), margin, bar, bar);
        int top = margin + bar + (compact ? 5 : 18);
        int panelWidth = Math.min(compact ? 144 : 216, Math.max(110, width * 43 / 100));
        int buttonH = compact ? 17 : 25;
        int rowGap = compact ? 2 : 5;
        int header = compact ? 25 : 48;
        int panelH = header + 5 * buttonH + 4 * rowGap + 12;
        top = Math.max(margin + bar + 3, Math.min(top, height - panelH - 4));
        panel = new Rect(margin, top, panelWidth, panelH);
        logoMark = new Rect(margin + 4, top + 1, compact ? 22 : 38, compact ? 22 : 38);
        for (int i = 0; i < 5; i++)
            buttons[i] = new Rect(margin + 6, top + header + i * (buttonH + rowGap), panelWidth - 12, buttonH);
        quit = new Rect(margin + 6, Math.min(height - 16, panel.bottom() + 3), 45, 15);
        versionY = Math.max(1, height - 10);
    }
}
