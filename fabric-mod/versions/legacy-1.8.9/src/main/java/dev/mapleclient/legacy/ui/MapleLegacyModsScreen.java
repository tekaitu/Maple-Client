package dev.mapleclient.legacy.ui;

import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.module.ModsScreenModel;
import dev.mapleclient.core.profile.Profiles;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Keyboard;

import java.util.Collections;
import java.util.List;

/** Maple's mods, their options and the appearance options on Minecraft 1.8.9, drawn by Maple-UI and driven by the shared logic. */
public final class MapleLegacyModsScreen extends MapleLegacyScreen {
    private final MapleConfig config = LegacyModContext.INSTANCE.config();
    /** Lives as long as the screen, so resizing the window or visiting the HUD editor returns to the same page. */
    private final ModsScreenModel model;

    /** Draws a live widget in the preview of its mod, made smaller when it does not fit. */
    private final LegacyCanvas.HostWidgets previews = new LegacyCanvas.HostWidgets() {
        @Override public void draw(LegacyCanvas canvas, int id, float x, float y, float width, float height, int flags) {
            List<HudElement> elements = HudElementRegistry.all();
            if (id >= elements.size()) return;
            HudElement element = elements.get(id);
            float fit = Math.min(1f, Math.min(width / element.width(), height / element.height()));
            canvas.pushTransform(x + (width - element.width() * fit) / 2f, y + (height - element.height() * fit) / 2f, fit);
            element.render(canvas, 0, 0, 0f, LegacyModContext.INSTANCE);
            canvas.popTransform();
        }
    };

    public MapleLegacyModsScreen(Screen parent) { this(parent, ""); }

    /** @param place see {@link ModsScreenModel#startAt} */
    public MapleLegacyModsScreen(Screen parent, String place) {
        super(parent);
        // "Blur" is for 1.21.11. Here the Menu Blur mod does that, for Minecraft's menus as well.
        model = new ModsScreenModel(config, Collections.singletonList("blur"), new Profiles(RuntimeEnvironment.gameDirectory()), new LegacyKeyBinds(), new ModsScreenModel.Host() {
            @Override public void editHud(String id) { client.setScreen(new MapleLegacyHudEditorScreen(MapleLegacyModsScreen.this, id)); }
            @Override public void done() { client.setScreen(MapleLegacyModsScreen.this.parent); }
            @Override public String clipboard() { return getClipboard(); }
            @Override public void copy(String text) { setClipboard(text); }
        }).startAt(place);
    }

    @Override LegacyCanvas.HostWidgets hostWidgets() { return previews; }

    @Override void open() {
        ui = MapleUiNative.createModsScreen(width, height, guiScale(), Appearance.theme(config), LegacyCanvas.shared());
        if (ui != null) model.attach(ui);
    }

    @Override void closeUi() {
        model.attach(null);
        super.closeUi();
    }

    @Override void drain() { model.drainEvents(); }

    // While a key bind waits, the next key or mouse button is for it and not for the screen.

    @Override protected void keyPressed(char typed, int keyCode) {
        if (!model.listening()) super.keyPressed(typed, keyCode);
        else if (keyCode == Keyboard.KEY_ESCAPE) model.stopListening();
        else if (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE) model.unbind();
        // Keys without a code of their own are numbered by their character, as in the game's Controls screen.
        else model.bind(keyCode == Keyboard.KEY_NONE ? typed + 256 : keyCode);
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (!model.listening()) super.mouseClicked(mouseX, mouseY, button);
        else if (button <= 1) model.stopListening();
        else model.bind(button - 100);
    }

    @Override public void render(int mouseX, int mouseY, float partialTicks) {
        if (client.world == null) LegacyBackdrop.draw(width, height);
        else {
            LegacyMods.blurBehindMenu();
            fill(0, 0, width, height, Appearance.theme(config).overlay);
        }
        if (ui == null) {
            drawUnavailable("The Mods screen is unavailable");
            return;
        }
        drawUi(mouseX, mouseY);
    }

    /** Previews such as FPS and the clock keep running. */
    @Override public boolean shouldPauseGame() { return false; }
}
