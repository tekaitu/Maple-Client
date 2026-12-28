package dev.mapleclient.client;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleBridgeClient;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.cosmetics.OptifineCapes;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleComponentKit;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MaplePage;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleTextField;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.cosmetics.SpriteSheetSpec;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.ColorValue;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Redesigned 3-column Maple Wardrobe:
 * <ul>
 *   <li>Left column: Top mode icon tabs, 3D {@link PlayerSkinWidget} standing over a warm glowing pedestal,
 *       reset-view button, and active cape thumbnail preview.</li>
 *   <li>Center column: Wardrobe header + search box, category tabs (Capes, Wings, Hats, Pets, Emotes),
 *       scrollable cosmetic grid ({@code None} + verified owned/equipped Maple cosmetics + MC/OptiFine capes),
 *       and {@code Unequip All} + {@code Equip} action bar.</li>
 *   <li>Right column: {@code Themes} panel with 2x2 visual theme cards ({@code Liquid Glass}, {@code Default},
 *       {@code Dark}, {@code Light}) and circular {@code Accent Color} preset swatches + custom colour picker.</li>
 * </ul>
 */
public final class WardrobeScreen extends MapleScreen {
    private enum CapeSource { MINECRAFT, OPTIFINE }

    private enum CardKind { NONE, MINECRAFT_CAPE, OPTIFINE_CAPE, MAPLE_COSMETIC }

    private record CosmeticCardItem(
        String key,
        CardKind kind,
        String title,
        String subtitle,
        boolean equipped,
        boolean available,
        MaplePlatformState.Cosmetic cosmetic,
        Identifier capeTexture,
        int capeTexW,
        int capeTexH,
        SpriteSheetSpec capeAnimation
    ) {
        CosmeticCardItem(
            String key,
            CardKind kind,
            String title,
            String subtitle,
            boolean equipped,
            boolean available,
            MaplePlatformState.Cosmetic cosmetic,
            Identifier capeTexture,
            int capeTexW,
            int capeTexH
        ) {
            this(key, kind, title, subtitle, equipped, available, cosmetic, capeTexture, capeTexW, capeTexH, null);
        }
    }

    private static final String[] CATEGORIES = { "Capes", "Wings", "Hats", "Pets", "Emotes" };
    private static final int[] CATEGORY_ICONS = {
        Icons.COSMETICS, Icons.CLOUD, Icons.STAR, Icons.HEART, Icons.SPARKLES
    };
    private static final String OPTIFINE_KEY = "wardrobe.optifine";

    private static int modeTab = 0; // 0 Wardrobe, 1 Skins, 2 Capes, 3 Emotes
    private static int category = 0;
    private static CapeSource pickedCape;
    private static String searchQuery = "";

    private final Supplier<PlayerSkin> skin;
    private final Runnable sessionListener = () -> pendingRefresh = true;
    private volatile boolean pendingRefresh = false;

    private EditBox searchBox;
    private boolean wideLayout;
    private boolean compactLayout;
    private boolean themesOpen;
    private MenuLayout.Rect leftCard, centerCard, rightCard, railCard;
    private MenuLayout.Rect sceneRect, pedestalRect, resetBtnRect;
    private MenuLayout.Rect searchRect, gridRect, unequipBtnRect, equipBtnRect, optiToggleRect;
    private final List<MenuLayout.Rect> modeTabRects = new ArrayList<>();
    private final List<MenuLayout.Rect> catPillRects = new ArrayList<>();
    private final List<MenuLayout.Rect> themeCardRects = new ArrayList<>();
    private final List<MenuLayout.Rect> swatchRects = new ArrayList<>();
    private MenuLayout.Rect customColorRect;
    private final List<MenuLayout.Rect> visibleCardRects = new ArrayList<>();
    private final List<CosmeticCardItem> cards = new ArrayList<>();

    private String selectedKey = "none";
    private final dev.mapleclient.client.ui.WalksyScrollGlide gridGlide = new dev.mapleclient.client.ui.WalksyScrollGlide();
    private float gridScroll = 0f;
    private float gridScrollTarget = 0f;
    private int gridContentH = 0;
    private final Anim.Clock clock = new Anim.Clock();
    private OptifineCapes.State shownOptifineState = OptifineCapes.State.OFF;
    private String bannerMsg = null;
    private long bannerUntilMs = 0L;

    public WardrobeScreen(Screen parent) {
        super(Component.literal("Maple Wardrobe"), parent);
        Minecraft mc = Minecraft.getInstance();
        this.skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
    }

    @Override
    protected Tab activeTab() {
        return Tab.WARDROBE;
    }

