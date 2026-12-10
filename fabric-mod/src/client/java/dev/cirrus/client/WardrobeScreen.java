package dev.cirrus.client;

import dev.cirrus.client.cosmetics.OptifineCapes;
import dev.cirrus.client.render.McCanvas;
import dev.cirrus.client.ui.*;
import dev.cirrus.core.anim.Anim;
import dev.cirrus.core.config.CirrusConfig;
import dev.cirrus.core.theme.CirrusTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.function.Supplier;

/**
 * Wardrobe: Maple's own cosmetics page. It is separate from the game's skin settings, which stay in Minecraft's own Options menu; nothing
 * here reads or writes them. The preview shows your skin as the game loaded it, with the cape you pick from the capes your accounts
 * already have (your Minecraft cape and, if the lookup is on, your OptiFine cape).
 * <p>
 * Maple cosmetics themselves are empty by design until the Maple platform is linked: nothing is shown as owned, bought or equipped
 * before a real source says so. Skins and capes are not changed here.
 */
public final class WardrobeScreen extends CirrusScreen {
    private enum Scene {
        OVERWORLD("Overworld", 0xFF1D2B3C, 0xFF2C4631), NETHER("Nether", 0xFF260D0D, 0xFF4B1B13), END("The End", 0xFF120E22, 0xFF2B2344);
        final String label; final int top, bottom;
        Scene(String label, int top, int bottom) { this.label = label; this.top = top; this.bottom = bottom; }
    }

    private enum CapeSource { MINECRAFT, OPTIFINE }
    private static final String[] CATEGORIES = {"Capes", "Wings", "Hats", "Pets", "Emotes"};
    private static final String OPTIFINE_KEY = "wardrobe.optifine";

    private static Scene scene = Scene.OVERWORLD;
    private static int category;
    private static CapeSource picked;                  // null = automatic: the Minecraft cape, else the OptiFine one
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
        CirrusConfig cfg = CirrusConfig.get(mc.gameDirectory.toPath());
        boolean lookup = cfg.getBoolean(OPTIFINE_KEY, true);
        if (lookup) OptifineCapes.request(mc.getUser().getName());

