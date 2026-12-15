package dev.mapleclient.client;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Type an exact number for a slider option. Like the colour picker it applies live to the screen behind it, "Done" keeps the value,
 * "Cancel" puts the old one back and "Default" restores the option's default. Values outside the option's range are pulled into it.
 */
public final class ValueEntryScreen extends Screen {
    private static final int PW = 220, PH = 112;

    private final Screen parent;
    private final String label, unit, original, defaultValue;
    private final int min, max;
    private final Consumer<String> onChange;
    private EditBox box;
    private boolean syncing;
    private int px, py;

    public ValueEntryScreen(Screen parent, String label, String current, String defaultValue, int min, int max, String unit, Consumer<String> onChange) {
        super(Component.literal(label));
        this.parent = parent; this.label = label; this.original = current; this.defaultValue = defaultValue;
        this.min = min; this.max = max; this.unit = unit == null ? "" : unit; this.onChange = onChange;
    }

    /** The typed text as a number inside the option's range, or null while it is empty or not a number yet. */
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
        px = (width - PW) / 2; py = Math.max(4, (height - PH) / 2);
        box = new EditBox(font, px + 20, py + 42, 64, 10, Component.literal(label));
        box.setBordered(false);
        box.setTextShadow(false);
        box.setMaxLength(6);
        box.setFilter(s -> s.matches(min < 0 ? "-?\\d*" : "\\d*"));
        box.setValue(original);
        box.setResponder(v -> {
            if (syncing) return;
            Integer n = parse(v, min, max);
            if (n != null) onChange.accept(Integer.toString(n));
        });
        addRenderableWidget(box);
        setInitialFocus(box);
        int by = py + PH - 30, bw = (PW - 28 - 12) / 3;
        addRenderableWidget(MapleButton.of(px + 14, by, bw, 20, Component.literal("Cancel"), b -> { onChange.accept(original); onClose(); }));
        addRenderableWidget(MapleButton.of(px + 14 + bw + 6, by, bw, 20, Component.literal("Default"), b -> {
            syncing = true; box.setValue(defaultValue); syncing = false;
            onChange.accept(defaultValue);
        }));
        addRenderableWidget(MapleButton.primary(px + 14 + (bw + 6) * 2, by, bw, 20, Component.literal("Done"), b -> onClose()));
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
        dev.mapleclient.client.ui.MaplePanel.popup(g, px, py, PW, PH, 14, t);
        Gfx.fillRound(g, px + 1, py + 1, PW - 2, 26, 13, t.headerFill);
        dev.mapleclient.client.ui.MaplePanel.divider(g, px + 1, py + 27, PW - 2, t);
        MapleUi.headingText(g, font, label.toUpperCase(java.util.Locale.ROOT), px + 14, py + 10, accentInk);
        int fy = py + 36;
        dev.mapleclient.client.ui.MapleTextField.drawChrome(g, px + 14, fy, 78, 22, 5, box.isFocused(), t);
        MapleUi.text(g, font, unit, px + 100, fy + 6, t.muted, false);
        String range = "Allowed: " + min + " to " + max + (unit.isEmpty() ? "" : " " + unit);
        MapleUi.smallText(g, font, range, px + 14, fy + 28, t.muted, false);
        super.render(g, mx, my, delta);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == 257 || event.key() == 335) { onClose(); return true; }     // Enter / keypad Enter
        return super.keyPressed(event);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
