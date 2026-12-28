package dev.mapleclient.client.mixin;

import dev.mapleclient.client.ui.InputFont;
import net.minecraft.client.gui.Font;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets Maple's text fields use the game's glyphs with another font for plain text. */
@Mixin(Font.class)
public abstract class FontMixin implements InputFont.Source {
    @Shadow @Final Font.Provider provider;

    @Override public Font.Provider maple$glyphs() { return provider; }
}