    @Override
    protected void init() {
        buildHeader();
        MapleBridgeClient.addSessionListener(sessionListener);
        if (MaplePlatformState.current().signedIn()) {
            MapleBridgeClient.refreshOwnedCosmeticsAsync();
        }

        int px = contentX, py = contentY, pw = contentW, ph = contentBottom - contentY;
        wideLayout = pw >= 440 && ph >= 190;
        // Minecraft clamps GUI scale when the resulting logical viewport would be too small.
        // The 854×480 / requested GUI 3 capture therefore lands just above 160 logical pixels.
        compactLayout = !wideLayout && ph < 210;
        int gap = 8;
        modeTabRects.clear(); catPillRects.clear(); themeCardRects.clear(); swatchRects.clear();
        customColorRect = null;
        railCard = null;
        if (wideLayout) {
            int railW = Math.min(104, Math.max(82, pw / 7));
            int previewW = Math.min(174, Math.max(116, pw / 4));
            int themeW = themesOpen ? Math.min(150, Math.max(120, pw / 5)) : 0;
            railCard = new MenuLayout.Rect(px, py, railW, ph);
            leftCard = new MenuLayout.Rect(railCard.right() + gap, py, previewW, ph);
            int centerX = leftCard.right() + gap;
            int centerW = pw - (centerX - px) - (themesOpen ? themeW + gap : 0);
            centerCard = new MenuLayout.Rect(centerX, py, centerW, ph);
            rightCard = themesOpen ? new MenuLayout.Rect(centerCard.right() + gap, py, themeW, ph) : null;
        } else {
            int leftW = Math.max(76, Math.min(110, pw / 3));
            leftCard = new MenuLayout.Rect(px, py, leftW, ph);
            centerCard = new MenuLayout.Rect(leftCard.right() + 5, py, Math.max(80, pw - leftW - 5), ph);
            rightCard = null;
        }

        int pad = 8, modeGap = 3, modeH = 20;
        if (wideLayout) {
            int mw = (railCard.w() - pad * 2 - modeGap) / 2;
            for (int i = 0; i < 4; i++) {
                modeTabRects.add(new MenuLayout.Rect(railCard.x() + pad + (i % 2) * (mw + modeGap),
                    railCard.y() + 28 + (i / 2) * (modeH + modeGap), mw, modeH));
            }
            for (int i = 0; i < CATEGORIES.length; i++) {
                int ry = railCard.y() + 94 + i * 22;
                if (ry + 20 <= railCard.bottom() - 4)
                    catPillRects.add(new MenuLayout.Rect(railCard.x() + 5, ry, railCard.w() - 10, 20));
            }
        } else {
            int mw = (leftCard.w() - 10 - modeGap) / 2;
            for (int i = 0; i < 4; i++)
                modeTabRects.add(new MenuLayout.Rect(leftCard.x() + 5 + (i % 2) * (mw + modeGap),
                    leftCard.y() + 6 + (i / 2) * (modeH + modeGap), mw, modeH));
        }
        int sceneTop = wideLayout ? leftCard.y() + 26 : leftCard.y() + 52;
        int resetSize = 18;
        int sceneH = Math.max(64, leftCard.bottom() - pad - sceneTop - 8);
        sceneRect = new MenuLayout.Rect(leftCard.x() + pad, sceneTop, leftCard.w() - pad * 2, sceneH);
        int pedW = Math.min(sceneRect.w() - 10, 108);
        int pedH = 22;
        pedestalRect = new MenuLayout.Rect(sceneRect.x() + (sceneRect.w() - pedW) / 2, sceneRect.bottom() - pedH - 6, pedW, pedH);
        resetBtnRect = new MenuLayout.Rect(sceneRect.x() + (sceneRect.w() - resetSize) / 2, sceneRect.bottom() - resetSize - 2, resetSize, resetSize);

        Minecraft mc = Minecraft.getInstance();
        int widgetH = Math.max(54, sceneRect.h() - 18);
        PlayerSkinWidget model = new PlayerSkinWidget(sceneRect.w(), widgetH, mc.getEntityModels(), skin);
        model.setPosition(sceneRect.x(), sceneRect.y() + 2);
        addRenderableWidget(model);

        addRenderableWidget(new InvisibleAction(resetBtnRect.x(), resetBtnRect.y(), resetBtnRect.w(), resetBtnRect.h(),
            "Reset 3D view", this::rebuildWidgets));

        // ---- Center Wardrobe Card ----
        int cx = centerCard.x() + 11;
        int cw = centerCard.w() - 22;
        int cy = centerCard.y() + 10;

        boolean inlineSearch = cw >= 290;
        int searchW = inlineSearch ? Math.min(138, Math.max(84, cw * 42 / 100)) : cw;
        int searchY = inlineSearch ? cy + 2 : cy + 24;
        int themeButtonW = wideLayout ? 52 : 0;
        int searchX = inlineSearch ? cx + cw - searchW - (wideLayout ? themeButtonW + 4 : 0) : cx;
        searchRect = compactLayout ? null : new MenuLayout.Rect(searchX, searchY, searchW, 18);
        if (wideLayout) {
            addRenderableWidget(MapleButton.of(cx + cw - themeButtonW, cy, themeButtonW, 18,
                Component.literal(themesOpen ? "Close" : "Themes"), b -> {
                    themesOpen = !themesOpen;
                    rebuildWidgets();
                }).mapleTooltip(themesOpen ? "Close theme controls" : "Open theme controls"));
        }
        searchBox = null;
        if (!compactLayout) {
            searchBox = MapleTextField.create(
                font,
                searchRect.x() + 18,
                searchRect.y() + 5,
                Math.max(24, searchRect.w() - 24),
                9,
                "Search cosmetics",
                "Search cosmetics...",
                40
            );
            searchBox.setValue(searchQuery);
            searchBox.setResponder(v -> {
                searchQuery = v == null ? "" : v;
                gridScrollTarget = 0f;
                rebuildCardsList();
            });
            addRenderableWidget(searchBox);
        }

        int catY = compactLayout ? cy + 20
            : wideLayout ? (inlineSearch ? cy + 37 : cy + 47) : (inlineSearch ? cy + 27 : cy + 46);
        if (compactLayout) {
            catPillRects.add(new MenuLayout.Rect(cx, catY, cw, 16));
        } else if (!wideLayout) {
            int catGap = 3, cellW = (cw - catGap) / 2;
            for (int i = 0; i < CATEGORIES.length; i++)
                catPillRects.add(new MenuLayout.Rect(cx + (i % 2) * (cellW + catGap),
                    catY + (i / 2) * 18, cellW, 16));
        }
        int footerH = compactLayout ? 18 : 22;
        int footerY = centerCard.bottom() - (compactLayout ? 4 : 10) - footerH;
        int btnGap = compactLayout ? 5 : 8;
        int buttonW = Math.min(92, Math.max(compactLayout ? 56 : 66, (cw - btnGap) / 2));
        int unequipW = buttonW;
        int equipW = buttonW;
        unequipBtnRect = new MenuLayout.Rect(cx, footerY, unequipW, footerH);
        equipBtnRect = new MenuLayout.Rect(cx + cw - equipW, footerY, equipW, footerH);

        MapleButton unequipBtn = MapleButton.of(unequipBtnRect.x(), unequipBtnRect.y(), unequipBtnRect.w(), unequipBtnRect.h(),
            Component.literal("Unequip All"), b -> onUnequipAll());
        MapleButton equipBtn = MapleButton.primary(equipBtnRect.x(), equipBtnRect.y(), equipBtnRect.w(), equipBtnRect.h(),
            Component.literal("Equip"), b -> onEquipSelected());
        addRenderableWidget(unequipBtn);
        addRenderableWidget(equipBtn);

        // OptiFine lookup toggle bar inside Capes tab
        MapleConfig cfg = config();
        boolean lookup = cfg.getBoolean(OPTIFINE_KEY, true);
        if (lookup) OptifineCapes.request(mc.getUser().getName());
        int optiH = (category == 0) ? (compactLayout ? 11 : 14) : 0;
        if (category == 0) {
            optiToggleRect = new MenuLayout.Rect(cx, footerY - optiH - (compactLayout ? 6 : 5), cw, optiH);
        } else {
            optiToggleRect = null;
        }

        int gridTop = compactLayout ? catY + 20 : wideLayout ? catY : catY + 55;
        int gridBottom = (category == 0 ? optiToggleRect.y() : footerY) - (compactLayout ? 4 : 6);
        gridRect = new MenuLayout.Rect(cx, gridTop, cw, Math.max(compactLayout ? 22 : 40, gridBottom - gridTop));

        // ---- Right Themes Card ----
        if (rightCard != null) {
            int rx = rightCard.x() + 10;
            int rw = rightCard.w() - 20;
            int ry = rightCard.y() + 10;
            int hdrBottom = ry + 26;

            int accentLabelH = 14;
            int swatchRowH = 22;
            int bottomPad = 10;
            int gridAvailH = Math.max(66, rightCard.bottom() - bottomPad - swatchRowH - accentLabelH - 8 - hdrBottom);
            int cardsH = Math.min(136, gridAvailH);
            int tGap = 6;
            int tCardW = (rw - tGap) / 2;
            int tCardH = (cardsH - tGap) / 2;

            for (int i = 0; i < Appearance.PRIMARY_THEMES.length; i++) {
                int col = i % 2;
                int row = i / 2;
                themeCardRects.add(new MenuLayout.Rect(rx + col * (tCardW + tGap), hdrBottom + row * (tCardH + tGap), tCardW, tCardH));
            }

            int swY = rightCard.bottom() - bottomPad - swatchRowH + 3;
            int presetCount = Appearance.ACCENT_PRESETS.length;
            int totalSwatches = presetCount + 1; // 6 presets + custom picker
            int swSize = Math.min(17, Math.max(12, (rw - (totalSwatches - 1) * 3) / totalSwatches));
            int swGap = Math.max(2, (rw - totalSwatches * swSize) / Math.max(1, totalSwatches - 1));
            int sx = rx;
            for (int i = 0; i < presetCount; i++) {
                swatchRects.add(new MenuLayout.Rect(sx, swY, swSize, swSize));
                sx += swSize + swGap;
            }
            customColorRect = new MenuLayout.Rect(sx, swY, swSize, swSize);
        }

        rebuildCardsList();
    }

