package dev.mapleclient.core.hud;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.GameAction;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Colors;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** WASD, mouse buttons and space with a press animation. Reads the player's real key bindings through the context, so rebinds are respected. */
public final class KeystrokesMod extends HudMod {
    private static final int KEY = 20, GAP = 2;
    public static final String MODERN = "Modern", MINECRAFT = "Minecraft";
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.choice("style", "Style", "Modern has rounded keys that fade; Minecraft has square keys like the game's own buttons.", MODERN, MODERN, MINECRAFT).group("Style"),
        Setting.color("pressed", "Pressed colour", "The colour a key lights up in while you hold it.", "#FFFFFF").group("Style"),
        Setting.toggle("mouse", "Mouse buttons", "Show left and right click.", true),
        Setting.toggle("space", "Space bar", "Show the jump key below the other keys.", true),
        Setting.slider("speed", "Animation speed", "How quickly a key lights up and fades.", 5, 1, 10, 1, "")));
    private static final GameAction[] ACTIONS = {GameAction.FORWARD, GameAction.LEFT, GameAction.BACK, GameAction.RIGHT, GameAction.ATTACK, GameAction.USE, GameAction.JUMP};

    private final float[] press = new float[ACTIONS.length];
    private final Anim.Clock clock = new Anim.Clock();

    public String id() { return "keystrokes"; }
    public String name() { return "Keystrokes"; }
    public String description() { return "Shows movement keys, jump and mouse buttons as you press them."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.KEYCAP; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected int baseWidth(ModContext m) { return KEY * 3 + GAP * 2; }
    @Override protected int baseHeight(ModContext m) {
        MapleConfig c = m.config();
        return KEY * 2 + GAP + (on(c, "mouse") ? GAP + 18 : 0) + (on(c, "space") ? GAP + 14 : 0);
    }
    @Override public String defaultAnchor() { return "BOTTOM_LEFT"; }
    @Override public int defaultX() { return 8; }
    @Override public int defaultY(int screenHeight) { return Math.max(8, screenHeight - height() - 8); }

    @Override protected void draw(Canvas g, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        MapleTheme t = MapleTheme.current(c);
        float dt = clock.tick();
        float rate = 8f + num(c, "speed") * 4f;
        boolean live = m.inWorld();
        for (int i = 0; i < press.length; i++) press[i] = Anim.approach(press[i], live && m.isActionDown(ACTIONS[i]) ? 1f : 0f, dt, rate);
        int w = baseWidth(m);
        int mid = x + KEY + GAP;
        key(g, m, mid, y, KEY, KEY, "W", press[0], c, t);
        int row2 = y + KEY + GAP;
        key(g, m, x, row2, KEY, KEY, "A", press[1], c, t);
        key(g, m, mid, row2, KEY, KEY, "S", press[2], c, t);
        key(g, m, mid + KEY + GAP, row2, KEY, KEY, "D", press[3], c, t);
        int next = row2 + KEY + GAP;
        if (on(c, "mouse")) {
            int half = (w - GAP) / 2;
            key(g, m, x, next, half, 18, "LMB", press[4], c, t);
            key(g, m, x + half + GAP, next, w - half - GAP, 18, "RMB", press[5], c, t);
            next += 18 + GAP;
        }
        if (on(c, "space")) key(g, m, x, next, w, 14, "SPACE", press[6], c, t);
    }

    private static void box(Canvas g, int x, int y, int w, int h, int r, int color) {
        if (r == 0) g.fill(x, y, x + w, y + h, color); else Shapes.fillRound(g, x, y, w, h, r, color);
    }

    private static float luminance(int argb) {
        return (0.2126f * ((argb >> 16) & 0xFF) + 0.7152f * ((argb >> 8) & 0xFF) + 0.0722f * (argb & 0xFF)) / 255f;
    }

    /** With the background on each key is a filled box; with it off only a pressed key is highlighted. */
    private void key(Canvas g, ModContext m, int x, int y, int w, int h, String label, float p, MapleConfig c, MapleTheme t) {
        boolean square = MINECRAFT.equals(opt(c, "style"));
        int r = square ? 0 : 5, pressed = HudColors.argb(opt(c, "pressed"));
        int base = backgroundColor(c, t);
        int lit = Colors.withAlpha(pressed, Math.round(255 * Math.max(p, 0f)));
        if (base != 0) box(g, x, y, w, h, r, base);
        if (p > 0.01f) box(g, x, y, w, h, r, lit);
        if (borderOn(c)) {
            int edge = Colors.mix(t.border, pressed, p);
            if (square) { g.fill(x, y, x + w, y + 1, edge); g.fill(x, y + h - 1, x + w, y + h, edge); g.fill(x, y, x + 1, y + h, edge); g.fill(x + w - 1, y, x + w, y + h, edge); }
            else Shapes.strokeRound(g, x, y, w, h, 5, 0.5f, edge);
        }
        // The label turns dark when the lit key is light, so it stays readable on any pressed colour.
        int ink = Colors.mix(0xFFFFFFFF, luminance(pressed) > 0.55f ? 0xFF000000 : 0xFFFFFFFF, Math.min(1f, p * 1.2f));
        int color = ink;
        g.text(label, TextStyle.HUD, x + (w - m.text().width(label, TextStyle.HUD)) / 2, y + (h - TextFit.LINE) / 2, color, shadowOn(c) && p < 0.5f);
    }
}
