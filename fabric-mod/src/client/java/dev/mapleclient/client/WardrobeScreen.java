package dev.mapleclient.client;

import dev.mapleclient.client.cosmetics.OptifineCapes;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.*;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.function.Supplier;

/**
 * Wardrobe: Maple's own cosmetics page. It is separate from the game's skin settings, which stay in Minecraft's own Options menu; nothing
 * here reads or writes them. The preview is the game's own 3D skin model (drag to turn it) with your skin as the game loaded it, with the cape you pick from the capes your accounts
 * already have (your Minecraft cape and, if the lookup is on, your OptiFine cape).
 * <p>
 * Maple cosmetics themselves are empty by design until the Maple platform is linked: nothing is shown as owned, bought or equipped
 * before a real source says so. Skins and capes are not changed here.
 */
public final class WardrobeScreen extends MapleScreen {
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
        // the game's own 3D skin model, drawn in the scene (drag to turn it)
        Minecraft mc0 = Minecraft.getInstance();
        PlayerSkinWidget model = new PlayerSkinWidget(sceneW, sceneH, mc0.getEntityModels(), skin);
        model.setPosition(sceneX, sceneY);
        addRenderableWidget(model);
        // under the scene: back to the front view, and the backdrop
        int by = sceneY + sceneH + 4;
        addRenderableWidget(MapleButton.of(sceneX, by, sceneW / 2 - 2, 20, Component.literal("Reset view"), b -> rebuildWidgets()));
        addRenderableWidget(MapleButton.of(sceneX + sceneW / 2 + 2, by, sceneW - sceneW / 2 - 2, 20, Component.literal(scene.label), b -> {
            scene = Scene.values()[(scene.ordinal() + 1) % Scene.values().length];
            rebuildWidgets();
        }));

        int rx = px + leftW + pad, rw = pw - leftW - pad * 2;
        Minecraft mc = Minecraft.getInstance();
        MapleConfig cfg = MapleConfig.get(mc.gameDirectory.toPath());
        boolean lookup = cfg.getBoolean(OPTIFINE_KEY, true);
        if (lookup) OptifineCapes.request(mc.getUser().getName());

        // categories
        int gap = 4, y = py + pad + 20;
        int perRow = rw >= 330 ? CATEGORIES.length : 3, cw = (rw - gap * (perRow - 1)) / perRow;
        for (int i = 0; i < CATEGORIES.length; i++) {
            int index = i;
            addRenderableWidget(MapleButton.tab(rx + (i % perRow) * (cw + gap), y + (i / perRow) * 24, cw, 20, Component.literal(CATEGORIES[i]), -1, i == category, b -> { category = index; rebuildWidgets(); }));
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
        addRenderableWidget(MapleButton.tab(rx, by2, rw, 20, Component.literal("Look up my OptiFine cape"), -1, lookup, b -> {
            cfg.put(OPTIFINE_KEY, String.valueOf(!lookup));
            if (lookup) OptifineCapes.reset();
            rebuildWidgets();
        }));
        footY = by2 - 24;
        noteX = rx; noteW = rw;
    }