    @Override
    public void tick() {
        super.tick();
        if (OptifineCapes.state() != shownOptifineState) {
            shownOptifineState = OptifineCapes.state();
            rebuildCardsList();
        }
        if (pendingRefresh) {
            pendingRefresh = false;
            rebuildCardsList();
        }
    }

    @Override
    public void removed() {
        MapleBridgeClient.removeSessionListener(sessionListener);
        super.removed();
    }

    private void rebuildCardsList() {
        cards.clear();
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        String catLabel = CATEGORIES[category];
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);

        // Determine if anything is currently equipped in this category
        boolean anyCatEquipped = false;
        if (category == 0 && effectiveCape() != null) anyCatEquipped = true;

        Map<String, MaplePlatformState.Cosmetic> merged = new LinkedHashMap<>();
        if (snap.signedIn()) {
            for (MapleBridgeClient.OwnedCosmetic oc : MapleBridgeClient.ownedCosmetics()) {
                if (oc != null && oc.id() != null) {
                    MaplePlatformState.Cosmetic item = oc.toCosmetic();
                    if (item.matchesCategory(catLabel)) merged.put(oc.id(), item);
                }
            }
            for (MaplePlatformState.Cosmetic eq : snap.cosmetics()) {
                if (eq != null && eq.id() != null && eq.matchesCategory(catLabel)) {
                    merged.putIfAbsent(eq.id(), eq);
                }
            }
        }

        List<CosmeticCardItem> matched = new ArrayList<>();
        if (category == 0) {
            PlayerSkin sk = skin.get();
            if (sk != null && sk.cape() != null) {
                boolean eq = effectiveCape() == CapeSource.MINECRAFT;
                if (q.isEmpty() || "minecraft cape".contains(q)) {
                    matched.add(new CosmeticCardItem(
                        "mc:cape", CardKind.MINECRAFT_CAPE, "Minecraft Cape", "Account",
                        eq, true, null, sk.cape().texturePath(), 64, 32
                    ));
                }
            }
            MapleConfig cfg = config();
            if (cfg.getBoolean(OPTIFINE_KEY, true) && OptifineCapes.state() == OptifineCapes.State.FOUND) {
                boolean eq = effectiveCape() == CapeSource.OPTIFINE;
                if (q.isEmpty() || "optifine cape".contains(q)) {
                    matched.add(new CosmeticCardItem(
                        "of:cape", CardKind.OPTIFINE_CAPE, "OptiFine Cape", "OptiFine",
                        eq, true, null, OptifineCapes.texture(), OptifineCapes.width(), OptifineCapes.height()
                    ));
                }
            }
        }

        for (MaplePlatformState.Cosmetic item : merged.values()) {
            String name = item.name() != null && !item.name().isBlank() ? item.name() : item.id();
            if (!q.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(q)) continue;
            boolean eq = isEquippedInSession(item.id(), snap);
            if (eq) anyCatEquipped = true;
            String sub = eq ? "Equipped" : MapleCosmeticManager.cosmeticStatusLabel(item, snap.approvedCdnHosts());
            MapleCosmeticManager.RenderableCosmetic ready = item.isCape()
                ? MapleCosmeticManager.readyCosmetic(item)
                : null;
            Identifier tex = ready != null ? ready.textureId() : null;
            int tw = ready != null ? ready.textureWidth() : 0;
            int th = ready != null ? ready.textureHeight() : 0;
            SpriteSheetSpec anim = ready != null ? ready.animation() : item.animation();
            matched.add(new CosmeticCardItem(
                "maple:" + item.id(), CardKind.MAPLE_COSMETIC, name, sub,
                eq, true, item, tex, tw, th, anim
            ));
        }

        // Always start grid with the None card
        cards.add(new CosmeticCardItem(
            "none", CardKind.NONE, "None", "",
            !anyCatEquipped, true, null, null, 0, 0
        ));
        cards.addAll(matched);

