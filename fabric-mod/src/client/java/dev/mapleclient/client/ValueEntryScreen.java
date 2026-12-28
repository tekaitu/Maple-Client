package dev.mapleclient.client;

import dev.mapleclient.client.ui.MapleEditBox;
import dev.mapleclient.client.ui.MaplePopup;
import dev.mapleclient.client.ui.MapleTextField;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

import java.util.function.Consumer;

/**
 * Type an exact number for a slider option, or the words of a text option. Applies live to the screen behind it; "Done" keeps the value,
 * "Cancel" restores the original, and "Default" restores the default. Clamps out-of-range input cleanly.
 */
public final class ValueEntryScreen extends MaplePopup {
    private final String unit, original, defaultValue;
    private final int min, max;
    /** Null for a number. */
    private String hint;
    private final Consumer<String> onChange;
    private EditBox box;
    private boolean syncing;
    private int fieldW;

    public ValueEntryScreen(Screen parent, String label, String current, String defaultValue, int min, int max, String unit, Consumer<String> onChange) {
        super(parent, label);
        this.original = current;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.unit = unit == null ? "" : unit;
        this.onChange = onChange;
    }

    /** For a text option. */
    public static ValueEntryScreen text(Screen parent, dev.mapleclient.core.settings.Setting s, String current, Consumer<String> onChange) {
        ValueEntryScreen screen = new ValueEntryScreen(parent, s.label(), current, s.defaultValue(), 0, s.max(), "", onChange);
        screen.hint = s.hint();
        return screen;
    }

    /** The typed text as a number inside the option's range, or null while empty or incomplete. */
    static Integer parse(String text, int min, int max) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty() || t.equals("-")) return null;
        try {
            long v = Long.parseLong(t);
            return (int) Math.max(min, Math.min(max, v));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override protected void init() {
        place(Math.min(240, Math.max(176, width - 12)), TITLE + 40 + FOOTER);
        fieldW = hint != null ? panel.w() - PAD * 2 : Math.min(92, Math.max(60, panel.w() - PAD * 2 - (unit.isEmpty() ? 0 : 48)));
        String value = box == null ? original : box.getValue();
        box = new MapleEditBox(font, panel.x() + PAD + 6, panel.y() + TITLE + 7, Math.max(36, fieldW - 12), 9, title);
        box.setBordered(false);
        box.setTextShadow(false);
        box.setMaxLength(hint != null ? max : 6);
        if (hint == null) box.setFilter(s -> s.matches(min < 0 ? "-?\\d*" : "\\d*"));
        box.setValue(value);
        box.setResponder(v -> {
            if (syncing) return;
            if (hint != null) {
                onChange.accept(v);
                return;
            }
            Integer n = parse(v, min, max);
            if (n != null) onChange.accept(Integer.toString(n));
        });
        addRenderableWidget(box);
        setInitialFocus(box);
        addButtons(() -> onChange.accept(original), () -> {
            syncing = true;
            box.setValue(defaultValue);
            syncing = false;
            onChange.accept(defaultValue);
        });
    }

    @Override protected void drawContent(GuiGraphics g, MapleTheme t) {
        box.setTextColor(t.text);
        box.setTextColorUneditable(t.muted);
        int x = panel.x() + PAD, y = panel.y() + TITLE;
        MapleTextField.drawChrome(g, x, y, fieldW, 22, 6, box.isFocused(), t);
        if (!unit.isEmpty()) MapleUi.text(g, font, MapleUi.fitBody(font, unit, Math.max(16, panel.w() - PAD * 2 - fieldW - 8)), x + fieldW + 8, y + 6, t.muted, false);
        String range = hint != null ? hint : "Allowed: " + min + " to " + max + (unit.isEmpty() ? "" : " " + unit);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, range, panel.w() - PAD * 2), x, y + 28, t.muted, false);
    }
}
