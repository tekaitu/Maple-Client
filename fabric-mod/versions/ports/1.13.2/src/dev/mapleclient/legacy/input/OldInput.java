package dev.mapleclient.legacy.input;

import net.minecraft.client.MinecraftClient;

/** What a Maple screen is told, in the form it had until 1.12: whole units, and one call for a key and for the letter it writes. */
public interface OldInput {
    void clicked(int mouseX, int mouseY, int button);
    default void released(int mouseX, int mouseY, int button) { }
    /** For a key {@code typed} is 0, for a letter {@code keyCode} is; the letter comes second. */
    void pressed(char typed, int keyCode);

    static double pointerX() {
        MinecraftClient game = MinecraftClient.getInstance();
        return game.mouse.method_1603() * game.window.getScaledWidth() / Math.max(1, game.window.method_4480());
    }

    static double pointerY() {
        MinecraftClient game = MinecraftClient.getInstance();
        return game.mouse.method_1604() * game.window.getScaledHeight() / Math.max(1, game.window.method_4507());
    }
}
