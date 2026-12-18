package dev.mapleclient.client.ui;

import dev.mapleclient.client.MapleJoinMultiplayerScreen;
import dev.mapleclient.client.MapleMenuScreen;
import dev.mapleclient.client.MapleTitleScreen;
import dev.mapleclient.client.SocialScreen;
import dev.mapleclient.client.WardrobeScreen;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The strip along the top of the Esc menu and the Maple menu: Menu, Multiplayer, Mods and Options, with the local player on the right.
 * Every tab opens a real screen. Tabs are ordinary buttons, so clicks, keyboard focus and rendering use the game's own widget handling.
 * Its pixel icons are in {@code textures/gui/nav_icons.png} (six 16x16 cells, drawn by {@code tools/make_nav_icons.py}).
 */
public final class TopNavBar {
    private TopNavBar() { }

    public enum Tab { MENU, MULTIPLAYER, MODS, OPTIONS, WARDROBE, SOCIAL }

    public static final int HEIGHT = 22;
    private static final Identifier ICONS = Identifier.fromNamespaceAndPath("maple_core", "textures/gui/nav_icons.png");
    private static final int MIN_SCREEN_H = 200;

    /** GUI units to keep free at the top of a screen that shows the bar (0 when the screen is too short for it). */
    public static int reserve(int screenHeight) { return screenHeight >= MIN_SCREEN_H ? HEIGHT : 0; }

    /**
     * Adds the bar to {@code host}.
     *
     * @param active    the tab that is the current screen
     * @param menuTarget what the Menu tab opens; {@code null} opens the pause menu in a world and the title screen outside one
     * @param add       adds a widget to the host (render order is add order)
     */
    public static void attach(Screen host, Tab active, Screen menuTarget, Consumer<AbstractWidget> add) {
        Minecraft mc = Minecraft.getInstance();
        int sw = host.width;
        if (reserve(host.height) == 0) return;
        Font font = mc.font;
        boolean inWorld = mc.level != null;
        Skin skin = new Skin(mc);

        // The wide chip (face, optional verified leaf, name) is only shown when there is room for it next to the tabs.
        String name = mc.getUser().getName();
        boolean verifiedLeaf = MaplePlatformState.current().signedIn() && MaplePlatformState.current().verifiedPlayer();
        int chipW = 4 + 12 + 5 + (verifiedLeaf ? 16 : 0) + MapleUi.bodyWidth(font, name) + 8;
        boolean chip = sw >= 380;
        String[] labels = {"Menu", "Multiplayer", "Mods", "Options", "Wardrobe", "Social"};
        int n = labels.length;
        int gap = 2, pad = 8, icon = iconSize(), iconGap = 5;
        int full = 0;
        for (String l : labels) full += pad * 2 + icon + iconGap + MapleUi.bodyWidth(font, l);
        full += gap * (n - 1);
        boolean text = full <= sw - 16 - (chip ? (chipW + 8) * 2 : 0);   // centred tabs must clear the chip on the right (mirrored on the left)
        int tabW = icon + pad * 2;
        int total = 0;
        int[] widths = new int[n];
        for (int i = 0; i < n; i++) { widths[i] = text ? pad * 2 + icon + iconGap + MapleUi.bodyWidth(font, labels[i]) : tabW; total += widths[i]; }
        total += gap * (n - 1);

        add.accept(new Strip(sw, chip, chipW, name, skin));
        int x = (sw - total) / 2;
        for (int i = 0; i < n; i++) {
            Tab tab = Tab.values()[i];
            NavTab b = new NavTab(x, 1, widths[i], HEIGHT - 2, i, text ? labels[i] : "", tab == active, () -> open(mc, host, tab, menuTarget));
            if (tab == Tab.MULTIPLAYER && inWorld) {
                b.active = false;
                b.mapleTooltip = "Leave the world to browse servers";
            } else if (!text) {
                b.mapleTooltip = labels[i];
            }
            add.accept(b);
            x += widths[i] + gap;
        }
    }

    private static int iconSize() { return Gfx.scale() == 1 ? 16 : 8; }

    private static void open(Minecraft mc, Screen host, Tab tab, Screen menuTarget) {
        switch (tab) {
            case MENU -> {
                if (host instanceof PauseScreen) return;
                if (menuTarget != null) mc.setScreen(menuTarget);
                else mc.setScreen(mc.level != null ? new PauseScreen(true) : new MapleTitleScreen());
            }
            case MULTIPLAYER -> { if (mc.level == null) mc.setScreen(new MapleJoinMultiplayerScreen(back(host, menuTarget))); }
            case MODS -> { if (!(host instanceof MapleMenuScreen)) mc.setScreen(new MapleMenuScreen(back(host, menuTarget))); }
            case WARDROBE -> { if (!(host instanceof WardrobeScreen)) mc.setScreen(new WardrobeScreen(back(host, menuTarget))); }
            case SOCIAL -> { if (!(host instanceof SocialScreen)) mc.setScreen(new SocialScreen(back(host, menuTarget))); }
            case OPTIONS -> mc.setScreen(new OptionsScreen(host, mc.options));
        }
    }

    /** Where a Maple page opened from {@code host} goes back to: switching between Maple pages keeps the same way out instead of stacking them. */
    private static Screen back(Screen host, Screen menuTarget) { return host instanceof MapleScreen && menuTarget != null ? menuTarget : host; }

    /** The local player's skin, looked up once. */
    private static final class Skin {
        private final Supplier<PlayerSkin> lookup;
        Skin(Minecraft mc) { this.lookup = mc.getSkinManager().createLookup(mc.getGameProfile(), false); }
        PlayerSkin get() { return lookup.get(); }
    }

