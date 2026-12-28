package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.ui.WelcomePage;
import dev.mapleclient.legacy.hud.LegacyModContext;
import net.minecraft.client.gui.screen.TitleScreen;

/** Shown once per game folder, until the player leaves it. {@link WelcomePage} says what is on it. */
public final class MapleLegacyWelcomeScreen extends LegacyTitlePage {
    private final MapleConfig config = LegacyModContext.INSTANCE.config();
    private WelcomePage page;

    @Override void lay() {
        page = new WelcomePage(width, height, "Press Right Shift while you play to arrange what is on your screen and to open the mods.", LegacyCanvas.shared());
        for (int i = 0; i < WelcomePage.PARTS; i++) {
            final int part = i;
            spots.add(new Spot(page.part(i), () -> press(part)));
        }
    }

    private void press(int part) {
        if (WelcomePage.choose(config, part)) return;
        WelcomePage.done(config);
        client.setScreen(new TitleScreen());
        if (part == WelcomePage.MODS) client.setScreen(new MapleLegacyModsScreen(client.currentScreen));
    }

    @Override public void render(int mouseX, int mouseY, float partialTicks) {
        background(mouseX, mouseY, partialTicks);
        fill(0, 0, width, height, 0x59000000);
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        page.draw(canvas, canvas, config, states(mouseX, mouseY));
        Rect leaf = page.leaf;
        canvas.texture(LegacyCanvas.MARK_HANDLE, leaf.x(), leaf.y(), leaf.w(), leaf.h(), 0xFFFFFFFF);
        canvas.end();
    }
}