        boolean stillExists = false;
        for (CosmeticCardItem c : cards) {
            if (c.key().equals(selectedKey)) { stillExists = true; break; }
        }
        if (!stillExists) {
            selectedKey = "none";
            for (CosmeticCardItem c : cards) {
                if (c.equipped()) { selectedKey = c.key(); break; }
            }
        }
    }

    private static boolean isEquippedInSession(String cosmeticId, MaplePlatformState.Snapshot snap) {
        if (cosmeticId == null || !snap.signedIn()) return false;
        for (MaplePlatformState.Cosmetic c : snap.cosmetics()) {
            if (c != null && cosmeticId.equals(c.id())) return true;
        }
        return false;
    }

    private CapeSource effectiveCape() {
        PlayerSkin sk = skin.get();
        boolean mc = sk != null && sk.cape() != null;
        boolean of = OptifineCapes.state() == OptifineCapes.State.FOUND;
        if (pickedCape == CapeSource.MINECRAFT && mc) return CapeSource.MINECRAFT;
        if (pickedCape == CapeSource.OPTIFINE && of) return CapeSource.OPTIFINE;
        return mc ? CapeSource.MINECRAFT : of ? CapeSource.OPTIFINE : null;
    }

    private void onEquipSelected() {
        CosmeticCardItem card = findCard(selectedKey);
        if (card == null) return;
        applyCardAction(card);
    }

    private void applyCardAction(CosmeticCardItem card) {
        switch (card.kind()) {
            case NONE -> {
                pickedCape = null;
                MaplePlatformState.Snapshot snap = MaplePlatformState.current();
                if (snap.signedIn()) {
                    String catLabel = CATEGORIES[category];
                    for (MaplePlatformState.Cosmetic c : snap.cosmetics()) {
                        if (c != null && c.matchesCategory(catLabel)) {
                            MapleBridgeClient.setCosmeticEquippedAsync(c.id(), false);
                        }
                    }
                }
                showBanner("Cleared " + CATEGORIES[category].toLowerCase(Locale.ROOT));
                rebuildCardsList();
            }
            case MINECRAFT_CAPE -> {
                pickedCape = CapeSource.MINECRAFT;
                showBanner("Previewing Minecraft cape");
                rebuildCardsList();
            }
            case OPTIFINE_CAPE -> {
                pickedCape = CapeSource.OPTIFINE;
                showBanner("Previewing OptiFine cape");
                rebuildCardsList();
            }
            case MAPLE_COSMETIC -> {
                if (card.cosmetic() == null || !MaplePlatformState.current().signedIn()) {
                    showBanner("Sign in via Maple Launcher to equip Maple cosmetics");
                    return;
                }
                boolean next = !card.equipped();
                showBanner((next ? "Equipping " : "Unequipping ") + card.title() + "...");
                MapleBridgeClient.setCosmeticEquippedAsync(card.cosmetic().id(), next).thenAccept(ok ->
                    Minecraft.getInstance().execute(() -> {
                        if (ok) showBanner((next ? "Equipped " : "Unequipped ") + card.title());
                        else showBanner("Could not update cosmetic in launcher");
                        rebuildCardsList();
                    })
                );
            }
        }
    }

    private void onUnequipAll() {
        pickedCape = null;
        selectedKey = "none";
        if (MaplePlatformState.current().signedIn() && !MaplePlatformState.current().cosmetics().isEmpty()) {
            MapleBridgeClient.unequipAllCosmeticsAsync().thenAccept(ok ->
                Minecraft.getInstance().execute(() -> {
                    showBanner(ok ? "Unequipped all cosmetics" : "Cleared active preview");
                    rebuildCardsList();
                })
            );
        } else {
            showBanner("Cleared active preview");
        }
        rebuildCardsList();
    }

    private CosmeticCardItem findCard(String key) {
        if (key == null) return null;
        for (CosmeticCardItem c : cards) if (key.equals(c.key())) return c;
        return null;
    }

    private void showBanner(String msg) {
        bannerMsg = msg;
        bannerUntilMs = System.currentTimeMillis() + 2600L;
    }

    @Override
    protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        float dt = clock.tick();
        gridScrollTarget = Math.max(0f, Math.min(maxGridScroll(), gridScrollTarget));
        gridScroll = gridGlide.step(gridScroll, gridScrollTarget, Motion.rate(18f), dt);

        int accentInk = t.light ? t.accent : t.accentLight;

        // Main 3-column glass cards
        if (railCard != null) {
            MaplePage.surface(g, railCard.x(), railCard.y(), railCard.w(), railCard.h(), t);
            MaplePage.section(g, font, railCard.x() + 8, railCard.y() + 10, "Collection", t);
            MaplePage.section(g, font, railCard.x() + 8, railCard.y() + 78, "Categories", t);
        }
        drawLeftPreviewColumn(g, mx, my, t, accentInk);
        drawCenterWardrobeColumn(g, mx, my, t, accentInk);
        if (rightCard != null) {
            drawRightThemesColumn(g, mx, my, t, accentInk);
        }

        if (searchBox != null) {
            searchBox.setTextColor(t.text);
            searchBox.setTextColorUneditable(t.muted);
        }
    }

    private void drawLeftPreviewColumn(GuiGraphics g, int mx, int my, MapleTheme t, int accentInk) {
        if (!wideLayout) MaplePage.surface(g, leftCard.x(), leftCard.y(), leftCard.w(), leftCard.h(), t);
        else MapleUi.centeredSmall(g, font, "Player preview", leftCard.x() + leftCard.w() / 2, leftCard.y() + 8, t.onBackdrop);

        // Top 4 mode icon tabs
        int[] modeIcons = { Icons.COSMETICS, Icons.CUBE, Icons.SHIELD, Icons.SPARKLES };
        String[] modeTips = { "Wardrobe", "Skin Preview", "Capes", "Emotes" };
        for (int i = 0; i < modeTabRects.size(); i++) {
            MenuLayout.Rect r = modeTabRects.get(i);
            boolean active = i == modeTab;
            boolean hover = r.contains(mx, my);
            int fill = active ? Gfx.withAlpha(t.accent, 0xCC) : (hover ? t.cardHoverFill : t.subtleSurface);
            int border = active ? accentInk : (hover ? t.elevatedBorder : t.border);
            Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 6f, fill);
            if (t.glass) MapleUi.glassSheen(g, r.x(), r.y(), r.w(), r.h(), 6f, active ? 0x20 : 0x0E);
            Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 6f, 0.5f, border);
            int is = Math.min(12, r.h() - 6);
            Glyphs.draw(g, modeIcons[i], r.x() + (r.w() - is) / 2, r.y() + (r.h() - is) / 2, is, active ? t.onAccent : (hover ? t.text : t.muted));
            if (hover) MapleTooltip.track(r, modeTips[i], mx, my);
        }

        // Subtle pedestal glow under player's feet (no blocky dirt floor)
        int pcx = pedestalRect.x();
        int pcy = pedestalRect.y();
        int pcw = pedestalRect.w();
        int pch = pedestalRect.h();
        Gfx.fillRound(g, pcx - 10, pcy - 2, pcw + 20, pch + 4, (pch + 4) / 2f, Gfx.withAlpha(t.accent, 0x16));
        Gfx.fillRound(g, pcx, pcy, pcw, pch, pch / 2f, Gfx.withAlpha(t.accent, 0x28));
        Gfx.strokeRound(g, pcx, pcy, pcw, pch, pch / 2f, 1.0f, Gfx.withAlpha(accentInk, 0xD8));
        Gfx.fillRound(g, pcx + 12, pcy + 5, Math.max(12, pcw - 24), Math.max(6, pch - 10), Math.max(3, (pch - 10) / 2f), Gfx.withAlpha(accentInk, 0x30));
        Gfx.strokeRound(g, pcx + 12, pcy + 5, Math.max(12, pcw - 24), Math.max(6, pch - 10), Math.max(3, (pch - 10) / 2f), 0.5f, Gfx.withAlpha(0xFFFFFFFF, 0x45));

        drawCapeThumb(g, t);

        // Reset view button cleanly centered below player feet
        boolean resetHover = resetBtnRect.contains(mx, my);
        Gfx.fillRound(g, resetBtnRect.x(), resetBtnRect.y(), resetBtnRect.w(), resetBtnRect.h(), resetBtnRect.w() / 2f,
            resetHover ? t.cardHoverFill : t.popup);
        Gfx.strokeRound(g, resetBtnRect.x(), resetBtnRect.y(), resetBtnRect.w(), resetBtnRect.h(), resetBtnRect.w() / 2f,
            0.5f, resetHover ? accentInk : t.elevatedBorder);
        Glyphs.draw(g, Icons.REFRESH, resetBtnRect.x() + 4, resetBtnRect.y() + 4, 10, resetHover ? t.text : t.muted);
    }

    private void drawCenterWardrobeColumn(GuiGraphics g, int mx, int my, MapleTheme t, int accentInk) {
        MaplePanel.translucentCard(g, centerCard.x(), centerCard.y(), centerCard.w(), centerCard.h(), 12, t);
        int cx = centerCard.x() + 11;
        int cy = centerCard.y() + 10;

        // Title & Subtitle
        MapleUi.headingText(g, font, "Wardrobe", cx, cy, t.text);
        if (!compactLayout) {
            int subMaxW = Math.max(60, (searchRect.x() > cx + 40 ? searchRect.x() - cx - 8
                : centerCard.w() - 22 - (wideLayout ? 56 : 0)));
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, "Capes and cosmetics", subMaxW), cx, cy + 12, t.muted, false);
        }

        // Search Box Chrome
        if (searchRect != null) {
            boolean searchFocused = searchBox != null && searchBox.isFocused();
            MapleUi.card(g, searchRect.x(), searchRect.y(), searchRect.w(), searchRect.h(), 7f,
                searchFocused ? Look.FIELD_HOVER : Look.FIELD,
                searchFocused ? Gfx.withAlpha(accentInk, 0xC0) : t.border);
            Glyphs.draw(g, Icons.SEARCH, searchRect.x() + 6, searchRect.y() + (searchRect.h() - 9) / 2, 9, searchFocused ? accentInk : t.muted);
        }

        // Category pills
        for (int i = 0; i < catPillRects.size(); i++) {
            MenuLayout.Rect r = catPillRects.get(i);
            boolean active = compactLayout || i == category;
            boolean hover = r.contains(mx, my);
            int fill = active ? t.cardSelected : (hover ? t.cardHoverFill : t.panel);
            int border = active ? accentInk : (hover ? t.elevatedBorder : t.border);
            int ink = active || hover ? t.text : t.muted;
            Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), r.h() / 2f, fill);
            if (t.glass && active) MapleUi.glassSheen(g, r.x(), r.y(), r.w(), r.h(), r.h() / 2f, 0x20);
            Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), r.h() / 2f, 0.5f, border);
            if (compactLayout) {
                MapleUi.centeredSmall(g, font, "‹   " + CATEGORIES[category] + "   ›", r.x() + r.w() / 2, r.y() + 4, hover ? t.text : ink);
            } else {
                Glyphs.draw(g, CATEGORY_ICONS[i], r.x() + 6, r.y() + 4, 9, ink);
                MapleUi.smallText(g, font, CATEGORIES[i], r.x() + 18, r.y() + 5, ink, false);
            }
        }

        // Scrollable cosmetic grid
        visibleCardRects.clear();
        int cols = compactLayout ? 1 : gridRect.w() >= 210 ? 3 : 2;
        int cGap = 6;
        int sbReserve = 5;
        int cardW = Math.max(48, (gridRect.w() - sbReserve - cGap * (cols - 1)) / cols);
        int cardH = compactLayout ? Math.min(32, Math.max(26, gridRect.h())) : Math.min(72, Math.max(54, cardW * 92 / 100));
        int rows = (cards.size() + cols - 1) / cols;
        gridContentH = Math.max(0, rows * cardH + Math.max(0, rows - 1) * cGap);

        McCanvas.of(g).pushClip(gridRect.x(), gridRect.y(), gridRect.w(), gridRect.h());
        for (int i = 0; i < cards.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int rx = gridRect.x() + col * (cardW + cGap);
            int ry = gridRect.y() + row * (cardH + cGap) - Math.round(gridScroll);
            MenuLayout.Rect cr = new MenuLayout.Rect(rx, ry, cardW, cardH);
            visibleCardRects.add(cr);
            if (ry + cardH < gridRect.y() || ry > gridRect.bottom()) continue;

            CosmeticCardItem item = cards.get(i);
            boolean selected = item.key().equals(selectedKey);
            boolean hover = gridRect.contains(mx, my) && cr.contains(mx, my);
            if (compactLayout) drawCompactCosmeticRow(g, cr, item, selected, item.equipped(), hover, mx, my, t, accentInk);
            else drawCosmeticCard(g, cr, item, selected, item.equipped(), hover, mx, my, t, accentInk);
        }
        McCanvas.of(g).popClip();

        if (maxGridScroll() > 0) {
            MapleUi.scrollbar(g, gridRect.right() - 3, gridRect.y(), gridRect.h(),
                gridScroll / maxGridScroll(), (float) gridRect.h() / Math.max(1, gridContentH), t);
        }

        // Honest empty status hint below grid cards when no Maple items are present
        if (cards.size() <= 1) {
            MaplePlatformState.Snapshot snap = MaplePlatformState.current();
            String msg = !snap.signedIn()
                ? "Sign in with Microsoft in Maple Launcher to sync your Maple cosmetics."
                : "No owned " + CATEGORIES[category].toLowerCase(Locale.ROOT) + " in your Maple Locker yet.";
            int hintY = gridRect.y() + cardH + (compactLayout ? 16 : 12);
            int hintLines = Math.min(3, (gridRect.bottom() - hintY) / 11);
            if (hintLines > 0) {
                for (String line : MapleUi.wrapSmall(font, msg, gridRect.w() - 12, hintLines)) {
                    MapleUi.centeredSmall(g, font, line, gridRect.x() + gridRect.w() / 2, hintY, t.muted);
                    hintY += 11;
                }
            }
        }

        // OptiFine cape toggle row (only shown in Capes tab)
        if (optiToggleRect != null) {
            boolean lookup = config().getBoolean(OPTIFINE_KEY, true);
            boolean hover = optiToggleRect.contains(mx, my);
            int boxSize = 10;
            int bx = optiToggleRect.x();
            int by = optiToggleRect.y() + (compactLayout ? 0 : 2);
            MapleComponentKit.checkbox(g, bx, by, boxSize, lookup, true, hover, false, t);
            String note = switch (OptifineCapes.state()) {
                case LOADING -> "Looking up OptiFine cape...";
                case FOUND -> "OptiFine cape preview enabled";
                case NONE -> "Look up my OptiFine cape (none found)";
                case OFF -> "Look up my OptiFine cape";
            };
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, note, optiToggleRect.w() - 16), bx + 15, by + 1, hover ? t.text : t.muted, false);
        }

        // Feedback toast banner centered between Unequip All & Equip when active
        if (bannerMsg != null && System.currentTimeMillis() < bannerUntilMs && equipBtnRect.x() - unequipBtnRect.right() >= 48) {
            int midX = (unequipBtnRect.right() + equipBtnRect.x()) / 2;
            String fitted = MapleUi.fitSmall(font, bannerMsg, equipBtnRect.x() - unequipBtnRect.right() - 8);
            MapleUi.centeredSmall(g, font, fitted, midX, unequipBtnRect.y() + 7, accentInk);
        }
    }

    private void drawCosmeticCard(
        GuiGraphics g, MenuLayout.Rect cr, CosmeticCardItem item,
        boolean selected, boolean equipped, boolean hover, int mx, int my, MapleTheme t, int accentInk
    ) {
        int fill = selected ? t.cardSelected : (hover ? t.cardHoverFill : t.cardSurface);
        int border = selected ? t.accent : (equipped ? Gfx.withAlpha(t.accent, 0x90) : (hover ? t.elevatedBorder : t.border));
        Gfx.fillRound(g, cr.x(), cr.y(), cr.w(), cr.h(), 8f, fill);
        if (t.glass) MapleUi.glassSheen(g, cr.x(), cr.y(), cr.w(), cr.h(), 8f, selected ? 0x1E : 0x10);
        Gfx.strokeRound(g, cr.x(), cr.y(), cr.w(), cr.h(), 8f, selected ? 1.2f : 0.5f, border);

        // Card artwork / preview
        int iconAreaH = cr.h() - 16;
        if (item.capeTexture() != null && item.capeTexW() > 0 && item.capeTexH() > 0) {
            int tw = item.capeTexW(), th = item.capeTexH();
            SpriteSheetSpec anim = item.capeAnimation();
            int cols = anim != null ? anim.columns() : 1;
            int rows = anim != null ? anim.rows() : 1;
            int frameIdx = anim != null && anim.isAnimated() ? anim.frameIndexAt(System.currentTimeMillis()) : 0;
            int col = frameIdx % cols;
            int row = frameIdx / cols;
            int fw = tw / cols;
            int fh = th / rows;
            int f = fw % 46 == 0 && fh % 22 == 0 && fw != 64 ? fw / 46 : Math.max(1, fw / 64);
            int ch = Math.max(18, Math.min(34, iconAreaH - 6));
            int cw = Math.max(12, Math.round(ch * 10f / 16f));
            Gfx.region(g, item.capeTexture(), cr.x() + (cr.w() - cw) / 2, cr.y() + (iconAreaH - ch) / 2 + 2,
                cw, ch, col * fw + f, row * fh + f, 10 * f, 16 * f, tw, th, 0xFFFFFFFF);
        } else if (item.kind() == CardKind.NONE) {
            int r = Math.min(20, iconAreaH - 12);
            int cx = cr.x() + (cr.w() - r) / 2;
            int cy = cr.y() + (iconAreaH - r) / 2 + 2;
            Gfx.strokeRound(g, cx, cy, r, r, r / 2f, 1.4f, selected ? t.text : t.muted);
            McCanvas.of(g).fill(cx + 4, cy + r / 2 - 1, cx + r - 4, cy + r / 2 + 1, selected ? t.text : t.muted);
        } else {
            int is = Math.min(22, iconAreaH - 10);
            Glyphs.draw(g, CATEGORY_ICONS[category], cr.x() + (cr.w() - is) / 2, cr.y() + (iconAreaH - is) / 2 + 2,
                is, equipped || selected ? accentInk : t.text);
        }

        // Equipped / Active orange circle checkmark in top-right corner
        if (equipped) {
            int bSize = 11;
            int bx = cr.right() - bSize - 4;
            int by = cr.y() + 4;
            Gfx.fillRound(g, bx, by, bSize, bSize, bSize / 2f, t.accent);
            Glyphs.draw(g, Icons.CHECK, bx + 2, by + 2, 7, t.onAccent);
        }

        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, item.title(), cr.w() - 8),
            cr.x() + cr.w() / 2, cr.bottom() - 12, selected || equipped ? t.text : t.muted);

        if (hover && !item.subtitle().isBlank()) {
            MapleTooltip.track(cr, item.title() + " · " + item.subtitle(), mx, my);
        }
    }

    private void drawCompactCosmeticRow(
        GuiGraphics g, MenuLayout.Rect cr, CosmeticCardItem item,
        boolean selected, boolean equipped, boolean hover, int mx, int my, MapleTheme t, int accentInk
    ) {
        int fill = selected ? t.cardSelected : (hover ? t.cardHoverFill : t.cardSurface);
        int border = selected ? t.accent : (equipped ? Gfx.withAlpha(t.accent, 0x90) : (hover ? t.elevatedBorder : t.border));
        Gfx.fillRound(g, cr.x(), cr.y(), cr.w(), cr.h(), 6f, fill);
        Gfx.strokeRound(g, cr.x(), cr.y(), cr.w(), cr.h(), 6f, selected ? 1.1f : 0.5f, border);

        int iconSize = Math.min(12, cr.h() - 8);
        int iconX = cr.x() + 7;
        int iconY = cr.y() + (cr.h() - iconSize) / 2;
        if (item.capeTexture() != null && item.capeTexW() > 0 && item.capeTexH() > 0) {
            Gfx.region(g, item.capeTexture(), iconX + 1, iconY, 8, iconSize,
                0, 0, 10, 16, item.capeTexW(), item.capeTexH(), 0xFFFFFFFF);
        } else if (item.kind() == CardKind.NONE) {
            Gfx.strokeRound(g, iconX, iconY + 1, iconSize, iconSize - 2, 4f, 1f, selected ? t.text : t.muted);
            McCanvas.of(g).fill(iconX + 3, iconY + iconSize / 2 - 1, iconX + iconSize - 3, iconY + iconSize / 2 + 1,
                selected ? t.text : t.muted);
        } else {
            Glyphs.draw(g, CATEGORY_ICONS[category], iconX, iconY, iconSize, equipped || selected ? accentInk : t.text);
        }

        int statusW = equipped ? 42 : 14;
        int titleMax = Math.max(24, cr.w() - 34 - statusW);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, item.title(), titleMax), cr.x() + 25,
            cr.y() + (cr.h() - 8) / 2, selected || equipped ? t.text : t.muted, false);
        if (equipped) {
            int bSize = 10;
            int bx = cr.right() - bSize - 6;
            int by = cr.y() + (cr.h() - bSize) / 2;
            Gfx.fillRound(g, bx, by, bSize, bSize, bSize / 2f, t.accent);
            Glyphs.draw(g, Icons.CHECK, bx + 2, by + 2, 6, t.onAccent);
        } else if (selected) {
            Glyphs.draw(g, Icons.CHECK, cr.right() - 12, cr.y() + (cr.h() - 8) / 2, 8, accentInk);
        }
        if (hover && !item.subtitle().isBlank()) {
            MapleTooltip.track(cr, item.title() + " · " + item.subtitle(), mx, my);
        }
    }

    private void drawRightThemesColumn(GuiGraphics g, int mx, int my, MapleTheme t, int accentInk) {
        MaplePanel.translucentCard(g, rightCard.x(), rightCard.y(), rightCard.w(), rightCard.h(), 12, t);
        int rx = rightCard.x() + 10;
        int ry = rightCard.y() + 10;
        MapleConfig cfg = config();
        String activeThemeName = Appearance.currentThemeName(cfg);
        int activeAccent = Appearance.currentAccent(cfg);

        // Header
        Glyphs.draw(g, Icons.DROPLET, rx, ry + 1, 11, accentInk);
        MapleUi.headingText(g, font, "Themes", rx + 16, ry, t.text);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, "Choose your client theme", rightCard.w() - 20), rx, ry + 13, t.muted, false);

        // 2x2 Primary Visual Theme Cards
        for (int i = 0; i < themeCardRects.size() && i < Appearance.PRIMARY_THEMES.length; i++) {
            MenuLayout.Rect cr = themeCardRects.get(i);
            String tName = Appearance.PRIMARY_THEMES[i];
            int idx = Appearance.themeIndex(tName);
            int[] pv = Appearance.previewColors(idx); // {panelRgb, popupRgb, cardRgb, textRgb, isLight, isGlass}
            boolean active = tName.equalsIgnoreCase(activeThemeName);
            boolean hover = cr.contains(mx, my);

            int cardFill = pv[5] == 1 ? 0x9C1B2332 : pv[0];
            Gfx.fillRound(g, cr.x(), cr.y(), cr.w(), cr.h(), 8f, cardFill);
            // Stylized miniature preview backdrop strip
            Gfx.fillRound(g, cr.x() + 4, cr.y() + 4, cr.w() - 8, Math.max(12, cr.h() - 20), 5f,
                pv[4] == 1 ? 0xFFE5E9F0 : Gfx.mix(pv[1], pv[2], 0.45f));
            if (pv[5] == 1) {
                MapleUi.glassSheen(g, cr.x(), cr.y(), cr.w(), cr.h(), 8f, 0x26);
            }
            int leafSize = Math.min(20, Math.max(13, cr.h() - 28));
            int leafColor = (idx == 5) ? 0xFF7C8CE8 : t.accent;
            MapleAssetTextures.drawMark(g, cr.x() + (cr.w() - leafSize) / 2, cr.y() + (cr.h() - 14 - leafSize) / 2 + 2,
                leafSize, leafSize, leafColor);

            Gfx.strokeRound(g, cr.x(), cr.y(), cr.w(), cr.h(), 8f, active ? 1.4f : 0.6f,
                active ? t.accent : (hover ? t.elevatedBorder : Gfx.withAlpha(pv[3], 0x3A)));

            if (active) {
                int bSize = 11;
                Gfx.fillRound(g, cr.right() - bSize - 4, cr.y() + 4, bSize, bSize, bSize / 2f, t.accent);
                Glyphs.draw(g, Icons.CHECK, cr.right() - bSize - 2, cr.y() + 6, 7, t.onAccent);
            }

            // Theme label along bottom of card
            int labelBg = pv[4] == 1 ? 0x45000000 : 0x55000000;
            Gfx.fillRound(g, cr.x() + 1, cr.bottom() - 13, cr.w() - 2, 12, 6f, labelBg);
            MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, tName, cr.w() - 8),
                cr.x() + cr.w() / 2, cr.bottom() - 10, pv[4] == 1 ? 0xFF1F2937 : 0xFFF3F4F6);
        }

        // Accent Color section
        if (!swatchRects.isEmpty()) {
            int labelY = swatchRects.get(0).y() - 14;
            MapleUi.smallText(g, font, "Accent colour", rx, labelY, t.text, false);

            for (int i = 0; i < swatchRects.size(); i++) {
                MenuLayout.Rect sr = swatchRects.get(i);
                int preset = Appearance.ACCENT_PRESETS[i];
                boolean isSel = (activeAccent & 0xFFFFFF) == (preset & 0xFFFFFF);
                boolean hover = sr.contains(mx, my);
                if (isSel) {
                    Gfx.strokeRound(g, sr.x() - 2, sr.y() - 2, sr.w() + 4, sr.h() + 4, (sr.w() + 4) / 2f, 1.2f, 0xFFFFFFFF);
                } else if (hover) {
                    Gfx.strokeRound(g, sr.x() - 1, sr.y() - 1, sr.w() + 2, sr.h() + 2, (sr.w() + 2) / 2f, 0.8f, t.elevatedBorder);
                }
                Gfx.fillRound(g, sr.x(), sr.y(), sr.w(), sr.h(), sr.w() / 2f, preset);
            }

            if (customColorRect != null) {
                boolean hover = customColorRect.contains(mx, my);
                Gfx.fillRound(g, customColorRect.x(), customColorRect.y(), customColorRect.w(), customColorRect.h(),
                    customColorRect.w() / 2f, hover ? t.cardHoverFill : t.subtleSurface);
                Gfx.strokeRound(g, customColorRect.x(), customColorRect.y(), customColorRect.w(), customColorRect.h(),
                    customColorRect.w() / 2f, 0.6f, hover ? accentInk : t.elevatedBorder);
                Glyphs.draw(g, Icons.ADD, customColorRect.x() + 3, customColorRect.y() + 3, customColorRect.w() - 6, hover ? t.text : t.muted);
                if (hover) MapleTooltip.track(customColorRect, "Custom accent colour", mx, my);
            }
        }
    }

    private void drawCapeThumb(GuiGraphics g, MapleTheme t) {
        Identifier capeTex = null;
        int tw = 0, th = 0;
        SpriteSheetSpec anim = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            MapleCosmeticManager.RenderableCosmetic mapleCape = MapleCosmeticManager.capeForPlayer(mc.player.getUUID());
            if (mapleCape != null && mapleCape.textureId() != null) {
                capeTex = mapleCape.textureId();
                tw = mapleCape.textureWidth();
                th = mapleCape.textureHeight();
                anim = mapleCape.animation();
            }
        }
        if (capeTex == null) {
            CapeSource source = effectiveCape();
            if (source == null) return;
            PlayerSkin s = skin.get();
            if (source == CapeSource.MINECRAFT) {
                if (s == null || s.cape() == null) return;
                capeTex = s.cape().texturePath();
                tw = 64;
                th = 32;
            } else {
                capeTex = OptifineCapes.texture();
                tw = OptifineCapes.width();
                th = OptifineCapes.height();
            }
        }
        int cols = anim != null ? anim.columns() : 1;
        int rows = anim != null ? anim.rows() : 1;
        int frameIdx = anim != null && anim.isAnimated() ? anim.frameIndexAt(System.currentTimeMillis()) : 0;
        int col = frameIdx % cols;
        int row = frameIdx / cols;
        int fw = tw / cols;
        int fh = th / rows;
        int f = fw % 46 == 0 && fh % 22 == 0 && fw != 64 ? fw / 46 : Math.max(1, fw / 64);
        int u = Math.max(1, Math.min(2, (sceneRect.h() - 30) / 48));
        int x = sceneRect.right() - 10 * u - 4;
        int y = sceneRect.y() + 4;
        Gfx.fillRound(g, x - 3, y - 3, 10 * u + 6, 16 * u + 14, 4, 0x66000000);
        Gfx.region(g, capeTex, x, y, 10 * u, 16 * u, col * fw + f, row * fh + f, 10 * f, 16 * f, tw, th, 0xFFFFFFFF);
        MapleUi.centeredSmall(g, font, "Cape", x + 5 * u, y + 16 * u + 2, t.muted);
    }

    private int maxGridScroll() {
        return gridRect == null ? 0 : Math.max(0, gridContentH - gridRect.h());
    }

    @Override
    protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.onMouseClicked(event, doubleClick)) return true;
        if (event.button() != 0) return false;
        double mx = event.x(), my = event.y();

        if (searchBox != null && searchRect != null && !searchRect.contains(mx, my)) {
            searchBox.setFocused(false);
        }

        // Left mode icon tabs
        for (int i = 0; i < modeTabRects.size(); i++) {
            if (modeTabRects.get(i).contains(mx, my)) {
                modeTab = i;
                if (i == 2) category = 0;
                else if (i == 3) category = 4;
                rebuildWidgets();
                return true;
            }
        }

        // Category pills
        for (int i = 0; i < catPillRects.size(); i++) {
            MenuLayout.Rect pill = catPillRects.get(i);
            if (pill.contains(mx, my)) {
                if (compactLayout) {
                    int direction = mx < pill.x() + pill.w() / 2.0 ? -1 : 1;
                    category = Math.floorMod(category + direction, CATEGORIES.length);
                } else {
                    category = i;
                }
                gridScroll = 0f;
                gridScrollTarget = 0f;
                rebuildWidgets();
                return true;
            }
        }

        // OptiFine checkbox
        if (optiToggleRect != null && optiToggleRect.contains(mx, my)) {
            MapleConfig cfg = config();
            boolean next = !cfg.getBoolean(OPTIFINE_KEY, true);
            cfg.put(OPTIFINE_KEY, String.valueOf(next));
            if (!next) OptifineCapes.reset();
            rebuildWidgets();
            return true;
        }

        // Cosmetic cards in grid
        if (gridRect != null && gridRect.contains(mx, my)) {
            for (int i = 0; i < visibleCardRects.size() && i < cards.size(); i++) {
                if (visibleCardRects.get(i).contains(mx, my)) {
                    CosmeticCardItem card = cards.get(i);
                    boolean wasSelected = card.key().equals(selectedKey);
                    selectedKey = card.key();
                    if (doubleClick || wasSelected || card.kind() == CardKind.NONE) {
                        applyCardAction(card);
                    }
                    return true;
                }
            }
        }

        // Right Themes cards (live instant update)
        MapleConfig cfg = config();
        for (int i = 0; i < themeCardRects.size() && i < Appearance.PRIMARY_THEMES.length; i++) {
            if (themeCardRects.get(i).contains(mx, my)) {
                Appearance.setTheme(cfg, Appearance.PRIMARY_THEMES[i]);
                Look.refresh(cfg);
                return true;
            }
        }

        // Accent color circular presets
        for (int i = 0; i < swatchRects.size() && i < Appearance.ACCENT_PRESETS.length; i++) {
            if (swatchRects.get(i).contains(mx, my)) {
                Appearance.setAccent(cfg, Appearance.ACCENT_PRESETS[i]);
                Look.refresh(cfg);
                return true;
            }
        }

        // Custom color picker
        if (customColorRect != null && customColorRect.contains(mx, my)) {
            String currentHex = ColorValue.hex(Appearance.currentAccent(cfg));
            minecraft.setScreen(new ColorPickerScreen(this, "Accent colour", currentHex, ColorValue.hex(Appearance.ACCENT_PRESETS[0]), hex -> {
                Appearance.setAccent(cfg, ColorValue.parse(hex));
                Look.refresh(cfg);
            }));
            return true;
        }

        return false;
    }

    @Override
    protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (gridRect != null && gridRect.contains(x, y)) {
            gridScrollTarget = Math.max(0f, Math.min(maxGridScroll(), gridScrollTarget - (float) (v * 28.0)));
            return true;
        }
        return super.onMouseScrolled(x, y, h, v);
    }

    private static final class InvisibleAction extends Button {
        private final String tip;
        InvisibleAction(int x, int y, int w, int h, String tip, Runnable action) {
            super(x, y, w, h, Component.empty(), b -> action.run(), DEFAULT_NARRATION);
            this.tip = tip;
        }
        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            if (isHovered() && tip != null) MapleTooltip.track(this, tip, mx, my);
        }
    }
}