    /** One tab: a pixel icon and a label. The current tab keeps a short accent underline. */
    private static final class NavTab extends Button {
        private final int cell;
        private final boolean selected;
        private float hover, selectedBlend;
        String mapleTooltip;
        private final Anim.Clock clock = new Anim.Clock();

        NavTab(int x, int y, int w, int h, int cell, String label, boolean selected, Runnable action) {
            super(x, y, w, h, Component.literal(label), b -> action.run(), DEFAULT_NARRATION);
            this.cell = cell;
            this.selected = selected;
            this.selectedBlend = selected ? 1f : 0f;
        }

        @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
            Minecraft mc = Minecraft.getInstance();
            MapleTheme t = MapleTheme.current(MapleConfig.get(mc.gameDirectory.toPath()));
            float dt = clock.tick();
            hover = Anim.approach(hover, isHoveredOrFocused() && active ? 1f : 0f, dt, 18f);
            selectedBlend = Anim.approach(selectedBlend, selected ? 1f : 0f, dt, 16f);
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int fill = Gfx.mix(0x00FFFFFF, selected ? t.cardHover : t.cardFill, Math.max(hover, selectedBlend * 0.85f));
            Gfx.fillRound(g, x, y + 1, w, h - 2, 5, fill);
            if (t.glass && (hover > 0.05f || selectedBlend > 0.05f)) {
                MapleUi.glassSheen(g, x, y + 1, w, h - 2, 5, 0x16);
            }
            if (selectedBlend > 0.05f) {
                Gfx.strokeRound(g, x, y + 1, w, h - 2, 5, 0.5f, Gfx.scaleAlpha(Gfx.withAlpha(t.accent, 0x80), selectedBlend));
                Gfx.fillRound(g, x + 7, y + h - 3, w - 14, 2, 1, Gfx.scaleAlpha(t.accentLight, selectedBlend));
            } else if (hover > 0.05f) {
                Gfx.strokeRound(g, x, y + 1, w, h - 2, 5, 0.5f, Gfx.scaleAlpha(t.border, hover));
            }

            int idleTint = t.light ? t.muted : 0xFFC4C4C4;
            int activeTint = selected ? (t.light ? t.accent : t.accentLight) : t.text;
            int tint = !active ? Gfx.scaleAlpha(t.muted, 0.5f) : Gfx.mix(idleTint, activeTint, Math.max(hover * 0.7f, selectedBlend));
            int is = iconSize();
            String label = getMessage().getString();
            int textW = label.isEmpty() ? 0 : MapleUi.bodyWidth(mc.font, label);
            int contentW = is + (textW > 0 ? 5 + textW : 0);
            int cx = x + (w - contentW) / 2;
            Gfx.region(g, ICONS, cx, y + (h - is) / 2, is, is, cell * 64, 0, 64, 64, 384, 64, tint);
            if (textW > 0) {
                int color = !active ? Gfx.scaleAlpha(t.muted, 0.5f) : Gfx.mix(t.muted, t.text, Math.max(hover, selectedBlend));
                MapleUi.text(g, mc.font, label, cx + is + 5, y + (h - MapleUi.LINE) / 2 - 1, color, false);
            }
            if (cell == Tab.SOCIAL.ordinal() && MapleNotificationIndicator.hasAlerts()) {
                MapleNotificationIndicator.drawDot(g, x + w - 7, y + 2, 5, t);
            }
            if (isHovered() && mapleTooltip != null && !mapleTooltip.isBlank()) {
                MapleTooltip.track(this, mapleTooltip, mouseX, mouseY);
            }
        }
    }

    /** The bar's background and the player chip. It is not interactive. */
    private static final class Strip extends Button {
        private final boolean chip;
        private final int chipW;
        private final String name;
        private final Skin skin;

        Strip(int width, boolean chip, int chipW, String name, Skin skin) {
            super(0, 0, width, HEIGHT, Component.empty(), b -> { }, DEFAULT_NARRATION);
            this.chip = chip; this.chipW = chipW; this.name = name; this.skin = skin;
            this.active = false;
        }

        @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
            Minecraft mc = Minecraft.getInstance();
            MapleTheme t = MapleTheme.current(MapleConfig.get(mc.gameDirectory.toPath()));
            int w = getWidth();
            g.fill(0, 0, w, HEIGHT, Gfx.withAlpha(t.headerFill, Math.max(0xC2, Gfx.alpha(t.headerFill))));
            g.fill(0, HEIGHT - 1, w, HEIGHT, t.divider);
            if (!chip) return;
            MaplePlatformState.Snapshot snap = MaplePlatformState.current();
            boolean verifiedLeaf = snap.signedIn() && snap.verifiedPlayer();
            int face = 12;
            int leaf = 12;
            int liveChipW = 4 + face + 5 + (verifiedLeaf ? (leaf + 4) : 0) + MapleUi.bodyWidth(mc.font, name) + 8;
            int cx = w - liveChipW - 6, cy = 3, ch = HEIGHT - 6;
            Gfx.fillRound(g, cx, cy, liveChipW, ch, 6, t.cardFill);
            Gfx.strokeRound(g, cx, cy, liveChipW, ch, 6, 0.5f, t.elevatedBorder);
            MapleAvatar.drawWithStatus(g, skin.get(), name, cx + 4, cy + (ch - face) / 2, face, snap.signedIn() ? t.statusOnline : 0, t);
            int tx = cx + 4 + face + 5;
            if (verifiedLeaf) {
                // Only verified signed-in Maple players receive the pre-name Maple role leaf.
                MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), tx, cy + (ch - leaf) / 2, leaf);
                tx += leaf + 4;
            }
            MapleUi.text(g, mc.font, name, tx, cy + (ch - MapleUi.LINE) / 2, t.text, false);
        }

        @Override public boolean isMouseOver(double x, double y) { return false; }
    }
}
