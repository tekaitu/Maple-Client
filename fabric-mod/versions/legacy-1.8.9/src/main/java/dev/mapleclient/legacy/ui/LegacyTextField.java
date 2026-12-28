package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.legacy.mixin.TextFieldAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.util.Identifier;

/** The game's own text field in Maple's font. Typing, selecting and scrolling stay the game's; it measures its text with the font below. */
class LegacyTextField extends TextFieldWidget {
    private static final int INSET = 4;
    private static TextRenderer font;

    LegacyTextField(int id, Rect r, String text, int maxLength, boolean focused) {
        super(id, font(), r.x(), r.y(), r.w(), r.h());
        setMaxLength(maxLength);
        setText(text);
        setFocused(focused);
    }

    /** The text, the selection and the caret, inside what is already drawn. */
    void draw(LegacyCanvas canvas, MapleTheme theme) {
        String text = getText();
        int first = Math.min(((TextFieldAccessor) this).maple$first(), text.length());
        String shown = font().trimToWidth(text.substring(first), getInnerWidth());
        int left = x + INSET, top = y + 7;
        int caret = Math.max(0, Math.min(shown.length(), getCursor() - first)), other = Math.max(0, Math.min(shown.length(), getSelectionEnd() - first));
        if (caret != other)
            canvas.fill(left + width(canvas, shown, Math.min(caret, other)), top - 2, left + width(canvas, shown, Math.max(caret, other)), top + 10, Colors.withAlpha(theme.accent, 0x66));
        canvas.text(shown, TextStyle.BODY, left, top, theme.text, false);
        boolean inside = getCursor() >= first && getCursor() - first <= shown.length();
        if (isFocused() && inside && ((TextFieldAccessor) this).maple$ticks() / 6 % 2 == 0) {
            int at = left + width(canvas, shown, caret);
            canvas.fill(at, top - 1, at + 1, top + 9, theme.text);
        }
    }

    private static int width(LegacyCanvas canvas, String text, int end) { return canvas.width(text.substring(0, end), TextStyle.BODY); }

    private static TextRenderer font() {
        if (font == null) font = new Measure();
        return font;
    }

    /** Measures text as the canvas writes it. */
    private static final class Measure extends TextRenderer {
        Measure() { super(MinecraftClient.getInstance().options, new Identifier("textures/font/ascii.png"), MinecraftClient.getInstance().getTextureManager(), false); }

        @Override public int getStringWidth(String text) { return text == null ? 0 : LegacyCanvas.shared().width(text, TextStyle.BODY); }
        @Override public String trimToWidth(String text, int width) { return trimToWidth(text, width, false); }

        /** As much of the start of the text as fits, or of its end. */
        @Override public String trimToWidth(String text, int width, boolean fromEnd) {
            int length = text.length();
            while (length > 0 && getStringWidth(fromEnd ? text.substring(text.length() - length) : text.substring(0, length)) > width) length--;
            return fromEnd ? text.substring(text.length() - length) : text.substring(0, length);
        }
    }
}
