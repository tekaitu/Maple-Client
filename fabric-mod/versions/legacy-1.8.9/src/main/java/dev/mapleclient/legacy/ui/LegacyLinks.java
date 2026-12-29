package dev.mapleclient.legacy.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmChatLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Util;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.net.URI;

/** Opens pages that Maple's website names, always after Minecraft's own question whether to open the link. */
final class LegacyLinks {
    private LegacyLinks() { }

    /** Does nothing for an address that is not https. */
    static void open(Screen from, String url) {
        if (!url.startsWith("https://")) return;
        MinecraftClient client = MinecraftClient.getInstance();
        ConfirmChatLinkScreen question = new ConfirmChatLinkScreen((yes, id) -> {
            client.setScreen(from);
            if (yes) browse(url);
        }, url, 0, true);
        question.disableWarning(); // It is about links that other players send.
        client.setScreen(question);
    }

    private static void browse(String url) {
        if (linux(url)) return;
        try {
            java.awt.Desktop.getDesktop().browse(URI.create(url));
        } catch (Exception | LinkageError failed) {
            LogManager.getLogger("Maple").warn("Could not open {}: {}", url, failed.toString());
        }
    }

    /** Java's own way does nothing on many Linux desktops. False on other systems, and when the desktop can't do it. */
    static boolean linux(String target) {
        if (Util.getOperatingSystem() != Util.OperatingSystem.LINUX) return false;
        try {
            new ProcessBuilder("xdg-open", target).start();
            return true;
        } catch (IOException missing) {
            LogManager.getLogger("Maple").info("There is no xdg-open to show {} with", target);
            return false;
        }
    }
}
