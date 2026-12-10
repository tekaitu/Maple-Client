package dev.cirrus.client;

import dev.cirrus.client.render.McCanvas;
import dev.cirrus.client.ui.*;
import dev.cirrus.core.anim.Anim;
import dev.cirrus.core.theme.CirrusTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.function.Supplier;

/**
 * Wardrobe: your character as it really is. The preview is drawn from the player's actual skin texture (and cape, if the account has
 * one), and the layer switches are the game's own skin options, so they change what other players see too.
 * <p>
 * Skins, capes and Maple cosmetics belong to the account and the Maple platform, not to this screen: nothing here picks, buys or
 * pretends to own anything. The page says where to change them.
 */
public final class WardrobeScreen extends CirrusScreen {
    private enum Scene {
        OVERWORLD("Overworld", 0xFF1D2B3C, 0xFF2C4631), NETHER("Nether", 0xFF260D0D, 0xFF4B1B13), END("The End", 0xFF120E22, 0xFF2B2344);
        final String label; final int top, bottom;
        Scene(String label, int top, int bottom) { this.label = label; this.top = top; this.bottom = bottom; }
    }

    private static Scene scene = Scene.OVERWORLD;
    private final Supplier<PlayerSkin> skin;
    private final Anim.Clock clock = new Anim.Clock();
    private boolean showBack;
    private float angle;                       // 0 = front, PI = back; the sprite is squeezed sideways between the two to look like a turn
    private double dragged;
    private int px, py, pw, ph, sceneX, sceneY, sceneW, sceneH;

    public WardrobeScreen(Screen parent) {
        super(Component.literal("Maple Wardrobe"), parent);
        Minecraft mc = Minecraft.getInstance();
        this.skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
    }

    @Override protected void init() {
        int m = compact() ? 8 : 12;
        margin = m;
        px = m; py = TopNavBar.reserve(height) + m;
        pw = Math.min(width - m * 2, 720); px = (width - pw) / 2;
        ph = height - py - m;
        TopNavBar.attach(this, TopNavBar.Tab.WARDROBE, parent, this::addRenderableWidget);

        int pad = compact() ? 8 : 12;
        int leftW = Math.max(120, Math.min(220, pw * 2 / 5));
        sceneX = px + pad; sceneY = py + pad + 16; sceneW = leftW - pad; sceneH = ph - pad * 2 - 16 - 24;
        // under the scene: turn around + where it is set
        int by = sceneY + sceneH + 4;
        addRenderableWidget(CirrusButton.of(sceneX, by, sceneW / 2 - 2, 20, Component.literal("Turn"), b -> showBack = !showBack));
        addRenderableWidget(CirrusButton.of(sceneX + sceneW / 2 + 2, by, sceneW - sceneW / 2 - 2, 20, Component.literal(scene.label), b -> {
            scene = Scene.values()[(scene.ordinal() + 1) % Scene.values().length];
            rebuildWidgets();
        }));

        int rx = px + leftW + pad, rw = pw - leftW - pad * 2;
        Minecraft mc = Minecraft.getInstance();
        int y = py + pad + 20;
        int cols = rw >= 250 ? 3 : 2, gap = 4, cw = (rw - gap * (cols - 1)) / cols;
        PlayerModelPart[] parts = PlayerModelPart.values();
        for (int i = 0; i < parts.length; i++) {
            PlayerModelPart part = parts[i];
            int cx = rx + (i % cols) * (cw + gap), cy = y + (i / cols) * 24;
            boolean on = mc.options.isModelPartEnabled(part);
            addRenderableWidget(CirrusButton.tab(cx, cy, cw, 20, Component.literal(label(part)), -1, on, b -> {
                mc.options.setModelPart(part, !mc.options.isModelPartEnabled(part));
                mc.options.save();
                rebuildWidgets();
            }));
        }
        int rows = (parts.length + cols - 1) / cols;
        int ay = y + rows * 24 + 2;
        int half = (rw - gap) / 2;
        addRenderableWidget(CirrusButton.of(rx, ay, half, 20, Component.literal("Show all"), b -> setAll(true)));
        addRenderableWidget(CirrusButton.of(rx + half + gap, ay, rw - half - gap, 20, Component.literal("Hide all"), b -> setAll(false)));
        noteY = ay + 30;
        noteX = rx; noteW = rw;
    }

    private int noteX, noteY, noteW;

