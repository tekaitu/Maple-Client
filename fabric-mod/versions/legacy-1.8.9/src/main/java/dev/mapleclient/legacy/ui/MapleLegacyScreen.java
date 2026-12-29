package dev.mapleclient.legacy.ui;

import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.ui.UiClock;
import dev.mapleclient.core.ui.UiFrame;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * A Minecraft 1.8.9 screen whose content is one Maple-UI session. It owns what every such screen needs: the session's lifetime,
 * translating input, and drawing the frame. Subclasses create the session and act on what the player did.
 */
public abstract class MapleLegacyScreen extends Screen {
    final Screen parent;
    private final UiFrame frame = new UiFrame();
    private final UiClock clock = new UiClock();
    MapleUiNative.Session ui;
    /** Where the session's top-left corner is on the screen. */
    int originX, originY;
    private boolean shiftTapped;

    MapleLegacyScreen(Screen parent) { this.parent = parent; }

    /** Creates the session for the current screen size, or leaves {@link #ui} null when Maple-UI is unavailable. */
    abstract void open();

    /** Applies what the player did. May close the session by opening another screen. */
    abstract void drain();

    /** What the frame's live HUD widgets are drawn with; null when the screen has none. */
    LegacyCanvas.HostWidgets hostWidgets() { return null; }

    /** Draws what surrounds the session, in the session's coordinates. */
    void drawAround(LegacyCanvas canvas, int mouseX, int mouseY) { }

    @Override public final void init() {
        closeUi();
        Keyboard.enableRepeatEvents(true);
        LegacyCanvas.shared();
        open();
        clock.reset();
    }

    @Override public void removed() {
        closeUi();
        Keyboard.enableRepeatEvents(false);
        super.removed();
    }

    void closeUi() {
        if (ui == null) return;
        ui.close();
        ui = null;
    }

    /** Draws the current frame and handles what happened since the last one. */
    final void drawUi(int mouseX, int mouseY) {
        ui.pointerMoved(mouseX - originX, mouseY - originY);
        ui.frame(clock.step(System.nanoTime()));
        byte[] encoded = ui.render(mouseX - originX, mouseY - originY);
        try {
            frame.update(encoded);
        } catch (IllegalArgumentException malformed) {
            System.err.println("[Maple UI] Rejected a malformed frame: " + malformed.getMessage());
            return;
        }
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(originX, originY, hostWidgets());
        try {
            frame.draw(canvas);
            drawAround(canvas, mouseX - originX, mouseY - originY);
        } finally {
            canvas.end();
        }
        drain();
    }

    final void drawUnavailable(String heading) {
        String detail = "Maple's menu engine could not be loaded on this computer. The game itself is not affected.";
        centered(heading, height / 2 - 8, 0xFFFFFFFF);
        centered(detail, height / 2 + 6, 0xFFB9B9C5);
        centered("Press Escape to return", height / 2 + 22, 0xFF90909A);
    }

    private void centered(String text, int y, int color) {
        textRenderer.draw(text, (width - textRenderer.getStringWidth(text)) / 2, y, color);
    }

    final float guiScale() {
        float scaleX = Display.getWidth() / (float) Math.max(1, width);
        float scaleY = Display.getHeight() / (float) Math.max(1, height);
        return Math.max(1.0F, Math.min(scaleX, scaleY));
    }

    // ---- input ----------------------------------------------------------------------------------------------------

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        shiftTapped = false;
        if (ui != null && ui.mouse(mouseX - originX, mouseY - originY, button, true)) drain();
        else super.mouseClicked(mouseX, mouseY, button);
    }

    @Override protected void mouseReleased(int mouseX, int mouseY, int button) {
        if (ui != null && ui.mouse(mouseX - originX, mouseY - originY, button, false)) drain();
        else super.mouseReleased(mouseX, mouseY, button);
    }

    @Override public void handleMouse() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && ui != null) {
            double x = Mouse.getEventX() * width / (double) Math.max(1, client.width);
            double y = height - Mouse.getEventY() * height / (double) Math.max(1, client.height) - 1;
            // LWJGL 2 reports 120 per notch; Maple-UI counts notches.
            if (ui.scroll(x - originX, y - originY, 0, wheel / 120.0)) drain();
        }
        super.handleMouse();
    }

    @Override public void handleKeyboard() {
        super.handleKeyboard();
        if (Keyboard.getEventKeyState()) return;
        // Right Shift opens Maple and closes it again. It can also begin a capital letter, so only a tap on its own counts.
        if (shiftTapped && Keyboard.getEventKey() == Keyboard.KEY_RSHIFT) {
            shiftTapped = false;
            client.setScreen(client.world == null ? parent : null);
            return;
        }
        if (ui != null) {
            int key = LegacyKeys.toGlfw(Keyboard.getEventKey());
            if (key >= 0) ui.key(key, false, hasShiftDown(), hasControlDown(), hasAltDown());
        }
    }

    @Override protected void keyPressed(char typed, int keyCode) {
        shiftTapped = keyCode == Keyboard.KEY_RSHIFT && !Keyboard.isRepeatEvent();
        if (ui != null && (key(keyCode) | type(typed))) {
            drain();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) client.setScreen(parent);
    }

    private boolean key(int keyCode) {
        if (hasControlDown()) {
            if (keyCode == Keyboard.KEY_V) return ui.text(getClipboard());
            if (keyCode == Keyboard.KEY_C || keyCode == Keyboard.KEY_X) {
                String selection = ui.selectedText();
                if (selection != null) {
                    setClipboard(selection);
                    if (keyCode == Keyboard.KEY_X) ui.cutSelection();
                    return true;
                }
            }
        }
        int key = LegacyKeys.toGlfw(keyCode);
        return key >= 0 && ui.key(key, true, hasShiftDown(), hasControlDown(), hasAltDown());
    }

    private boolean type(char typed) {
        return typed >= ' ' && typed != 127 && typed != '\u00a7' && !hasControlDown() && ui.text(String.valueOf(typed));
    }
}
