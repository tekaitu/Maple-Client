package dev.mapleclient.client;

import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.client.mod.ClientModContext;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * A free colour picker: a saturation/brightness square, a hue strip and a hex field. No preset colours. Changes apply live to the
 * screen behind it (it is drawn underneath), "Done" keeps them and "Cancel" puts the old colour back.
 */
public final class ColorPickerScreen extends Screen {
    private static final int PW = 236, PH = 222, SV_W = 180, SV_H = 110, BAR_W = 14, COLS = 60;

    private final Screen parent;
    private final String label, defaultHex;
    private final int original;
    private final Consumer<String> onChange;
    private float hue, sat, val;
    private EditBox hex;
    private boolean syncing;
    private int drag;   // 0 none, 1 square, 2 hue strip
    private int px, py, svX, svY, barX;
    private long openedAt;
    private static final float POP_MS = 190f;

    public ColorPickerScreen(Screen parent, String label, String currentHex, String defaultHex, Consumer<String> onChange) {
        super(Component.literal(label));
        this.parent = parent; this.label = label; this.defaultHex = defaultHex; this.onChange = onChange;
        int rgb = Math.max(0, ColorValue.parse(currentHex));
        this.original = rgb;
        float[] hsv = ColorValue.toHsv(rgb);
        hue = hsv[0]; sat = hsv[1]; val = hsv[2];
    }

    private int rgb() { return ColorValue.fromHsv(hue, sat, val); }

    @Override protected void init() {
        if (openedAt == 0) openedAt = System.nanoTime();
        px = (width - PW) / 2; py = Math.max(4, (height - PH) / 2);
        svX = px + 14; svY = py + 32; barX = svX + SV_W + 12;
        int fy = svY + SV_H + 12;
        hex = new EditBox(font, svX + 6, fy + 5, 62, 10, Component.literal("Hex colour"));
        hex.setBordered(false);
        hex.setTextShadow(false);
        hex.setMaxLength(7);
        hex.setValue(ColorValue.hex(rgb()));
        hex.setResponder(v -> {
            if (syncing) return;
            String t = v.trim();
            if (t.length() == 6 && t.charAt(0) != '#') t = "#" + t;
            int parsed = t.length() == 7 && t.charAt(0) == '#' ? ColorValue.parse(t) : -1;
            if (parsed < 0) return;
            float[] hsv = ColorValue.toHsv(parsed);
            if (hsv[1] > 0.001f && hsv[2] > 0.001f) hue = hsv[0];
            sat = hsv[1]; val = hsv[2];
            onChange.accept(ColorValue.hex(rgb()));
        });
        addRenderableWidget(hex);
        int by = py + PH - 30, bw = (PW - 28 - 12) / 3;
        addRenderableWidget(MapleButton.of(px + 14, by, bw, 20, Component.literal("Cancel"), b -> { onChange.accept(ColorValue.hex(original)); onClose(); }));
        addRenderableWidget(MapleButton.of(px + 14 + bw + 6, by, bw, 20, Component.literal("Default"), b -> {
            float[] hsv = ColorValue.toHsv(Math.max(0, ColorValue.parse(defaultHex)));
            hue = hsv[1] > 0.001f ? hsv[0] : hue; sat = hsv[1]; val = hsv[2];
            changed();
        }));
        addRenderableWidget(MapleButton.primary(px + 14 + (bw + 6) * 2, by, bw, 20, Component.literal("Done"), b -> onClose()));
    }

    /** Writes the colour to the setting and the hex field. */
    private void changed() {
        int rgb = rgb();
        syncing = true;
        hex.setValue(ColorValue.hex(rgb));
        syncing = false;
        onChange.accept(ColorValue.hex(rgb));
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) { }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        parent.render(g, -1, -1, delta);                         // the screen behind, drawn once, so changes show live
        // The picker pops in: it grows from a little under full size with a small overshoot, while the screen behind dims.
        float p = Math.min(1f, (System.nanoTime() - openedAt) / (POP_MS * 1e6f));
        float back = 1f + 2.70158f * (float) Math.pow(p - 1f, 3) + 1.70158f * (float) Math.pow(p - 1f, 2);
        float scale = 0.86f + 0.14f * back;
        g.fill(0, 0, width, height, (int) (0x88 * Math.min(1f, p * 1.6f)) << 24);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(px + PW / 2f, py + PH / 2f);
        pose.scale(scale, scale);
        pose.translate(-(px + PW / 2f), -(py + PH / 2f));
        MapleTheme t = MapleTheme.current(ClientModContext.INSTANCE.config());
        dev.mapleclient.client.ui.Look.refresh(ClientModContext.INSTANCE.config());
        int accentInk = t.light ? t.accent : t.accentLight;
        hex.setTextColor(t.text);
        hex.setTextColorUneditable(t.muted);
        dev.mapleclient.client.ui.MaplePanel.popup(g, px, py, PW, PH, 14, t);
        Gfx.fillRound(g, px + 1, py + 1, PW - 2, 26, 13, t.headerFill);
        dev.mapleclient.client.ui.MaplePanel.divider(g, px + 1, py + 27, PW - 2, t);
        MapleUi.headingText(g, font, label.toUpperCase(java.util.Locale.ROOT), px + 14, py + 10, accentInk);

