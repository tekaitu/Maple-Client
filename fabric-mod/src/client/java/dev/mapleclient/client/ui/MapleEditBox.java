package dev.mapleclient.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A text field in Maple's font, whose hint follows the theme. The game draws hints in white with a shadow, which can't be read in light themes. */
public final class MapleEditBox extends EditBox {
    private String hint = "";

    public MapleEditBox(Font font, int x, int y, int w, int h, Component narration) { super(InputFont.of(font), x, y, w, h, narration); }

    @Override public void setHint(Component hint) { this.hint = hint.getString(); }

    @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderWidget(g, mouseX, mouseY, delta);
        if (hint.isEmpty() || !isVisible() || isFocused() || !getValue().isEmpty()) return;
        Font font = net.minecraft.client.Minecraft.getInstance().font;
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, hint, getInnerWidth()), getX(), getY(), Look.CURRENT.muted, false);
    }
}
