package dev.mapleclient.client.render;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.GuiElementRenderState;

/** What Maple needs of Minecraft's GUI graphics beyond its public methods. The mixin adds it to every {@code GuiGraphics}. */
public interface ElementSink {
    /** Adds an element of our own to what is drawn this frame. */
    void maple$submit(GuiElementRenderState element);

    /** The clip that is open now, or null. */
    ScreenRectangle maple$clip();
}
