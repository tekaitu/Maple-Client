package dev.mapleclient.client.ui;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** A small panel over the screen it was opened from: a title, the content, and Cancel, Default and Done. Changes apply while it is open. */
public abstract class MaplePopup extends Screen {
    protected static final int PAD = 14, TITLE = 30, FOOTER = 34;
    private static final float POP_MS = 190f;

    protected final Screen parent;
    protected Rect panel;
    private long openedAt;

    protected MaplePopup(Screen parent, String title) {
        super(Component.literal(title));
        this.parent = parent;
    }

    protected final void place(int w, int h) { panel = new Rect((width - w) / 2, Math.max(4, (height - h) / 2), w, h); }

    protected final void addButtons(Runnable cancel, Runnable reset) {
        int gap = 6, w = (panel.w() - PAD * 2 - gap * 2) / 3, x = panel.x() + PAD, y = panel.bottom() - FOOTER + 6;
        addRenderableWidget(MapleButton.of(x, y, w, 20, Component.literal("Cancel"), b -> { cancel.run(); onClose(); }));
        addRenderableWidget(MapleButton.of(x + w + gap, y, w, 20, Component.literal("Default"), b -> reset.run()));
        addRenderableWidget(MapleButton.primary(x + (w + gap) * 2, y, panel.right() - PAD - x - (w + gap) * 2, 20, Component.literal("Done"), b -> onClose()));
    }

    /** The part between the title and the buttons. */
    protected abstract void drawContent(GuiGraphics g, MapleTheme t);

    @Override public final void renderBackground(GuiGraphics g, int mx, int my, float delta) { }

    @Override public final void render(GuiGraphics g, int mx, int my, float delta) {
        parent.render(g, -1, -1, delta);
        Look.refresh(ClientModContext.INSTANCE.config());
        MapleTheme t = Look.CURRENT;
        if (openedAt == 0) openedAt = System.nanoTime();
        float p = Motion.progress(openedAt, POP_MS);
        float back = 1f + 2.70158f * (float) Math.pow(p - 1f, 3) + 1.70158f * (float) Math.pow(p - 1f, 2);
        float scale = 0.86f + 0.14f * back, cx = panel.x() + panel.w() / 2f, cy = panel.y() + panel.h() / 2f;
        g.fill(0, 0, width, height, (int) (0x88 * Math.min(1f, p * 1.6f)) << 24);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.scale(scale, scale);
        pose.translate(-cx, -cy);
        MaplePanel.popup(g, panel.x(), panel.y(), panel.w(), panel.h(), 12, t);
        MapleUi.headingText(g, font, MapleUi.fit(font, title.getString(), panel.w() - PAD * 2, MapleUi::heading), panel.x() + PAD, panel.y() + 12, t.text);
        drawContent(g, t);
        super.render(g, mx, my, delta);
        pose.popMatrix();
    }

    @Override public void resize(int width, int height) {
        parent.resize(width, height);
        super.resize(width, height);
    }

    /** Enter is "Done", unless a button has the focus. */
    @Override public boolean keyPressed(KeyEvent event) {
        if ((event.key() == Keys.ENTER || event.key() == 335) && !(getFocused() instanceof MapleButton)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
