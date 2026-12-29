package dev.mapleclient.legacy.ui;

import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.compose.GameGuides;
import dev.mapleclient.core.compose.GameHud;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.hud.HudEditorModel;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.legacy.hud.LegacyModContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/** The Maple HUD editor on Minecraft 1.8.9: the same Maple-UI tree and the same shared logic as on current versions. */
public final class MapleLegacyHudEditorScreen extends MapleLegacyScreen {
    /** Maple-UI draws a widget's own frame; this flag tells that it is switched on. */
    private static final int WIDGET_ENABLED = 2;

    private final MapleConfig config = LegacyModContext.INSTANCE.config();
    private HudEditorModel model;
    private String selected;

    private final LegacyCanvas.HostWidgets widgets = new LegacyCanvas.HostWidgets() {
        @Override public void draw(LegacyCanvas canvas, int id, float x, float y, float width, float height, int flags) {
            List<HudElement> elements = HudElementRegistry.all();
            if (id >= elements.size()) return;
            elements.get(id).render(canvas, Math.round(x), Math.round(y), 0f, LegacyModContext.INSTANCE);
            if ((flags & WIDGET_ENABLED) == 0) Shapes.fillRound(canvas, x, y, width, height, 4, 0x52000000);
        }
    };

    public MapleLegacyHudEditorScreen(Screen parent) { this(parent, ""); }

    /** Opens the editor with one widget selected. */
    public MapleLegacyHudEditorScreen(Screen parent, String selectedId) {
        super(parent);
        selected = selectedId;
    }

    @Override LegacyCanvas.HostWidgets hostWidgets() { return widgets; }

    @Override void open() {
        // This version has no friends or cosmetics screen yet, so the toolbar does not offer them.
        ui = MapleUiNative.createHudEditor(width, height, guiScale(), selected, config, HudEditorModel.SETTINGS_SCREEN, Appearance.theme(config), LegacyCanvas.shared());
        if (ui == null) return;
        model = new HudEditorModel(config, selected, new HudEditorModel.Navigator() {
            @Override public void open(String destination) {
                if (destination.equals("done")) client.setScreen(parent);
                // The Mods screen has its own way to the editor, so going back and forth must not stack screens.
                else if (destination.equals("settings")) client.setScreen(parent instanceof MapleLegacyModsScreen ? parent : new MapleLegacyModsScreen(parent));
            }
        });
        model.attach(ui, width, height);
    }

    @Override void closeUi() {
        if (model != null) {
            selected = model.selectedId();
            model.attach(null, width, height);
        }
        super.closeUi();
    }

    @Override void drain() { model.drainEvents(); }

    @Override public void render(int mouseX, int mouseY, float partialTicks) {
        if (client.world == null) LegacyBackdrop.draw(width, height);
        else fill(0, 0, width, height, 0x22000000);
        if (ui == null) {
            drawUnavailable("The HUD editor is unavailable");
            return;
        }
        if (client.world != null) {
            LegacyCanvas.shared().begin(0, 0, null);
            GameGuides.draw(LegacyCanvas.shared(), LegacyModContext.INSTANCE, GameHud.LIVE, width, height);
            LegacyCanvas.shared().end();
        }
        model.resizeWidgets(width, height);
        if (ui.hudPopup() == 2) model.syncSettings();
        drawUi(mouseX, mouseY);
    }

    /** Widgets such as FPS and Speed keep updating while they are being arranged. */
    @Override public boolean shouldPauseGame() { return false; }
}
