package dev.mapleclient.client.compat;

import net.minecraft.network.chat.TextComponent;
import net.minecraft.resources.ResourceLocation;

/** A text in a font of its own. The style of a text can say so itself since 1.16. */
public final class FontText extends TextComponent {
    final ResourceLocation font;

    public FontText(String text, ResourceLocation font) {
        super(text);
        this.font = font;
    }

    @Override public TextComponent copy() { return new FontText(getText(), font); }
}
