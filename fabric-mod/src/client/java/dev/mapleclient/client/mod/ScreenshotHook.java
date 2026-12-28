package dev.mapleclient.client.mod;

import dev.mapleclient.core.screenshot.ScreenshotToolsMod;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;

import java.io.File;

/** Screenshot Tools in this version's chat. Copying is left out: this version runs Java without a clipboard for pictures. */
public final class ScreenshotHook {
    private ScreenshotHook() { }

    /** A button of ours. As its own class it can't be confused with an event sent by a server, and it never leaves this client. */
    private record Click(ScreenshotToolsMod.Action button, File file) implements ClickEvent {
        @Override public Action action() { return Action.OPEN_FILE; }
    }

    /** The game's message about a saved screenshot, with the buttons behind it. */
    public static Component saved(File file, Component message) {
        var config = ClientModContext.INSTANCE.config();
        var mod = PvpHooks.SCREENSHOTS;
        if (!mod.enabled(config)) return message;
        var line = Component.empty().append(message);
        for (var action : mod.buttons(config)) line.append(" ").append(button(action, file));
        return line;
    }

    private static Component button(ScreenshotToolsMod.Action action, File file) {
        boolean folder = action == ScreenshotToolsMod.Action.FOLDER;
        ClickEvent click = folder ? new ClickEvent.OpenFile(file.getAbsoluteFile().getParentFile()) : new Click(action, file);
        return Component.literal("[" + action.label + "]").withStyle(style -> style.withColor(folder ? ChatFormatting.GOLD : ChatFormatting.RED)
            .withClickEvent(click).withHoverEvent(new HoverEvent.ShowText(Component.literal(action.hint))));
    }

    /** Whether the clicked text was one of our buttons; then its work is done. */
    public static boolean clicked(Style style) {
        if (style == null || !(style.getClickEvent() instanceof Click click)) return false;
        var chat = Minecraft.getInstance().gui.getChat();
        if (click.button() == ScreenshotToolsMod.Action.ASK)
            chat.addMessage(Component.literal("Delete " + click.file().getName() + " for good? ").append(button(ScreenshotToolsMod.Action.DELETE, click.file())));
        else chat.addMessage(Component.literal(ScreenshotToolsMod.delete(click.file())));
        return true;
    }
}
