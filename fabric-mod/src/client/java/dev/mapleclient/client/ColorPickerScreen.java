package dev.mapleclient.client;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleTextField;
import dev.mapleclient.client.ui.MapleEditBox;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * A free colour picker: a saturation/brightness square, a hue strip and a hex field. Changes apply live to the
 * screen behind it, "Done" keeps them and "Cancel" restores the original colour. Scales cleanly to compact windows.
 */
public final class ColorPickerScreen extends Screen {
    private static final int BAR_W = 14, COLS = 60, PAD = 12;

    private final Screen parent;
    private final String label, defaultHex;
    private final int original;
    private final Consumer<String> onChange;
    private float hue, sat, val;
    private EditBox hex;
    private boolean syncing;
    private int drag;   // 0 none, 1 square, 2 hue strip
    private int px, py, pw, ph, svX, svY, svW, svH, barX, fy;
    private long openedAt;
    private static final float POP_MS = 190f;

    public ColorPickerScreen(Screen parent, String label, String currentHex, String defaultHex, Consumer<String> onChange) {
        super(Component.literal(label));
        this.parent = parent;
        this.label = label;
        this.defaultHex = defaultHex;
        this.onChange = onChange;
        int rgb = Math.max(0, ColorValue.parse(currentHex));
        this.original = rgb;
        float[] hsv = ColorValue.toHsv(rgb);
        hue = hsv[0];
        sat = hsv[1];
        val = hsv[2];
    }

    private int rgb() { return ColorValue.fromHsv(hue, sat, val); }

