package dev.mapleclient.client.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A field for text of several lines. The game has one of its own since 1.19.1; typing, selecting and the clipboard work as in its books. */
public final class PlainTextArea extends AbstractWidget {
    private static final int LINE = 9, PADDING = 4, SELECTED = 0x803B82F6;
    private record Line(int start, int end) { }

    private final Font font;
    private final int color;
    private final List<Line> lines = new ArrayList<>();
    private final TextFieldHelper edit;
    private String value = "";
    private int limit = Integer.MAX_VALUE, first;
    private Consumer<String> listener = text -> { };

    public PlainTextArea(Font font, int x, int y, int width, int height, Component narration, int color) {
        super(x, y, width, height, narration);
        this.font = font;
        this.color = color;
        Minecraft mc = Minecraft.getInstance();
        edit = new TextFieldHelper(() -> value, this::change, TextFieldHelper.createClipboardGetter(mc), TextFieldHelper.createClipboardSetter(mc), text -> text.length() <= limit);
        wrap();
    }

    public void setCharacterLimit(int most) { limit = most; }
    public void setValueListener(Consumer<String> listener) { this.listener = listener; }

    public void setValue(String text) {
        value = text.length() > limit ? text.substring(0, limit) : text;
        wrap();
        edit.setCursorToEnd();
        show();
    }

    private void change(String text) {
        value = text;
        wrap();
        listener.accept(text);
    }

    private void wrap() {
        lines.clear();
        font.getSplitter().splitLines(value, width - 2 * PADDING, Style.EMPTY, false, (style, start, end) -> lines.add(new Line(start, end)));
        if (value.isEmpty() || value.endsWith("\n")) lines.add(new Line(value.length(), value.length()));
    }

    private int visible() { return Math.max(1, (height - 2 * PADDING) / LINE); }

    /** Scrolls to the line with the cursor. */
    private void show() {
        int line = lineOf(edit.getCursorPos());
        first = Mth.clamp(first, Math.max(0, line - visible() + 1), line);
    }

    private int lineOf(int index) {
        for (int i = lines.size() - 1; i > 0; i--) if (index >= lines.get(i).start) return i;
        return 0;
    }

    private int widthTo(int line, int index) { return font.width(value.substring(lines.get(line).start, Mth.clamp(index, lines.get(line).start, lines.get(line).end))); }

    /** The place in the text nearest to {@code left} units into a line. */
    private int indexAt(int line, double left) {
        Line at = lines.get(Mth.clamp(line, 0, lines.size() - 1));
        String text = value.substring(at.start, at.end);
        int index = font.plainSubstrByWidth(text, (int) Math.max(0, left)).length();
        if (index < text.length() && left - font.width(text.substring(0, index)) > font.width(text.substring(index, index + 1)) / 2f) index++;
        return at.start + index;
    }

    /** The screen knows which of its fields has the keyboard. */
    @Override public boolean isFocused() {
        Screen screen = Minecraft.getInstance().screen;
        return screen != null && screen.getFocused() == this;
    }

    @Override public void renderButton(PoseStack pose, int mouseX, int mouseY, float delta) {
        int left = x + PADDING, top = y + PADDING, cursor = edit.getCursorPos(), from = Math.min(cursor, edit.getSelectionPos()), to = Math.max(cursor, edit.getSelectionPos());
        boolean typing = isFocused();
        for (int i = first; i < Math.min(lines.size(), first + visible()); i++) {
            Line line = lines.get(i);
            int at = top + (i - first) * LINE;
            if (typing && from < to && from <= line.end && to > line.start) GuiComponent.fill(pose, left + widthTo(i, from), at - 1, left + widthTo(i, to) + 1, at + LINE - 1, SELECTED);
            font.draw(pose, value.substring(line.start, line.end), left, at, color);
        }
        int line = lineOf(cursor);
        if (!typing || line < first || line >= first + visible() || System.currentTimeMillis() / 500 % 2 != 0) return;
        int at = top + (line - first) * LINE, place = left + widthTo(line, cursor);
        GuiComponent.fill(pose, place, at - 1, place + 1, at + LINE - 1, color);
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !isMouseOver(mouseX, mouseY)) return false;
        edit.setCursorPos(under(mouseX, mouseY), Screen.hasShiftDown());
        return true;
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button != 0) return false;
        edit.setCursorPos(under(mouseX, mouseY), true);
        show();
        return true;
    }

    private int under(double mouseX, double mouseY) { return indexAt(first + (int) Math.floor((mouseY - y - PADDING) / LINE), mouseX - x - PADDING); }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double notches) {
        int before = first;
        first = Mth.clamp(first - (int) Math.signum(notches), 0, Math.max(0, lines.size() - visible()));
        return first != before;
    }

    @Override public boolean charTyped(char typed, int modifiers) {
        if (!isFocused() || !edit.charTyped(typed)) return false;
        show();
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (!isFocused()) return false;
        int cursor = edit.getCursorPos(), line = lineOf(cursor);
        boolean select = Screen.hasShiftDown(), done = true;
        switch (key) {
            case 257, 335 -> edit.insertText("\n");
            case 265 -> edit.setCursorPos(line == 0 ? 0 : indexAt(line - 1, widthTo(line, cursor)), select);
            case 264 -> edit.setCursorPos(line == lines.size() - 1 ? value.length() : indexAt(line + 1, widthTo(line, cursor)), select);
            case 268 -> edit.setCursorPos(lines.get(line).start, select);
            case 269 -> edit.setCursorPos(lines.get(line).end, select);
            default -> done = edit.keyPressed(key);
        }
        if (done) show();
        return done;
    }

    @Override public void playDownSound(SoundManager sounds) { }
    @Override public void updateNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
}
