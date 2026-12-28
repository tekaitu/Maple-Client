package dev.mapleclient.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;

/**
 * The font of Maple's text fields. The game's fields write and measure plain text, which is the pixel font. With this one plain text is
 * Maple's font, so the letters, the caret, the selection and clicks between letters all agree. It follows the player's choice of font.
 */
public final class InputFont {
    /** Every {@link Font} of the game has this, added by a mixin. */
    public interface Source { Font.Provider maple$glyphs(); }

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

    private static Font with(Font.Provider glyphs, FontDescription plain) {
        return new Font(new Font.Provider() {
            @Override public GlyphSource glyphs(FontDescription wanted) {
                return glyphs.glyphs(FontDescription.DEFAULT.equals(wanted) && !Look.MINECRAFT_FONT ? plain : wanted);
            }

            @Override public EffectGlyph effect() { return glyphs.effect(); }
        });
    }
}
