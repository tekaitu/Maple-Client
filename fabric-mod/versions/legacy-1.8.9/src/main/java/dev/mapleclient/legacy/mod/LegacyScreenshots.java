package dev.mapleclient.legacy.mod;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.screenshot.ScreenshotToolsMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Formatting;
import org.apache.logging.log4j.LogManager;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.File;

/** Screenshot Tools in this version's chat. */
final class LegacyScreenshots {
    private LegacyScreenshots() { }

    /** A button of ours. As its own class it can't be confused with an event sent by a server. */
    private static final class Click extends ClickEvent {
        final ScreenshotToolsMod.Action action;
        final File file;

        Click(ScreenshotToolsMod.Action action, File file) {
            super(Action.OPEN_FILE, file.getAbsolutePath());
            this.action = action;
            this.file = file;
        }
    }

    /** The game's message about a saved screenshot, with the buttons behind it. A message about a failure stays as it is. */
    static Text saved(ScreenshotToolsMod mod, MapleConfig config, Text message) {
        File file = file(message);
        if (file == null) return message;
        if (mod.copiesAtOnce(config)) copy(file);
        Text line = new LiteralText("").append(message);
        for (ScreenshotToolsMod.Action action : mod.buttons(config)) line.append(" ").append(button(action, file));
        return line;
    }

    private static File file(Text message) {
        if (!(message instanceof TranslatableText) || !"screenshot.success".equals(((TranslatableText) message).getKey())) return null;
        Object name = ((TranslatableText) message).getArgs()[0];
        ClickEvent event = name instanceof Text ? ((Text) name).getStyle().getClickEvent() : null;
        return event == null ? null : new File(event.getValue());
    }

    private static Text button(ScreenshotToolsMod.Action action, File file) {
        Text button = new LiteralText("[" + action.label + "]");
        boolean deletes = action == ScreenshotToolsMod.Action.ASK || action == ScreenshotToolsMod.Action.DELETE;
        // The game opens files and folders by itself.
        ClickEvent click = action == ScreenshotToolsMod.Action.FOLDER ? new ClickEvent(ClickEvent.Action.OPEN_FILE, file.getParentFile().getAbsolutePath()) : new Click(action, file);
        button.getStyle().setFormatting(deletes ? Formatting.RED : Formatting.GOLD).setClickEvent(click)
            .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new LiteralText(action.hint)));
        return button;
    }

    /** Whether this part of the chat was one of our buttons; then its work is done or under way. */
    static boolean clicked(Text part) {
        ClickEvent event = part == null ? null : part.getStyle().getClickEvent();
        if (!(event instanceof Click)) return false;
        File file = ((Click) event).file;
        switch (((Click) event).action) {
            case COPY: copy(file); break;
            case ASK: say(new LiteralText("Delete " + file.getName() + " for good? ").append(button(ScreenshotToolsMod.Action.DELETE, file))); break;
            default: say(new LiteralText(ScreenshotToolsMod.delete(file)));
        }
        return true;
    }

    private static void say(Text text) { MinecraftClient.getInstance().inGameHud.getChatHud().addMessage(text); }

    /** Reading the picture and handing it over can take a moment, so the game does not wait for it. */
    private static void copy(final File file) {
        Thread thread = new Thread("Maple screenshot copy") {
            @Override public void run() {
                String result;
                try {
                    BufferedImage image = ImageIO.read(file);
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Picture(image), null);
                    result = "Copied " + file.getName() + ".";
                } catch (Exception error) {
                    LogManager.getLogger("Maple").warn("The screenshot could not be copied", error);
                    result = file.isFile() ? file.getName() + " could not be copied." : file.getName() + " is gone.";
                }
                final Text text = new LiteralText(result);
                MinecraftClient.getInstance().submit(new Runnable() { @Override public void run() { say(text); } });
            }
        };
        thread.setDaemon(true);
        thread.start();
    }

    private static final class Picture implements Transferable {
        private final Image image;

        Picture(Image image) {
            if (image == null) throw new IllegalArgumentException("not a picture");
            this.image = image;
        }

        @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[] {DataFlavor.imageFlavor}; }
        @Override public boolean isDataFlavorSupported(DataFlavor flavor) { return DataFlavor.imageFlavor.equals(flavor); }
        @Override public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor);
            return image;
        }
    }
}
