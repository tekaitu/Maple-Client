package dev.mapleclient.client.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;

/** A click that copies a text. The game has one itself since 1.15. */
public final class CopyClick extends ClickEvent {
    public CopyClick(String text) { super(Action.SUGGEST_COMMAND, text); }

    /** Whether the clicked text was one of these; then its work is done. */
    public static boolean clicked(Style style) {
        if (style == null || !(style.getClickEvent() instanceof CopyClick click)) return false;
        Minecraft.getInstance().keyboardHandler.setClipboard(click.getValue());
        return true;
    }
}
