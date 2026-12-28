package dev.mapleclient.client.ui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.core.ui.Dialog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** One of the game's small pages, such as the one that adds a server, as a dialog in Maple's look. Its fields and buttons stay the game's, and so does what they do. */
public final class ServerDialog {
    /** A screen that can be a dialog. Null while it keeps Minecraft's look. */
    public interface Page { ServerDialog maple$dialog(); }

    private static final int INSET = 6, TOP = 7;

    private final Dialog place;
    private final int width, height;
    private final List<FormattedCharSequence> lines;
    private final List<EditBox> fields;
    private final Dialog.Role main;
    private final List<? extends AbstractWidget> buttons;

    /**
     * @param text    null for none
     * @param buttons from the top, the last two side by side
     * @param main    what the last button is for
     */
    public ServerDialog(Screen screen, String title, Component text, List<String> labels, List<EditBox> fields, Dialog.Role main, List<? extends AbstractWidget> buttons) {
        width = screen.width;
        height = screen.height;
        this.fields = fields;
        this.main = main;
        this.buttons = buttons;
        int most = Dialog.maxLines(height, fields.size(), buttons.size());
        List<FormattedCharSequence> all = text == null ? List.of() : font().split(text, Dialog.textWidth(width));
        lines = all.size() > most ? all.subList(0, most) : all;
        place = new Dialog(width, height, title, lines.size(), labels.toArray(new String[0]), buttons.size(), McTextMetrics.INSTANCE);
        for (int i = 0; i < fields.size(); i++) {
            var r = place.field(i);
            EditBox field = fields.get(i);
            field.setBordered(false);
            field.setTextShadow(false);
            field.setX(r.x() + INSET);
            field.setY(r.y() + TOP);
            field.setWidth(r.w() - INSET * 2);
            field.setHeight(9);
        }
        for (int i = 0; i < buttons.size(); i++) {
            var r = place.button(i);
            AbstractWidget button = buttons.get(i);
            button.setX(r.x());
            button.setY(r.y());
            button.setWidth(r.w());
            button.setHeight(r.h());
        }
    }

    /** False when the player keeps Minecraft's own menus. */
    public static boolean wanted() { return Appearance.titleScreen(ClientModContext.INSTANCE.config()); }

    public static ServerDialog of(Screen screen) { return screen instanceof Page page ? page.maple$dialog() : null; }

    /** The font of the game with Maple's letters, so that a server's text keeps its colours. */
    private static Font font() { return InputFont.of(Minecraft.getInstance().font); }

    /** Everything behind the fields and the buttons. */
    public void drawBehind(GuiGraphics g) {
        Look.refresh(ClientModContext.INSTANCE.config());
        MapleTheme t = Look.CURRENT;
        if (Minecraft.getInstance().level == null) MapleAssetTextures.drawBackdrop(g, width, height);
        MapleUi.backdrop(g, width, height, t);
        int focused = -1;
        for (int i = 0; i < fields.size(); i++) {
            if (fields.get(i).isFocused()) focused = i;
            fields.get(i).setTextColor(t.text);
        }
        place.draw(McCanvas.of(g), McTextMetrics.INSTANCE, focused, t);
        for (int i = 0; i < lines.size(); i++) ServerListLook.readable(g, font(), lines.get(i), place.textX(), place.textY(i), t.text, t.popup);
    }

    public void drawButton(GuiGraphics g, AbstractWidget button, float hover) {
        Dialog.button(McCanvas.of(g), McTextMetrics.INSTANCE, button.getX(), button.getY(), button.getWidth(), button.getHeight(), button.getMessage().getString(),
            button == buttons.get(buttons.size() - 1) ? main : Dialog.Role.OTHER, new Buttons.State(button.active, button.isFocused(), false, hover, 0f, 0f), Look.CURRENT);
    }
}