    /** Turns the character around (used by the in-game screenshot test). */
    public void turnForTest() { showBack = true; }

    private void setAll(boolean on) {
        Minecraft mc = Minecraft.getInstance();
        for (PlayerModelPart part : PlayerModelPart.values()) mc.options.setModelPart(part, on);
        mc.options.save();
        rebuildWidgets();
    }

    private static String label(PlayerModelPart p) {
        return switch (p) {
            case CAPE -> "Cape";
            case JACKET -> "Jacket";
            case LEFT_SLEEVE -> "Left sleeve";
            case RIGHT_SLEEVE -> "Right sleeve";
            case LEFT_PANTS_LEG -> "Left pants";
            case RIGHT_PANTS_LEG -> "Right pants";
            case HAT -> "Hat";
        };
    }

    @Override protected boolean onMouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        if (event.x() >= sceneX && event.x() <= sceneX + sceneW && event.y() >= sceneY && event.y() <= sceneY + sceneH) {
            dragged += dx;
            if (Math.abs(dragged) > 28) { showBack = !showBack; dragged = 0; }
            return true;
        }
        return super.onMouseDragged(event, dx, dy);
    }

    @Override protected boolean onMouseReleased(net.minecraft.client.input.MouseButtonEvent event) { dragged = 0; return super.onMouseReleased(event); }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, CirrusTheme t) {
        CirrusUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 12;
        var canvas = McCanvas.of(g);
        int leftW = Math.max(120, Math.min(220, pw * 2 / 5));
        CirrusUi.headingText(g, font, "YOU", px + pad, py + pad, t.cyan);
        int rx = px + leftW + pad, rw = pw - leftW - pad * 2;
        CirrusUi.headingText(g, font, "SKIN LAYERS", rx, py + pad, t.cyan);
        canvas.fill(rx, py + pad + 14, rx + rw, py + pad + 15, t.border);
        canvas.fill(px + leftW, py + pad, px + leftW + 1, py + ph - pad, t.border);

        // the scene behind the character
        Scene sc = scene;
        int strips = Math.max(2, Math.min(24, sceneH / 6));
        for (int i = 0; i < strips; i++) {
            int y0 = sceneY + sceneH * i / strips, y1 = sceneY + sceneH * (i + 1) / strips;
            canvas.fill(sceneX, y0, sceneX + sceneW, y1, Gfx.mix(sc.top, sc.bottom, i / (float) (strips - 1)));
        }
        Gfx.strokeRound(g, sceneX, sceneY, sceneW, sceneH, 4, 0.5f, t.border);

        float dt = clock.tick();
        angle = Anim.approach(angle, showBack ? (float) Math.PI : 0f, dt, 9f);
        drawCharacter(g);

        // text under the layer switches
        int y = noteY;
        if (y + 40 < py + ph) {
            CirrusUi.text(g, font, "Skins and capes", rx, y, t.text, false);
            y += 13;
            for (String line : CirrusUi.wrapSmall(font, "Your skin and official cape come from your Minecraft account. Change them in the Maple launcher or on minecraft.net; the preview shows what the game has loaded. The switches above are the game's own skin options and also change what other players see.", noteW, 5)) {
                CirrusUi.smallText(g, font, line, rx, y, t.muted, false);
                y += 11;
            }
            y += 8;
        }
        var equipped = dev.cirrus.core.social.SocialData.equippedCosmetics();
        if (!equipped.isEmpty() && y + 30 < py + ph - pad) {
            // the platform has installed a real source: list exactly what it says is equipped
            CirrusUi.text(g, font, "Equipped Maple cosmetics", rx, y, t.text, false);
            y += 13;
            for (String name : equipped) {
                if (y + 12 > py + ph - pad) break;
                CirrusUi.smallText(g, font, name, rx, y, t.muted, false);
                y += 11;
            }
        } else if (y + 36 < py + ph - pad) {
            CirrusUi.text(g, font, "Maple cosmetics", rx, y, t.text, false);
            y += 13;
            for (String line : CirrusUi.wrapSmall(font, "Cosmetics and saved looks come from the Maple platform, which is not online yet. Nothing is listed here until it is, and nothing is shown as owned.", noteW, 4)) {
                CirrusUi.smallText(g, font, line, rx, y, t.muted, false);
                y += 11;
            }
        }
    }

    /** The character, from the skin's own texture: head, body, arms and legs with their outer layers, front or back. */
    private void drawCharacter(GuiGraphics g) {
        PlayerSkin s = skin.get();
        if (s == null) return;
        Minecraft mc = Minecraft.getInstance();
        Identifier tex = s.body().texturePath();
        boolean slim = s.model().toString().toLowerCase(java.util.Locale.ROOT).contains("slim");
        var cape = s.cape();
        int u = Math.max(1, Math.min((sceneH - 20) / 32, (sceneW - 8) / 20));   // GUI units per skin pixel
        int cx = sceneX + sceneW / 2, top = sceneY + Math.max(6, (sceneH - 32 * u) / 2 - 4);
        float cos = (float) Math.cos(angle);
        boolean back = cos < 0;
        float squeeze = Math.max(0.06f, Math.abs(cos));

        var floor = McCanvas.of(g);
        floor.fill(cx - 9 * u, top + 32 * u + 1, cx + 9 * u, top + 32 * u + 3, 0x55000000);

        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, 0f);
        pose.scale(squeeze, 1f);
        pose.translate(-cx, 0f);

        int aw = slim ? 3 : 4;
        boolean jacket = mc.options.isModelPartEnabled(PlayerModelPart.JACKET), hat = mc.options.isModelPartEnabled(PlayerModelPart.HAT);
        boolean sleeveL = mc.options.isModelPartEnabled(PlayerModelPart.LEFT_SLEEVE), sleeveR = mc.options.isModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE);
        boolean pantsL = mc.options.isModelPartEnabled(PlayerModelPart.LEFT_PANTS_LEG), pantsR = mc.options.isModelPartEnabled(PlayerModelPart.RIGHT_PANTS_LEG);
        boolean showCape = cape != null && mc.options.isModelPartEnabled(PlayerModelPart.CAPE);

        // legs (the character's right leg is on the viewer's left from the front, on the right from the back)
        int legY = top + 20 * u;
        part(g, tex, cx - 4 * u, legY, 4, 12, u, back ? 12 : 4, 20, pantsR ? back ? 12 : 4 : -1, 36);
        part(g, tex, cx, legY, 4, 12, u, back ? 28 : 20, 52, pantsL ? back ? 12 : 4 : -1, 52);
        // body
        part(g, tex, cx - 4 * u, top + 8 * u, 8, 12, u, back ? 32 : 20, 20, jacket ? back ? 32 : 20 : -1, 36);
        if (back && showCape) {
            Gfx.region(g, cape.texturePath(), cx - 5 * u, top + 8 * u, 10 * u, 16 * u, 1, 1, 10, 16, 64, 32, 0xFFFFFFFF);
        }
        // arms
        int armY = top + 8 * u;
        int rightU = back ? (slim ? 51 : 52) : 44, rightOver = back ? (slim ? 51 : 52) : 44;
        int leftU = back ? (slim ? 43 : 44) : 36, leftV = 52, leftOver = back ? (slim ? 59 : 60) : 52;
        int viewerLeftX = cx - 4 * u - aw * u, viewerRightX = cx + 4 * u;
        if (!back) {
            part(g, tex, viewerLeftX, armY, aw, 12, u, rightU, 20, sleeveR ? rightOver : -1, 36);
            part(g, tex, viewerRightX, armY, aw, 12, u, leftU, leftV, sleeveL ? leftOver : -1, 52);
        } else {
            part(g, tex, viewerLeftX, armY, aw, 12, u, leftU, leftV, sleeveL ? leftOver : -1, 52);
            part(g, tex, viewerRightX, armY, aw, 12, u, rightU, 20, sleeveR ? rightOver : -1, 36);
        }
        // head
        part(g, tex, cx - 4 * u, top, 8, 8, u, back ? 24 : 8, 8, hat ? back ? 56 : 40 : -1, 8);
        pose.popMatrix();
    }

    /** One body part: the base layer from (u,v), then the outer layer from (ou,ov) unless ou is -1. Sizes are in skin pixels. */
    private static void part(GuiGraphics g, Identifier tex, int x, int y, int w, int h, int scale, int u, int v, int ou, int ov) {
        Gfx.region(g, tex, x, y, w * scale, h * scale, u, v, w, h, 64, 64, 0xFFFFFFFF);
        if (ou >= 0) Gfx.region(g, tex, x, y, w * scale, h * scale, ou, ov, w, h, 64, 64, 0xFFFFFFFF);
    }
}
