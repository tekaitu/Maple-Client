package dev.mapleclient.client.render;

import net.minecraft.client.gui.navigation.ScreenRectangle;

/** The game's list of open clips, which only tells its own classes what the current one is. */
public interface ClipStack {
    /** Null when nothing is clipped. */
    ScreenRectangle maple$top();
}
