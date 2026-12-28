package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.core.ui.ServersPage;
import dev.mapleclient.legacy.hud.LegacyModContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.OptionButtonWidget;

/** Minecraft's own buttons in the pause menu, in Maple's look as on newer versions. What they do, and what other mods add, stays as it is. */
public final class LegacyPauseMenu {
    /** Of the button that opens the Maple Dashboard, and of Minecraft's "Back to Game". */
    public static final int MAPLE_ID = 2741;
    private static final int BACK_ID = 4;

    private LegacyPauseMenu() { }

    public static boolean restyled(ButtonWidget button) {
        Screen screen = MinecraftClient.getInstance().currentScreen;
        if (LegacyDialog.of(screen) != null) return button.getClass() == ButtonWidget.class || button.getClass() == OptionButtonWidget.class;
        return button.getClass() == ButtonWidget.class && restyled(screen);
    }

    public static boolean restyled(Screen screen) {
        return screen instanceof MapleLegacyServersScreen || screen instanceof GameMenuScreen && Appearance.pauseMenu(LegacyModContext.INSTANCE.config());
    }

    /** @return the new amount of {@code hover}, which goes from 0 to 1 while the pointer is on the button */
    public static float draw(ButtonWidget button, int height, boolean pointed, float hover, float seconds) {
        MapleConfig config = LegacyModContext.INSTANCE.config();
        float goal = pointed && button.active ? 1f : 0f;
        float shown = Appearance.animations(config) ? Anim.approach(hover, goal, seconds, 18f) : goal;
        int x = button.x, y = button.y, w = button.getWidth();
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        Buttons.State state = new Buttons.State(button.active, false, false, shown, 0f, 0f);
        LegacyDialog dialog = LegacyDialog.of(MinecraftClient.getInstance().currentScreen);
        if (dialog != null) {
            dialog.draw(canvas, button, height, state, Appearance.theme(config));
            canvas.end();
            return shown;
        }
        ServersPage.Action action = MinecraftClient.getInstance().currentScreen instanceof MapleLegacyServersScreen ? MapleLegacyServersScreen.action(button) : null;
        if (action != null) {
            ServersPage.button(canvas, canvas, x, y, w, height, action, button.message, state, Appearance.theme(config));
            canvas.end();
            return shown;
        }
        Buttons.Ink ink = Buttons.paint(canvas, x, y, w, height, Math.min(MapleDesignTokens.RADIUS_CONTROL, height * 0.34f),
            button.id == BACK_ID ? Buttons.Variant.PRIMARY : Buttons.Variant.SECONDARY,
            state, Appearance.theme(config));
        Buttons.label(canvas, canvas, x, y, w, height, button.message, -1, false, ink);
        if (button.id == MAPLE_ID) canvas.texture(LegacyCanvas.MARK_HANDLE, Math.max(x + 5, x + (w - canvas.width(button.message, TextStyle.BODY)) / 2 - 16), y + (height - 11) / 2f, 11, 11, 0xFFFFFFFF);
        canvas.end();
        return shown;
    }

    /** The name of the menu, around {@code x}. */
    public static void name(String text, int x, int y) {
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        canvas.text(text, TextStyle.HEADING, x - canvas.width(text, TextStyle.HEADING) / 2, y, 0xFFFFFFFF, false);
        canvas.end();
    }
}
