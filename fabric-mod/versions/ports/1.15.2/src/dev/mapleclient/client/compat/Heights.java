package dev.mapleclient.client.compat;

import dev.mapleclient.client.mixin.WidgetHeight;
import net.minecraft.client.gui.components.AbstractWidget;

/** The height of a button that isn't Maple's own; the game keeps it to itself before 1.16. */
public final class Heights {
    private Heights() { }

    public static int of(AbstractWidget widget) { return ((WidgetHeight) widget).maple$height(); }
}
