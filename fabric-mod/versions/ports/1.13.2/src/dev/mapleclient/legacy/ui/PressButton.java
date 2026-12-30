package dev.mapleclient.legacy.ui;

import net.minecraft.client.gui.widget.ButtonWidget;

/** A button that knows what it does. Until 1.12 the screen was told which button was pressed. */
public final class PressButton extends ButtonWidget {
    private final Runnable action;

    public PressButton(int id, int x, int y, int width, int height, String label, Runnable action) {
        super(id, x, y, width, height, label);
        this.action = action;
    }

    @Override public void method_1826(double mouseX, double mouseY) {
        super.method_1826(mouseX, mouseY);
        action.run();
    }
}
