package dev.mapleclient.client.compat;

import net.minecraft.SharedConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Typing, selecting and the clipboard for {@link PlainTextArea}. The game's own helper for its books can do this since 1.16. */
final class TextEditor {
    private final Supplier<String> text;
    private final Consumer<String> change;
    private final Predicate<String> allowed;
    private int cursor, other;

    TextEditor(Supplier<String> text, Consumer<String> change, Predicate<String> allowed) {
        this.text = text;
        this.change = change;
        this.allowed = allowed;
    }

    int getCursorPos() { return cursor; }
    int getSelectionPos() { return other; }
    void setCursorToEnd() { setCursorPos(text.get().length(), false); }

    void setCursorPos(int place, boolean select) {
        cursor = Mth.clamp(place, 0, text.get().length());
        if (!select) other = cursor;
    }

    boolean charTyped(char typed) {
        if (SharedConstants.isAllowedChatCharacter(typed)) insertText(Character.toString(typed));
        return true;
    }

    void insertText(String added) {
        String now = text.get();
        int from = Math.min(cursor, other), to = Math.max(cursor, other);
        String next = now.substring(0, from) + added + now.substring(to);
        if (!allowed.test(next)) return;
        change.accept(next);
        setCursorPos(from + added.length(), false);
    }

    boolean keyPressed(int key) {
        KeyboardHandler keyboard = Minecraft.getInstance().keyboardHandler;
        String now = text.get();
        if (Screen.isSelectAll(key)) {
            other = 0;
            cursor = now.length();
        } else if (Screen.isCopy(key)) keyboard.setClipboard(selected(now));
        else if (Screen.isPaste(key)) insertText(clean(keyboard.getClipboard()));
        else if (Screen.isCut(key)) {
            keyboard.setClipboard(selected(now));
            insertText("");
        } else if (key == 259 || key == 261) {
            if (cursor == other) other = step(now, key == 259 ? -1 : 1);
            insertText("");
        } else if (key == 263 || key == 262) {
            int way = key == 263 ? -1 : 1;
            boolean select = Screen.hasShiftDown();
            if (cursor != other && !select && !Screen.hasControlDown()) setCursorPos(way < 0 ? Math.min(cursor, other) : Math.max(cursor, other), false);
            else setCursorPos(step(now, way), select);
        } else return false;
        return true;
    }

    private String selected(String now) { return now.substring(Math.min(cursor, other), Math.max(cursor, other)); }

    /** One letter further, or with Control to the next word. */
    private int step(String now, int way) {
        int at = cursor;
        if (!Screen.hasControlDown()) return Mth.clamp(at + way, 0, now.length());
        if (way < 0) {
            while (at > 0 && Character.isWhitespace(now.charAt(at - 1))) at--;
            while (at > 0 && !Character.isWhitespace(now.charAt(at - 1))) at--;
        } else {
            while (at < now.length() && !Character.isWhitespace(now.charAt(at))) at++;
            while (at < now.length() && Character.isWhitespace(now.charAt(at))) at++;
        }
        return at;
    }

    private static String clean(String pasted) {
        StringBuilder out = new StringBuilder(pasted.length());
        for (char letter : pasted.toCharArray()) if (letter == '\n' || SharedConstants.isAllowedChatCharacter(letter)) out.append(letter);
        return out.toString();
    }
}