        // categories
        int gap = 4, y = py + pad + 20;
        int perRow = rw >= 330 ? CATEGORIES.length : 3, cw = (rw - gap * (perRow - 1)) / perRow;
        for (int i = 0; i < CATEGORIES.length; i++) {
            int index = i;
            addRenderableWidget(CirrusButton.tab(rx + (i % perRow) * (cw + gap), y + (i / perRow) * 24, cw, 20, Component.literal(CATEGORIES[i]), -1, i == category, b -> { category = index; rebuildWidgets(); }));
        }
        y += ((CATEGORIES.length + perRow - 1) / perRow) * 24 + 4;
        listY = y;
        if (category == 0) {
            // capes your accounts already have: choose which one the preview wears
            srcY = y;
            y += 14;
            PlayerSkin sk = skin.get();
            boolean mcCape = sk != null && sk.cape() != null;
            OptifineCapes.State of = lookup ? OptifineCapes.state() : OptifineCapes.State.OFF;
            addRenderableWidget(source(rx, y, rw, "Minecraft cape", mcCape ? null : "none on this account", mcCape && effective() == CapeSource.MINECRAFT, mcCape, CapeSource.MINECRAFT));
            y += 24;
            String note = !lookup ? "lookup is off" : of == OptifineCapes.State.LOADING ? "looking…" : of == OptifineCapes.State.NONE ? "none found" : null;
            addRenderableWidget(source(rx, y, rw, "OptiFine cape", note, effective() == CapeSource.OPTIFINE, of == OptifineCapes.State.FOUND, CapeSource.OPTIFINE));
            y += 28;
            listY = y;
        }
        // the OptiFine lookup is a Maple option, kept in Maple's own settings
        int by2 = py + ph - pad - 20;
        addRenderableWidget(CirrusButton.tab(rx, by2, rw, 20, Component.literal("Look up my OptiFine cape"), -1, lookup, b -> {
            cfg.put(OPTIFINE_KEY, String.valueOf(!lookup));
            if (lookup) OptifineCapes.reset();
            rebuildWidgets();
        }));
        footY = by2 - 24;
        noteX = rx; noteW = rw;
    }

    private net.minecraft.client.gui.components.AbstractWidget source(int x, int y, int w, String name, String note, boolean selected, boolean available, CapeSource which) {
        var button = CirrusButton.tab(x, y, w, 20, Component.literal(note == null ? name : name + " · " + note), -1, selected, b -> {
            picked = picked == which ? null : which;
            rebuildWidgets();
        });
        button.active = available;
        return button;
    }

    private int listY, footY, srcY;
    private OptifineCapes.State shownState = OptifineCapes.State.OFF;

    /** The OptiFine lookup finishes in the background; rebuild the buttons when its answer arrives. */
    @Override public void tick() {
        super.tick();
        if (OptifineCapes.state() != shownState) { shownState = OptifineCapes.state(); rebuildWidgets(); }
    }

    /** The cape the preview wears: the one picked if it exists, else the Minecraft cape, else the OptiFine cape, else none. */
    private CapeSource effective() {
        PlayerSkin sk = skin.get();
        boolean mc = sk != null && sk.cape() != null;
        boolean of = OptifineCapes.state() == OptifineCapes.State.FOUND;
        if (picked == CapeSource.MINECRAFT && mc) return CapeSource.MINECRAFT;
        if (picked == CapeSource.OPTIFINE && of) return CapeSource.OPTIFINE;
        return mc ? CapeSource.MINECRAFT : of ? CapeSource.OPTIFINE : null;
    }

    private int noteX, noteY, noteW;

    /** Turns the character around (used by the in-game screenshot test). */
    public void turnForTest() { showBack = true; }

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
        CirrusUi.headingText(g, font, "COSMETICS", rx, py + pad, t.cyan);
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

        int bottom = py + ph - pad;
        if (category == 0) {
            CirrusUi.smallText(g, font, "From your accounts", rx, srcY, t.muted, false);
        }
        // Maple's own cosmetics: empty until the platform is linked, or exactly what a real source reports as equipped
        String cat = CATEGORIES[category];
        var equipped = category == 0 ? dev.cirrus.core.social.SocialData.equippedCosmetics() : java.util.List.<String>of();
        int areaH = Math.max(0, footY - listY - 6);
        if (areaH >= 36) {
            CirrusUi.smallText(g, font, "Maple " + cat.toLowerCase(java.util.Locale.ROOT), rx, listY, t.muted, false);
            int ay = listY + 13, ah = areaH - 13;
            if (ah >= 24) {
                Gfx.fillRound(g, rx, ay, noteW, ah, 8, t.surface);
                if (!equipped.isEmpty()) {
                    int ey = ay + 8;
                    for (String name : equipped) {
                        if (ey + 12 > ay + ah) break;
                        CirrusUi.text(g, font, name, rx + 10, ey, t.text, false);
                        ey += 13;
                    }
                } else {
                    int cy = ay + ah / 2 - 14;
                    CirrusUi.centered(g, font, "Nothing here yet", rx + noteW / 2, cy, t.text);
                    int ly = cy + 14;
                    for (String line : CirrusUi.wrapSmall(font, "Maple " + cat.toLowerCase(java.util.Locale.ROOT) + " will appear here once your Maple account is linked. Nothing is shown as owned until then.", noteW - 40, 3)) {
                        if (ly + 10 > ay + ah) break;
                        CirrusUi.centeredSmall(g, font, line, rx + noteW / 2, ly, t.muted);
                        ly += 11;
                    }
                }
            }
        }
        // the OptiFine lookup says what it does
        if (footY >= listY) {
            int ty = footY;
            for (String line : CirrusUi.wrapSmall(font, "Asks optifine.net for a cape by your username. Used only for this preview; it does not change how anyone is drawn in game.", noteW, 2)) {
                CirrusUi.smallText(g, font, line, rx, ty, t.muted, false);
                ty += 11;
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
        CapeSource capeSource = effective();
        boolean showCape = capeSource != null;

        // legs (the character's right leg is on the viewer's left from the front, on the right from the back)
        int legY = top + 20 * u;
        part(g, tex, cx - 4 * u, legY, 4, 12, u, back ? 12 : 4, 20, back ? 12 : 4, 36);
        part(g, tex, cx, legY, 4, 12, u, back ? 28 : 20, 52, back ? 12 : 4, 52);
        // body
        part(g, tex, cx - 4 * u, top + 8 * u, 8, 12, u, back ? 32 : 20, 20, back ? 32 : 20, 36);
        if (back && showCape) {
            Identifier capeTex; int tw, th;
            if (capeSource == CapeSource.MINECRAFT) { capeTex = cape.texturePath(); tw = 64; th = 32; }
            else { capeTex = OptifineCapes.texture(); tw = OptifineCapes.width(); th = OptifineCapes.height(); }
            // the cape's back panel is the 10x16 rectangle one pixel in from the top left of a 64x32 sheet (OptiFine's 46x22 sheets use the same corner); high-resolution sheets scale it
            int f = tw % 46 == 0 && th % 22 == 0 && tw != 64 ? tw / 46 : Math.max(1, tw / 64);
            Gfx.region(g, capeTex, cx - 5 * u, top + 8 * u, 10 * u, 16 * u, f, f, 10 * f, 16 * f, tw, th, 0xFFFFFFFF);
        }
        // arms
        int armY = top + 8 * u;
        int rightU = back ? (slim ? 51 : 52) : 44, rightOver = back ? (slim ? 51 : 52) : 44;
        int leftU = back ? (slim ? 43 : 44) : 36, leftV = 52, leftOver = back ? (slim ? 59 : 60) : 52;
        int viewerLeftX = cx - 4 * u - aw * u, viewerRightX = cx + 4 * u;
        if (!back) {
            part(g, tex, viewerLeftX, armY, aw, 12, u, rightU, 20, rightOver, 36);
            part(g, tex, viewerRightX, armY, aw, 12, u, leftU, leftV, leftOver, 52);
        } else {
            part(g, tex, viewerLeftX, armY, aw, 12, u, leftU, leftV, leftOver, 52);
            part(g, tex, viewerRightX, armY, aw, 12, u, rightU, 20, rightOver, 36);
        }
        // head
        part(g, tex, cx - 4 * u, top, 8, 8, u, back ? 24 : 8, 8, back ? 56 : 40, 8);
        pose.popMatrix();
    }

    /** One body part: the base layer from (u,v), then the outer layer from (ou,ov) unless ou is -1. Sizes are in skin pixels. */
    private static void part(GuiGraphics g, Identifier tex, int x, int y, int w, int h, int scale, int u, int v, int ou, int ov) {
        Gfx.region(g, tex, x, y, w * scale, h * scale, u, v, w, h, 64, 64, 0xFFFFFFFF);
        if (ou >= 0) Gfx.region(g, tex, x, y, w * scale, h * scale, ou, ov, w, h, 64, 64, 0xFFFFFFFF);
    }
}
