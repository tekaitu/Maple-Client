package dev.mapleclient.client;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.mod.ModernKeyBinds;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.module.ModsScreenModel;
import dev.mapleclient.core.profile.Profiles;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Maple's mods, their options, profiles, key binds and appearance, drawn by Maple-UI and driven by the logic every version shares. */
public final class MapleModsScreen extends MapleScreen {
    private final String place;
    /** Lives as long as the screen, so resizing the window or visiting the HUD editor returns to the same page. */
    private final ModsScreenModel model;
    private MapleUiNative.Session ui;
    private boolean minecraftFont;
    /** Right Shift closes the menu, unless it was held to type a capital letter. */
    private boolean shiftTapped;

    MapleModsScreen(Screen parent, String place) {
        super(Component.literal("Maple Mods"), parent);
        this.place = place;
        var game = Minecraft.getInstance();
        model = new ModsScreenModel(config(), List.of(), new Profiles(game.gameDirectory.toPath()), new ModernKeyBinds(), new ModsScreenModel.Host() {
            @Override public void editHud(String id) { game.setScreen(new HudEditorScreen(MapleModsScreen.this, id)); }
            @Override public void done() { onClose(); }
            @Override public String clipboard() { return game.keyboardHandler.getClipboard(); }
            @Override public void copy(String text) { game.keyboardHandler.setClipboard(text); }
        }).startAt(place);
    }

    @Override protected void init() {
        closeUi();
        Look.refresh(config()); // Texts are measured now, not when the first frame is drawn.
        minecraftFont = Appearance.minecraftFont(config());
        ui = MapleUiNative.createModsScreen(width, height, (float) minecraft.getWindow().getGuiScale(), theme());
        if (ui != null) model.attach(ui);
        // A screen can't be replaced while it is being set up.
        else minecraft.schedule(() -> { if (minecraft.screen == this) minecraft.setScreen(MapleMenus.fallback(parent, place)); });
    }

    private void closeUi() {
        model.attach(null);
        if (ui != null) ui.close();
        ui = null;
    }

    @Override public void removed() {
        closeUi();
        super.removed();
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        if (ui == null) return;
        // Every text was measured in the font the page was built with.
        if (minecraftFont != Appearance.minecraftFont(config())) init();
        ui.pointerMoved(mx, my);
        ui.frame();
        ui.draw(g, font, ui.render(mx, my), MapleModsScreen::drawPreview);
        model.drainEvents();
    }

    /** Draws a live widget in the preview of its mod, made smaller when it does not fit. */
    private static void drawPreview(GuiGraphics g, int id, float x, float y, float width, float height, int flags) {
        List<HudElement> elements = HudElementRegistry.all();
        if (id < 0 || id >= elements.size()) return;
        HudElement element = elements.get(id);
        float fit = Math.min(1f, Math.min(width / element.width(), height / element.height()));
        Canvas canvas = McCanvas.of(g);
        canvas.pushTransform(x + (width - element.width() * fit) / 2f, y + (height - element.height() * fit) / 2f, fit);
        element.render(canvas, 0, 0, 0f, ClientModContext.INSTANCE);
        canvas.popTransform();
    }

    // ---- input: while a key bind waits, the next key or mouse button is for it and not for the screen -------------------------

    @Override protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (model.listening()) {
            if (event.button() <= 1) model.stopListening(); else model.bind(ModernKeyBinds.mouse(event.button()));
            return true;
        }
        return ui != null && drained(ui.mouse(event.x(), event.y(), event.button(), true)) || super.onMouseClicked(event, doubleClick);
    }

    @Override protected boolean onMouseReleased(MouseButtonEvent event) {
        return ui != null && drained(ui.mouse(event.x(), event.y(), event.button(), false)) || super.onMouseReleased(event);
    }

    @Override protected boolean onMouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (ui == null) return super.onMouseDragged(event, dx, dy);
        ui.pointerMoved(event.x(), event.y());
        return drained(true);
    }

    @Override protected boolean onMouseScrolled(double x, double y, double h, double v) {
        return ui != null && drained(ui.scroll(x, y, h, v)) || super.onMouseScrolled(x, y, h, v);
    }

    @Override protected boolean onKeyPressed(KeyEvent event) {
        int key = event.key();
        if (model.listening()) {
            if (key == Keys.ESCAPE) model.stopListening();
            else if (key == Keys.BACKSPACE || key == Keys.DELETE) model.unbind();
            else if (key >= 0) model.bind(key);
            return true;
        }
        shiftTapped = key == Keys.RIGHT_SHIFT;
        if (ui != null && drained(ui.key(event, true)) || shiftTapped) return true;
        return super.onKeyPressed(event);
    }

    @Override protected boolean onKeyReleased(KeyEvent event) {
        if (shiftTapped && event.key() == Keys.RIGHT_SHIFT) {
            shiftTapped = false;
            closeAll();
            return true;
        }
        return ui != null && ui.key(event, false) || super.onKeyReleased(event);
    }

    @Override public boolean charTyped(CharacterEvent event) {
        shiftTapped = false;
        // Text that no field takes starts a search; only plain text input knows that.
        return ui != null && drained(ui.compositionCommit(event.codepointAsString()) || ui.text(event.codepointAsString())) || super.charTyped(event);
    }

    /** Applies what the player just did. */
    private boolean drained(boolean handled) {
        model.drainEvents();
        return handled;
    }

    @Override protected void updateNarrationState(NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (ui != null && !ui.narration().isBlank()) output.add(NarratedElementType.HINT, Component.literal(ui.narration()));
    }
}
