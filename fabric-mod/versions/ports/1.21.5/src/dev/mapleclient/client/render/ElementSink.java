package dev.mapleclient.client.render;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.MultiBufferSource;

/** What Maple needs of Minecraft's GUI graphics beyond its public methods. The mixin adds it to every {@code GuiGraphics}. */
public interface ElementSink {
    /** Where the interface collects its batches. */
    MultiBufferSource.BufferSource maple$buffers();

    /** The clip that is open now, or null. */
    ScreenRectangle maple$clip();
}
