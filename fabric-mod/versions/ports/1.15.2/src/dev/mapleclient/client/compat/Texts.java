package dev.mapleclient.client.compat;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Texts on releases whose fonts know plain letters and the sixteen colours of the chat only. */
public final class Texts {
    /** The game with its fonts, added by a mixin. */
    public interface Fonts { Font maple$font(ResourceLocation name); }

    private Texts() { }

    public static Font font(ResourceLocation name) { return ((Fonts) Minecraft.getInstance()).maple$font(name); }

    /** The font this text is written in, where the page would use {@code plain}. */
    public static Font font(Font plain, Component text) { return text instanceof FontText own ? font(own.font) : plain; }

    public static int width(Font plain, Component text) { return font(plain, text).width(text.getColoredString()); }

    public static int width(Font plain, String text) { return plain.width(text); }

    /** The colour of the chat that is closest to this one. */
    public static ChatFormatting colour(int rgb) {
        ChatFormatting best = ChatFormatting.WHITE;
        int least = Integer.MAX_VALUE;
        for (ChatFormatting format : ChatFormatting.values()) {
            if (format.getColor() == null) continue;
            int other = format.getColor(), r = (other >> 16 & 255) - (rgb >> 16 & 255), g = (other >> 8 & 255) - (rgb >> 8 & 255), b = (other & 255) - (rgb & 255);
            int far = r * r + g * g + b * b;
            if (far < least) {
                least = far;
                best = format;
            }
        }
        return best;
    }
}