    private net.minecraft.client.gui.components.AbstractWidget source(int x, int y, int w, String name, String note, boolean selected, boolean available, CapeSource which) {
        var button = MapleButton.tab(x, y, w, 20, Component.literal(note == null ? name : name + " · " + note), -1, selected, b -> {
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


    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MapleUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 12;
        var canvas = McCanvas.of(g);
        int leftW = Math.max(120, Math.min(220, pw * 2 / 5));
        var mapleState = dev.mapleclient.core.identity.MaplePlatformState.current();
        boolean verifiedLeaf = mapleState.signedIn() && mapleState.verifiedPlayer();
        var rank = dev.mapleclient.core.identity.MaplePlatformState.rankForLocal();
        var equippedBadge = mapleState.signedIn() ? mapleState.equippedBadge() : null;
        int accentInk = t.light ? t.accent : t.accentLight;
        String playerLabel = minecraft != null && minecraft.getUser() != null ? minecraft.getUser().getName() : "Player";
        int titleX = px + pad;
        MapleUi.headingText(g, font, "YOU", titleX, py + pad, accentInk);
        int idX = titleX + MapleUi.headingWidth(font, "YOU") + 8;
        if (verifiedLeaf) {
            dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(g, rank, idX, py + pad - 2, 12);
        }
        int nameX = idX + (verifiedLeaf ? 15 : 0);
        int maxNameW = Math.max(24, leftW - (nameX - px) - pad - (equippedBadge != null ? 44 : 0));
        String fittedPlayer = MapleUi.fitSmall(font, playerLabel, maxNameW);
        MapleUi.smallText(g, font, fittedPlayer, nameX, py + pad, t.text, false);
        if (equippedBadge != null && equippedBadge.label() != null && !equippedBadge.label().isEmpty()) {
            int bx = nameX + MapleUi.smallWidth(font, fittedPlayer) + 4;
            int bw = Math.min(40, Math.max(18, px + leftW - pad - bx));
            if (bw >= 18) {
                int badgeColor = equippedBadge.color().argb();
                Gfx.fillRound(g, bx, py + pad - 1, bw, 11, 3, Gfx.withAlpha(badgeColor, 0x2E));
                Gfx.strokeRound(g, bx, py + pad - 1, bw, 11, 3, 0.5f, Gfx.withAlpha(badgeColor, 0x88));
                MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, equippedBadge.label(), bw - 6), bx + bw / 2, py + pad + 1, badgeColor);
            }
        }
        int rx = px + leftW + pad, rw = pw - leftW - pad * 2;
        MapleUi.headingText(g, font, "COSMETICS", rx, py + pad, accentInk);
        canvas.fill(rx, py + pad + 14, rx + rw, py + pad + 15, t.border);
        canvas.fill(px + leftW, py + pad, px + leftW + 1, py + ph - pad, t.border);

        // the scene behind the character
        Scene sc = scene;
        g.fillGradient(sceneX, sceneY, sceneX + sceneW, sceneY + sceneH, sc.top, sc.bottom);
        Gfx.strokeRound(g, sceneX, sceneY, sceneW, sceneH, 4, 0.5f, t.border);

        drawCapeThumb(g, t);

        if (category == 0) {
            MapleUi.smallText(g, font, "From your accounts", rx, srcY, t.muted, false);
        }
        // Maple's own cosmetics: empty until the platform is linked, or exactly what a real source reports as equipped
        String cat = CATEGORIES[category];
        java.util.List<dev.mapleclient.core.identity.MaplePlatformState.Cosmetic> equippedItems = new java.util.ArrayList<>();
        if (mapleState.signedIn()) {
            for (var item : mapleState.cosmetics()) {
                if (item != null && item.matchesCategory(cat)) {
                    equippedItems.add(item);
                }
            }
        }
        int areaH = Math.max(0, footY - listY - 6);
        if (areaH >= 36) {
            MapleUi.smallText(g, font, "Maple " + cat.toLowerCase(java.util.Locale.ROOT), rx, listY, t.muted, false);
            int ay = listY + 13, ah = areaH - 13;
            if (ah >= 24) {
                Gfx.fillRound(g, rx, ay, noteW, ah, 8, t.surface);
                Gfx.strokeRound(g, rx, ay, noteW, ah, 8, 0.5f, t.border);
                if (!equippedItems.isEmpty()) {
                    int ey = ay + 6;
                    int rowH = 22;
                    for (var item : equippedItems) {
                        if (ey + rowH > ay + ah - 4) break;
                        String statusLabel = dev.mapleclient.client.cosmetics.MapleCosmeticManager.cosmeticStatusLabel(item, mapleState.approvedCdnHosts());
                        boolean ready3d = dev.mapleclient.client.cosmetics.MapleCosmeticManager.isCosmeticReady(item);
                        MapleUi.elevatedCard(
                            g,
                            rx + 6,
                            ey,
                            noteW - 12,
                            rowH - 2,
                            6,
                            t.cardFill,
                            ready3d ? Gfx.withAlpha(t.accent, 0x70) : t.border,
                            ready3d ? t.accent : t.muted
                        );
                        int chipW = MapleUi.smallWidth(font, statusLabel) + 12;
                        int chipX = rx + noteW - 10 - chipW;
                        int nameMaxW = Math.max(40, chipX - (rx + 16) - 6);
                        String title = MapleUi.fitBody(font, item.name() != null ? item.name() : item.id(), nameMaxW);
                        MapleUi.text(g, font, title, rx + 15, ey + 5, t.text, false);
                        Gfx.fillRound(g, chipX, ey + 3, chipW, 14, 4, ready3d ? t.accentGlow : (t.light ? Gfx.withAlpha(t.border, 0x60) : Gfx.withAlpha(0xFF000000, 0x35)));
                        Gfx.strokeRound(g, chipX, ey + 3, chipW, 14, 4, 0.5f, ready3d ? Gfx.withAlpha(accentInk, 0x90) : t.border);
                        MapleUi.centeredSmall(g, font, statusLabel, chipX + chipW / 2, ey + 6, ready3d ? accentInk : t.muted);
                        ey += rowH;
                    }
                } else {
                    int cy = ay + ah / 2 - 14;
                    String emptyTitle = mapleState.signedIn() ? "No " + cat.toLowerCase(java.util.Locale.ROOT) + " equipped" : "Nothing here yet";
                    String emptyHint = mapleState.signedIn()
                        ? "Equip Maple " + cat.toLowerCase(java.util.Locale.ROOT) + " in the launcher or on mapleclient.net to sync them here."
                        : "Sign in with Microsoft in Maple Launcher to sync your Maple " + cat.toLowerCase(java.util.Locale.ROOT) + ". Nothing is shown as owned until then.";
                    MapleUi.centered(g, font, emptyTitle, rx + noteW / 2, cy, t.text);
                    int ly = cy + 14;
                    for (String line : MapleUi.wrapSmall(font, emptyHint, noteW - 40, 3)) {
                        if (ly + 10 > ay + ah) break;
                        MapleUi.centeredSmall(g, font, line, rx + noteW / 2, ly, t.muted);
                        ly += 11;
                    }
                }
            }
        }
        // the OptiFine lookup says what it does
        if (footY >= listY) {
            int ty = footY;
            for (String line : MapleUi.wrapSmall(font, "Asks optifine.net for a cape by your username. Used only for this preview; it does not change how anyone is drawn in game.", noteW, 2)) {
                MapleUi.smallText(g, font, line, rx, ty, t.muted, false);
                ty += 11;
            }
        }
    }

