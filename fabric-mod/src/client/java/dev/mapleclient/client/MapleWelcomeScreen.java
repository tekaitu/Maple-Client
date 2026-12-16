package dev.mapleclient.client;

import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.ui.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** First-run choices are persisted per game directory; skipping completes onboarding with defaults. */
public final class MapleWelcomeScreen extends MapleScreen {
    private int px, py, pw, ph, brandSize, btnY, innerPad;
    private boolean tiny, showBrandText;
    private List<String> primaryLines = List.of();
    private List<String> subLines = List.of();

    public MapleWelcomeScreen(Screen parent) { super(Component.literal("Welcome to Maple"), parent); }

    @Override protected void init() {
        tiny = width < 320 || height < 200;
        int margin = tiny ? 6 : 12;
        pw = Math.min(340, Math.max(180, width - margin * 2));
        innerPad = tiny ? 14 : 20;
        int textW = Math.max(80, pw - innerPad * 2);
        brandSize = tiny ? 20 : 28;
        showBrandText = MapleUi.brandWidth(font, brandSize) <= textW;

        primaryLines = MapleUi.wrapBody(font, "Press Right Shift in game to open the Maple menu.", textW, 2);
        subLines = height >= 210
            ? MapleUi.wrapSmall(font, "Enable modules, arrange HUD widgets, and customize themes in Settings.", textW, 3)
            : List.of();

        int topPad = tiny ? 10 : 16;
        int dividerBlock = tiny ? 12 : 16;
        int headingH = 14;
        int primaryH = primaryLines.size() * 11;
        int subH = subLines.isEmpty() ? 0 : 4 + subLines.size() * 10;
        int btnGap = tiny ? 10 : 16;
        int rowH = 22;
        int bottomPad = tiny ? 10 : 14;

        int neededH = topPad + brandSize + dividerBlock + headingH + primaryH + subH + btnGap + rowH + bottomPad;
        ph = Math.min(height - margin * 2, Math.max(120, neededH));
        px = (width - pw) / 2;
        py = (height - ph) / 2;

        int bw = Math.max(80, pw - innerPad * 2);
        int bx = px + innerPad;
        btnY = py + ph - bottomPad - rowH;
        int half = (bw - 6) / 2;
        addRenderableWidget(MapleButton.primary(bx, btnY, half, rowH, Component.literal("Continue"), b -> finish()));
        addRenderableWidget(MapleButton.of(bx + half + 6, btnY, bw - half - 6, rowH, Component.literal("Skip"), b -> finish()));
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MaplePanel.floating(g, px, py, pw, ph, tiny ? 12 : 14, t);
        int cx = width / 2;
        int y = py + (tiny ? 10 : 16);
        if (showBrandText) {
            MapleUi.brand(g, (width - MapleUi.brandWidth(font, brandSize)) / 2, y, brandSize, t);
        } else {
            MapleUi.mark(g, cx - Brand.markWidth(brandSize) / 2, y, brandSize, t);
        }
        y += brandSize + (tiny ? 6 : 8);
        MaplePanel.divider(g, px + innerPad, y, pw - innerPad * 2, t);
        y += tiny ? 6 : 8;

        int textW = Math.max(80, pw - innerPad * 2);
        MapleUi.centeredHeading(g, font, MapleUi.fit(font, "WELCOME TO MAPLE", textW, MapleUi::heading), cx, y, t.text);
        y += 14;

        for (String line : primaryLines) {
            if (y + 10 > btnY - 4) break;
            MapleUi.centered(g, font, line, cx, y, t.text);
            y += 11;
        }
        if (!subLines.isEmpty()) {
            y += 4;
            for (String line : subLines) {
                if (y + 9 > btnY - 4) break;
                MapleUi.centeredSmall(g, font, line, cx, y, t.muted);
                y += 10;
            }
        }
    }

    private void finish() {
        config().put("onboarding.complete", "true");
        Screen target = (parent == null || parent.getClass() == TitleScreen.class) ? new MapleTitleScreen() : parent;
        minecraft.setScreen(target);
    }

    @Override public void onClose() { finish(); }
}
