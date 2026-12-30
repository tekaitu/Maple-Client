package dev.mapleclient.client.compat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;

/** The game's text area without its frame and counter, in a colour of its own and without a shadow. Newer releases have settings for that. */
public final class PlainTextArea extends MultiLineEditBox {
    public final int color;

    public PlainTextArea(Font font, int x, int y, int width, int height, Component narration, int color) {
        super(font, x, y, width, height, Component.empty(), narration);
        this.color = color;
    }

    @Override protected void renderBackground(GuiGraphics graphics) { }
    @Override protected void renderDecorations(GuiGraphics graphics) { }
}