    /** A flat look at the chosen cape (its back panel) in the corner of the scene: the game's skin widget draws the body but not capes. */
    private void drawCapeThumb(GuiGraphics g, MapleTheme t) {
        CapeSource source = effective();
        if (source == null) return;
        PlayerSkin s = skin.get();
        Identifier capeTex; int tw, th;
        if (source == CapeSource.MINECRAFT) {
            if (s == null || s.cape() == null) return;
            capeTex = s.cape().texturePath(); tw = 64; th = 32;
        } else { capeTex = OptifineCapes.texture(); tw = OptifineCapes.width(); th = OptifineCapes.height(); }
        // the cape's back panel is the 10x16 rectangle one pixel in from the top left of a 64x32 sheet (OptiFine's 46x22 sheets use the same corner); high-resolution sheets scale it
        int f = tw % 46 == 0 && th % 22 == 0 && tw != 64 ? tw / 46 : Math.max(1, tw / 64);
        int u = Math.max(1, Math.min(3, (sceneH - 30) / 40));
        int x = sceneX + sceneW - 10 * u - 6, y = sceneY + 6;
        Gfx.fillRound(g, x - 3, y - 3, 10 * u + 6, 16 * u + 16, 4, 0x66000000);
        Gfx.region(g, capeTex, x, y, 10 * u, 16 * u, f, f, 10 * f, 16 * f, tw, th, 0xFFFFFFFF);
        MapleUi.centeredSmall(g, font, "Cape", x + 5 * u, y + 16 * u + 3, t.muted);
    }
}
