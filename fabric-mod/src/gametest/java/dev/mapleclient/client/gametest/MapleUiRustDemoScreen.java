package dev.mapleclient.client.gametest;

import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Test-only screen proving the separate Rust component tree can render and receive real Minecraft input. */
final class MapleUiRustDemoScreen extends MapleScreen {
    private MapleUiNative.Session session;

    MapleUiRustDemoScreen(Screen parent) { super(Component.literal("Maple UI Rust Prototype"), parent); }

    @Override protected void init() {
        if (session != null) session.close();
        super.init();
        session = MapleUiNative.create(width, height, (float) minecraft.getWindow().getGuiScale());
        if (session != null) {
            session.registerTexture(1,
                net.minecraft.resources.Identifier.fromNamespaceAndPath("maple_core", "textures/gui/maple-mark.png"),
                256, 256);
        }
    }

    @Override protected void drawSurfaces(GuiGraphics graphics, int mouseX, int mouseY, float delta, MapleTheme theme) {
        if (session == null) {
            MapleUi.headingText(graphics, font, "Maple UI native library unavailable", width / 2, height / 2 - 8, theme.text);
            MapleUi.centeredSmall(graphics, font, "Build Maple-UI and pass -PmapleUiNativeFile=<library>", width / 2, height / 2 + 8, theme.muted);
            return;
        }
        session.resizeIfNeeded(width, height, (float) minecraft.getWindow().getGuiScale());
        session.frame(delta);
        session.draw(graphics, font, session.render(mouseX, mouseY));
    }

    @Override protected boolean onMouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (session != null && session.mouse(event.x(), event.y(), event.button(), true)) return true;
        return super.onMouseClicked(event, doubleClick);
    }

    @Override protected boolean onMouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        if (session != null && session.mouse(event.x(), event.y(), event.button(), false)) return true;
        return super.onMouseReleased(event);
    }

    @Override protected boolean onMouseDragged(net.minecraft.client.input.MouseButtonEvent event, double deltaX, double deltaY) {
        if (session != null) {
            session.pointerMoved(event.x(), event.y());
            return true;
        }
        return super.onMouseDragged(event, deltaX, deltaY);
    }

    @Override protected boolean onMouseScrolled(double x, double y, double horizontal, double vertical) {
        return session != null && session.scroll(x, y, horizontal, vertical) || super.onMouseScrolled(x, y, horizontal, vertical);
    }

    @Override protected boolean onKeyPressed(net.minecraft.client.input.KeyEvent event) {
        if (session != null) {
            boolean handled = session.key(event, true);
            System.out.println("[maple-ui-native] key=" + event.key() + " handled=" + handled + " focused=" + session.focused());
            if (handled) return true;
        }
        return super.onKeyPressed(event);
    }

    @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return session != null && session.compositionCommit(event.codepointAsString()) || super.charTyped(event);
    }

    @Override protected void updateNarrationState(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (session != null && !session.narration().isBlank()) {
            output.add(net.minecraft.client.gui.narration.NarratedElementType.HINT, Component.literal(session.narration()));
        }
    }

    boolean nativeFocused() { return session != null && session.focused(); }
    boolean tabForTest(boolean shift) { return session != null && session.key(258, true, shift); }
    float scrollOffsetForTest() { return session == null ? 0.0f : session.scrollOffset(); }
    int nativeActivationCount() { return session == null ? 0 : session.activationCount(); }
    boolean hasNativeSession() { return session != null; }
    boolean typeTextForTest(String value) { return session != null && session.text(value); }
    boolean scrollForTest(double x, double y, double amount) { return session != null && session.scroll(x, y, 0.0, amount); }

    @Override public void removed() {
        if (session != null) {
            session.close();
            session = null;
        }
        super.removed();
    }
}
