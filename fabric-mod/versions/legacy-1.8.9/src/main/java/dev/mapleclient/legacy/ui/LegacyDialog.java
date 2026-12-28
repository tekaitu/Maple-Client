package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.core.ui.Dialog;
import dev.mapleclient.legacy.hud.LegacyModContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

/** One of the game's small pages as a dialog in Maple's look: its title, its text, its own fields and buttons. What they do stays the game's. */
public final class LegacyDialog {
    /** A screen that can be a dialog. */
    public interface Page {
        /** Null while the page keeps Minecraft's look. */
        LegacyDialog maple$dialog();
        /** What Escape does, or null for nothing. */
        ButtonWidget maple$cancel();
        void maple$press(ButtonWidget button);
    }

    private final Dialog place;
    private final int width, height;
    private final List<String> lines;
    private final boolean colored;
    private final List<LegacyTextField> fields = new ArrayList<LegacyTextField>();
    private final Dialog.Role main;
    private final ButtonWidget[] buttons;

    /**
     * @param text    may have the game's colour codes, or be empty
     * @param buttons from the top, the last two side by side
     * @param main    what the last button is for
     */
    public LegacyDialog(Screen screen, String title, String text, String[] labels, Dialog.Role main, ButtonWidget... buttons) {
        MinecraftClient client = MinecraftClient.getInstance();
        width = screen.width;
        height = screen.height;
        this.buttons = buttons;
        this.main = main;
        int room = Dialog.textWidth(width), most = Dialog.maxLines(height, labels.length, buttons.length);
        colored = text.indexOf('\u00a7') >= 0 || text.indexOf('\n') >= 0;
        List<String> all = text.isEmpty() ? new ArrayList<String>() : colored ? client.textRenderer.wrapLines(text, room) : TextFit.wrap(LegacyCanvas.shared(), text, room, most, TextStyle.BODY);
        lines = all.size() > most ? all.subList(0, most) : all;
        place = new Dialog(width, height, title, lines.size(), labels, buttons.length, LegacyCanvas.shared());
        for (int i = 0; i < buttons.length; i++) {
            Rect r = place.button(i);
            buttons[i].x = r.x();
            buttons[i].y = r.y();
            buttons[i].setWidth(r.w());
        }
    }

    /** False when the player keeps Minecraft's own menus. */
    public static boolean wanted() { return Appearance.titleScreen(LegacyModContext.INSTANCE.config()); }

    public static LegacyDialog of(Screen screen) { return screen instanceof Page ? ((Page) screen).maple$dialog() : null; }

    /** Puts a field that does the same in the place of one of the game's. Its text filter has to be set again. */
    public TextFieldWidget field(TextFieldWidget old) {
        LegacyTextField field = new LegacyTextField(old.getId(), place.field(fields.size()), old.getText(), old.getMaxLength(), old.isFocused());
        fields.add(field);
        return field;
    }

    public void render(MinecraftClient client, List<ButtonWidget> all, int mouseX, int mouseY) {
        MapleTheme theme = Appearance.theme(LegacyModContext.INSTANCE.config());
        if (client.world == null) LegacyBackdrop.draw(width, height);
        else client.currentScreen.renderBackground();
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        int focused = -1;
        for (int i = 0; i < fields.size(); i++) if (fields.get(i).isFocused()) focused = i;
        place.draw(canvas, canvas, focused, theme);
        for (LegacyTextField field : fields) field.draw(canvas, theme);
        if (!colored) for (int i = 0; i < lines.size(); i++) canvas.text(lines.get(i), TextStyle.BODY, place.textX(), place.textY(i), theme.text, false);
        canvas.end();
        if (colored) LegacyServerList.write(client, theme, () -> {
            for (int i = 0; i < lines.size(); i++) client.textRenderer.draw(lines.get(i), place.textX(), place.textY(i), theme.text);
        });
        for (ButtonWidget button : all) button.render(client, mouseX, mouseY);
    }

    void draw(LegacyCanvas canvas, ButtonWidget button, int height, Buttons.State state, MapleTheme theme) {
        Dialog.button(canvas, canvas, button.x, button.y, button.getWidth(), height, Formatting.strip(button.message),
            button == buttons[buttons.length - 1] ? main : Dialog.Role.OTHER, state, theme);
    }
}
