package dev.mapleclient.client;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleTextField;
import dev.mapleclient.client.ui.MapleEditBox;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Type an exact number for a slider option, or the words of a text option. Applies live to the screen behind it; "Done" keeps the value,
 * "Cancel" restores the original, and "Default" restores the default. Clamps out-of-range input cleanly.
 */
public final class ValueEntryScreen extends Screen {
    private static final int PAD = 14;

    private final Screen parent;
    private final String label, unit, original, defaultValue;
    private final int min, max;
    /** Null for a number. */
    private String hint;
    private final Consumer<String> onChange;
    private EditBox box;
    private boolean syncing;
    private int px, py, pw, ph, fieldW;

    public ValueEntryScreen(Screen parent, String label, String current, String defaultValue, int min, int max, String unit, Consumer<String> onChange) {
        super(Component.literal(label));
        this.parent = parent;
        this.label = label;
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
        pw = Math.min(240, Math.max(176, width - 12));
        ph = Math.min(120, Math.max(106, height - 12));
        px = (width - pw) / 2;
        py = Math.max(4, (height - ph) / 2);
        fieldW = hint != null ? pw - PAD * 2 : Math.min(92, Math.max(60, pw - PAD * 2 - (unit.isEmpty() ? 0 : 48)));

        int fy = py + 35;
        box = new MapleEditBox(font, px + PAD + 6, fy + 7, Math.max(36, fieldW - 12), 9, Component.literal(label));
        box.setBordered(false);
        box.setTextShadow(false);
        box.setMaxLength(hint != null ? max : 6);
        if (hint == null) box.setFilter(s -> s.matches(min < 0 ? "-?\\d*" : "\\d*"));
        box.setValue(original);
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

        int by = py + ph - 28;
        int bw = (pw - PAD * 2 - 12) / 3;
        addRenderableWidget(MapleButton.of(px + PAD, by, bw, 20, Component.literal("Cancel"), b -> {
            onChange.accept(original);
            onClose();
        }));
        addRenderableWidget(MapleButton.of(px + PAD + bw + 6, by, bw, 20, Component.literal("Default"), b -> {
            syncing = true;
            box.setValue(defaultValue);
            syncing = false;
            onChange.accept(defaultValue);
        }));
        addRenderableWidget(MapleButton.primary(px + PAD + (bw + 6) * 2, by, pw - PAD * 2 - (bw + 6) * 2, 20, Component.literal("Done"), b -> onClose()));
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) { }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        parent.render(g, -1, -1, delta);
        g.fill(0, 0, width, height, 0x88000000);
        MapleTheme t = MapleTheme.current(ClientModContext.INSTANCE.config());
        dev.mapleclient.client.ui.Look.refresh(ClientModContext.INSTANCE.config());
        int accentInk = t.light ? t.accent : t.accentLight;
        box.setTextColor(t.text);
        box.setTextColorUneditable(t.muted);

        MaplePanel.popup(g, px, py, pw, ph, 12, t);
        Gfx.fillRound(g, px + 1, py + 1, pw - 2, 25, 11, t.headerFill);
        MaplePanel.divider(g, px + 1, py + 26, pw - 2, t);
        MapleUi.headingText(g, font, MapleUi.fit(font, label.toUpperCase(Locale.ROOT), pw - PAD * 2, MapleUi::heading), px + PAD, py + 9, accentInk);

        int fy = py + 35;
        MapleTextField.drawChrome(g, px + PAD, fy, fieldW, 22, 5, box.isFocused(), t);
        if (!unit.isEmpty()) {
            int ux = px + PAD + fieldW + 8;
            int uMaxW = Math.max(16, px + pw - PAD - ux);
            MapleUi.text(g, font, MapleUi.fitBody(font, unit, uMaxW), ux, fy + 6, t.muted, false);
        }
        String range = hint != null ? hint : "Allowed: " + min + " to " + max + (unit.isEmpty() ? "" : " " + unit);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, range, pw - PAD * 2), px + PAD, fy + 27, t.muted, false);
        super.render(g, mx, my, delta);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == 257 || event.key() == 335) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
