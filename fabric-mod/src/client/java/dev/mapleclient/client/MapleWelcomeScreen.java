package dev.mapleclient.client;

import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.client.render.SharpImages;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.core.ui.WelcomePage;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Shown once per game folder, until the player leaves it. {@link WelcomePage} says what is on it. */
public final class MapleWelcomeScreen extends MapleScreen {
    private final Part[] parts = new Part[WelcomePage.PARTS];
    private final Anim.Clock clock = new Anim.Clock();
    private WelcomePage page;

    public MapleWelcomeScreen(Screen parent) { super(Component.literal("Welcome to Maple"), parent); }

    @Override protected void init() {
        page = new WelcomePage(width, height, "Press Right Shift while you play to open the Maple menu.", McTextMetrics.INSTANCE);
        for (int i = 0; i < parts.length; i++) parts[i] = addRenderableWidget(new Part(i));
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        float time = clock.tick();
        var states = new Buttons.State[parts.length];
        for (int i = 0; i < parts.length; i++) {
            Part part = parts[i];
            part.hover = Motion.approach(part.hover, part.isHoveredOrFocused() ? 1f : 0f, time, 18f);
            states[i] = new Buttons.State(true, part.isFocused(), false, part.hover, 0f, 0f);
        }
        page.draw(McCanvas.of(g), McTextMetrics.INSTANCE, config(), states);
        SharpImages.logo(g, page.leaf.x(), page.leaf.y(), page.leaf.w(), 0xFFFFFFFF);
    }

    private void press(int part) {
        if (WelcomePage.choose(config(), part)) return;
        finish();
        if (part == WelcomePage.MODS) minecraft.setScreen(MapleMenus.mods(minecraft.screen));
    }

    private void finish() {
        WelcomePage.done(config());
        minecraft.setScreen(parent == null || parent.getClass() == TitleScreen.class ? new MapleTitleScreen() : parent);
    }

    @Override public void onClose() { finish(); }

    /** The page draws the part; this takes the clicks and the keys, and tells the narrator what it is. */
    private final class Part extends Button {
        private float hover;

        Part(int index) {
            this(index, page.part(index));
        }

        private Part(int index, Rect place) {
            super(place.x(), place.y(), place.w(), place.h(), Component.literal(WelcomePage.label(index)), b -> press(index), DEFAULT_NARRATION);
        }

        @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) { }
    }
}
