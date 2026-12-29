package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mixin.TitleScreenAccessor;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.util.Identifier;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.List;

/**
 * A page over the moving title background, Maple's or Minecraft's, with places that can be pressed by mouse, or with Tab, the arrow keys and Enter.
 * It draws with {@link LegacyCanvas} only, so it works without Maple's menu engine.
 */
abstract class LegacyTitlePage extends TitleScreen {
    static class Spot {
        final Rect place;
        /** Null for a place that only shows something. */
        final Runnable action;
        private float hover, press;

        Spot(Rect place, Runnable action) {
            this.place = place;
            this.action = action;
        }
    }

    final List<Spot> spots = new ArrayList<Spot>();
    /** What is open over the page and takes all input instead of {@link #spots}, or null. */
    List<Spot> over;
    private final Anim.Clock clock = new Anim.Clock();
    /** The place that Enter presses, or -1 until the player uses the keyboard. */
    private int focused = -1;
    private float time;

    /** Fills {@link #spots} for the current size of the screen. */
    abstract void lay();

    @Override public final void init() {
        super.init(); // Minecraft prepares its background here.
        buttons.clear();
        layAgain();
    }

    /** For a page whose content has changed. */
    final void layAgain() {
        spots.clear();
        open(null);
        lay();
    }

    /** Opens a small menu with these places over the page, or closes it. */
    final void open(List<Spot> places) {
        over = places;
        focused = -1;
    }

    final void background(int mouseX, int mouseY, float partialTicks) {
        MapleConfig config = LegacyModContext.INSTANCE.config();
        boolean scene = Appearance.titleBackground(config);
        if (!scene || !LegacyScene.covers()) ((TitleScreenAccessor) (TitleScreen) this).maple$panorama(mouseX, mouseY, partialTicks);
        if (scene) LegacyScene.draw(width, height, mouseX, mouseY, Appearance.animations(config));
        else LegacyScene.release();
    }

    /** How each of {@link #spots} looks now. Call once per frame, before {@link #statesOver}. */
    final Buttons.State[] states(int mouseX, int mouseY) {
        time = clock.tick();
        return states(spots, mouseX, mouseY);
    }

    final Buttons.State[] statesOver(int mouseX, int mouseY) { return states(over, mouseX, mouseY); }

    private Buttons.State[] states(List<Spot> spots, int mouseX, int mouseY) {
        boolean animated = Appearance.animations(LegacyModContext.INSTANCE.config());
        Spot pointed = at(mouseX, mouseY);
        int focused = spots == active() ? this.focused : -1;
        Buttons.State[] states = new Buttons.State[spots.size()];
        for (int i = 0; i < states.length; i++) {
            Spot spot = spots.get(i);
            float hover = spot == pointed || i == focused ? 1f : 0f, press = spot == pointed && Mouse.isButtonDown(0) ? 1f : 0f;
            spot.hover = animated ? Anim.approach(spot.hover, hover, time, 14f) : hover;
            spot.press = animated ? Anim.approach(spot.press, press, time, 22f) : press;
            states[i] = new Buttons.State(true, i == focused, false, spot.hover, spot.press, 0f);
        }
        return states;
    }

    /** The place under the pointer, else the one the keyboard is on, else null. */
    final Spot current(int mouseX, int mouseY) {
        Spot pointed = at(mouseX, mouseY);
        return pointed != null ? pointed : focused >= 0 ? active().get(focused) : null;
    }

    private List<Spot> active() { return over != null ? over : spots; }

    private Spot at(int x, int y) {
        for (Spot spot : active()) if (spot.action != null && spot.place.contains(x, y)) return spot;
        return null;
    }

    private void press(Spot spot) {
        client.getSoundManager().play(PositionedSoundInstance.master(new Identifier("gui.button.press"), 1f));
        spot.action.run();
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        Spot spot = button == 0 ? at(mouseX, mouseY) : null;
        focused = -1;
        if (spot != null) press(spot);
    }

    @Override protected void keyPressed(char typed, int keyCode) {
        int step = keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_TAB && hasShiftDown() ? -1
            : keyCode == Keyboard.KEY_DOWN || keyCode == Keyboard.KEY_TAB ? 1 : 0;
        List<Spot> spots = active();
        if (over != null && keyCode == Keyboard.KEY_ESCAPE) open(null);
        else if (step != 0) {
            for (int i = 0, next = focused < 0 && step < 0 ? 0 : focused; i < spots.size(); i++) {
                next = (next + step + spots.size()) % spots.size();
                if (spots.get(next).action == null) continue;
                focused = next;
                break;
            }
        }
        else if (focused >= 0 && (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER || keyCode == Keyboard.KEY_SPACE)) press(spots.get(focused));
    }
}