        // Saturation (left to right) and brightness (top to bottom) at the current hue.
        int colW = SV_W / COLS;
        for (int i = 0; i < COLS; i++) {
            float s = i / (float) (COLS - 1);
            g.fillGradient(svX + i * colW, svY, svX + (i + 1) * colW, svY + SV_H, 0xFF000000 | ColorValue.fromHsv(hue, s, 1f), 0xFF000000);
        }
        Gfx.strokeRound(g, svX - 0.5f, svY - 0.5f, SV_W + 1, SV_H + 1, 2, 0.5f, t.border);
        int mxp = svX + Math.round(sat * (SV_W - 1)), myp = svY + Math.round((1 - val) * (SV_H - 1));
        Gfx.strokeRound(g, mxp - 4, myp - 4, 8, 8, 4, 1.2f, 0xFF000000);
        Gfx.strokeRound(g, mxp - 3, myp - 3, 6, 6, 3, 1f, 0xFFFFFFFF);

        // Hue strip.
        int seg = SV_H / 6;
        for (int i = 0; i < 6; i++) {
            int y0 = svY + i * seg, y1 = i == 5 ? svY + SV_H : y0 + seg;
            g.fillGradient(barX, y0, barX + BAR_W, y1, 0xFF000000 | ColorValue.fromHsv(i * 60f, 1, 1), 0xFF000000 | ColorValue.fromHsv((i + 1) * 60f % 360f, 1, 1));
        }
        Gfx.strokeRound(g, barX - 0.5f, svY - 0.5f, BAR_W + 1, SV_H + 1, 2, 0.5f, t.border);
        int hy = svY + Math.round(hue / 360f * (SV_H - 1));
        Gfx.strokeRound(g, barX - 2, hy - 2, BAR_W + 4, 5, 2, 1f, 0xFFFFFFFF);

        // Hex field, and the old colour beside the new one.
        int fy = svY + SV_H + 12;
        dev.mapleclient.client.ui.MapleTextField.drawChrome(g, svX, fy, 74, 20, 5, hex.isFocused(), t);
        int sw = svX + 84;
        Gfx.fillRound(g, sw, fy, 28, 20, 5, 0xFF000000 | original);
        Gfx.fillRound(g, sw + 30, fy, 28, 20, 5, 0xFF000000 | rgb());
        Gfx.strokeRound(g, sw, fy, 58, 20, 5, 0.5f, t.border);
        MapleUi.smallText(g, font, "Old", sw + 4, fy + 24, t.muted, false);
        MapleUi.smallText(g, font, "New", sw + 34, fy + 24, accentInk, false);
        super.render(g, mx, my, delta);
        pose.popMatrix();
    }

    private void pick(double mx, double my) {
        if (drag == 1) {
            sat = (float) Math.max(0, Math.min(1, (mx - svX) / (SV_W - 1)));
            val = 1f - (float) Math.max(0, Math.min(1, (my - svY) / (SV_H - 1)));
            changed();
        } else if (drag == 2) {
            hue = (float) Math.max(0, Math.min(1, (my - svY) / (SV_H - 1))) * 359.99f;
            changed();
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            double mx = event.x(), my = event.y();
            if (mx >= svX && mx < svX + SV_W && my >= svY && my < svY + SV_H) drag = 1;
            else if (mx >= barX - 2 && mx < barX + BAR_W + 2 && my >= svY && my < svY + SV_H) drag = 2;
            if (drag != 0) { setFocused(null); pick(mx, my); return true; }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (drag != 0) { pick(event.x(), event.y()); return true; }
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) { drag = 0; return super.mouseReleased(event); }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == 257 && !hex.isFocused()) { onClose(); return true; }     // Enter
        return super.keyPressed(event);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
