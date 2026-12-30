package dev.mapleclient.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/**
 * The font of Maple's text fields. The game's fields write and measure plain text, which is the pixel font. With this one plain text is
 * Maple's font, so the letters, the caret, the selection and clicks between letters all agree. It follows the player's choice of font.
 */
public final class InputFont {
    /** Every {@link Font} of the game has this, added by a mixin. */
    public interface Source { Function<ResourceLocation, FontSet> maple$glyphs(); }

    private static Font base, body, small;

    private InputFont() { }

    /** For a field with one line. */
    public static Font of(Font font) { return prepare(font) ? body : font; }

    /** For a field with several lines: the game puts them only nine units apart. */
    public static Font small(Font font) { return prepare(font) ? small : font; }

    private static boolean prepare(Font font) {
        if (font == base) return true;
        if (!((Object) font instanceof Source source)) return false;
        body = with(source.maple$glyphs(), MapleUi.UI_FONT_DESC);
        small = with(source.maple$glyphs(), MapleUi.UI_SMALL_DESC);
        base = font;
        return true;
    }

    private static Font with(Function<ResourceLocation, FontSet> glyphs, ResourceLocation plain) {
        return new Font(wanted -> glyphs.apply(Style.DEFAULT_FONT.equals(wanted) && !Look.MINECRAFT_FONT ? plain : wanted), false);
    }
}