    @Override protected void init() {
        if (openedAt == 0) openedAt = System.nanoTime();
        pw = Math.min(244, Math.max(176, width - 12));
        ph = Math.min(230, Math.max(146, height - 10));
        px = (width - pw) / 2;
        py = Math.max(4, (height - ph) / 2);

        int headerH = 26;
        int footerH = 30;
        int hexSectionH = 34;
        svH = Math.max(44, ph - headerH - 8 - hexSectionH - footerH - 8);
        svW = Math.max(96, pw - PAD * 2 - BAR_W - 10);
        svX = px + PAD;
        svY = py + headerH + 8;
        barX = svX + svW + 10;
        fy = svY + svH + 8;

        hex = new MapleEditBox(font, svX + 6, fy + 6, 62, 9, Component.literal("Hex colour"));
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
            sat = hsv[1];
            val = hsv[2];
            onChange.accept(ColorValue.hex(rgb()));
        });
        addRenderableWidget(hex);

        int by = py + ph - 28;
        int bw = (pw - PAD * 2 - 12) / 3;
        addRenderableWidget(MapleButton.of(px + PAD, by, bw, 20, Component.literal("Cancel"), b -> {
            onChange.accept(ColorValue.hex(original));
            onClose();
        }));
        addRenderableWidget(MapleButton.of(px + PAD + bw + 6, by, bw, 20, Component.literal("Default"), b -> {
            float[] hsv = ColorValue.toHsv(Math.max(0, ColorValue.parse(defaultHex)));
            hue = hsv[1] > 0.001f ? hsv[0] : hue;
            sat = hsv[1];
            val = hsv[2];
            changed();
        }));
        addRenderableWidget(MapleButton.primary(px + PAD + (bw + 6) * 2, by, pw - PAD * 2 - (bw + 6) * 2, 20, Component.literal("Done"), b -> onClose()));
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
        parent.render(g, -1, -1, delta);
        float p = dev.mapleclient.client.ui.Motion.progress(openedAt, POP_MS);
        float back = 1f + 2.70158f * (float) Math.pow(p - 1f, 3) + 1.70158f * (float) Math.pow(p - 1f, 2);
        float scale = 0.86f + 0.14f * back;
        g.fill(0, 0, width, height, (int) (0x88 * Math.min(1f, p * 1.6f)) << 24);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(px + pw / 2f, py + ph / 2f);
        pose.scale(scale, scale);
        pose.translate(-(px + pw / 2f), -(py + ph / 2f));

        MapleTheme t = MapleTheme.current(ClientModContext.INSTANCE.config());
        dev.mapleclient.client.ui.Look.refresh(ClientModContext.INSTANCE.config());
        int accentInk = t.light ? t.accent : t.accentLight;
        hex.setTextColor(t.text);
        hex.setTextColorUneditable(t.muted);

        MaplePanel.popup(g, px, py, pw, ph, 12, t);
        Gfx.fillRound(g, px + 1, py + 1, pw - 2, 25, 11, t.headerFill);
        MaplePanel.divider(g, px + 1, py + 26, pw - 2, t);
        MapleUi.headingText(g, font, MapleUi.fit(font, label.toUpperCase(Locale.ROOT), pw - PAD * 2, MapleUi::heading), px + PAD, py + 9, accentInk);

        // Saturation (left to right) and brightness (top to bottom) at the current hue.
        for (int i = 0; i < COLS; i++) {
            int x0 = svX + (i * svW) / COLS;
            int x1 = (i == COLS - 1) ? (svX + svW) : (svX + ((i + 1) * svW) / COLS);
            if (x1 <= x0) continue;
            float s = i / (float) (COLS - 1);
            g.fillGradient(x0, svY, x1, svY + svH, 0xFF000000 | ColorValue.fromHsv(hue, s, 1f), 0xFF000000);
        }
        Gfx.strokeRound(g, svX - 0.5f, svY - 0.5f, svW + 1, svH + 1, 2, 0.5f, t.border);
        int mxp = svX + Math.round(sat * (svW - 1));
        int myp = svY + Math.round((1 - val) * (svH - 1));
        Gfx.strokeRound(g, mxp - 4, myp - 4, 8, 8, 4, 1.2f, 0xFF000000);
        Gfx.strokeRound(g, mxp - 3, myp - 3, 6, 6, 3, 1f, 0xFFFFFFFF);

        // Hue strip.
        for (int i = 0; i < 6; i++) {
            int y0 = svY + (i * svH) / 6;
            int y1 = (i == 5) ? (svY + svH) : (svY + ((i + 1) * svH) / 6);
            g.fillGradient(barX, y0, barX + BAR_W, y1,
                0xFF000000 | ColorValue.fromHsv(i * 60f, 1, 1),
                0xFF000000 | ColorValue.fromHsv((i + 1) * 60f % 360f, 1, 1));
        }
        Gfx.strokeRound(g, barX - 0.5f, svY - 0.5f, BAR_W + 1, svH + 1, 2, 0.5f, t.border);
        int hy = svY + Math.round(hue / 360f * (svH - 1));
        Gfx.strokeRound(g, barX - 2, hy - 2, BAR_W + 4, 5, 2, 1f, 0xFFFFFFFF);

        // Hex field, and the old colour beside the new one.
        MapleTextField.drawChrome(g, svX, fy, 74, 20, 5, hex.isFocused(), t);
        int swX = svX + 82;
        int swPairW = Math.max(40, px + pw - PAD - swX);
        int swHalf = (swPairW - 2) / 2;
        Gfx.fillRound(g, swX, fy, swHalf, 20, 5, 0xFF000000 | original);
        Gfx.fillRound(g, swX + swHalf + 2, fy, swPairW - swHalf - 2, 20, 5, 0xFF000000 | rgb());
        Gfx.strokeRound(g, swX, fy, swPairW, 20, 5, 0.5f, t.border);
        MapleUi.smallText(g, font, "Old", swX + 4, fy + 22, t.muted, false);
        MapleUi.smallText(g, font, "New", swX + swHalf + 6, fy + 22, accentInk, false);

        super.render(g, mx, my, delta);
        pose.popMatrix();
    }

    private void pick(double mx, double my) {
        if (drag == 1) {
            sat = (float) Math.max(0, Math.min(1, (mx - svX) / Math.max(1, svW - 1)));
            val = 1f - (float) Math.max(0, Math.min(1, (my - svY) / Math.max(1, svH - 1)));
            changed();
        } else if (drag == 2) {
            hue = (float) Math.max(0, Math.min(1, (my - svY) / Math.max(1, svH - 1))) * 359.99f;
            changed();
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            double mx = event.x(), my = event.y();
            if (mx >= svX && mx < svX + svW && my >= svY && my < svY + svH) drag = 1;
            else if (mx >= barX - 2 && mx < barX + BAR_W + 2 && my >= svY && my < svY + svH) drag = 2;
            if (drag != 0) {
                setFocused(null);
                pick(mx, my);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (drag != 0) {
            pick(event.x(), event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        drag = 0;
        return super.mouseReleased(event);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == 257 && !hex.isFocused()) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
