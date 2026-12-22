package dev.mapleclient.client;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleBridgeClient;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.client.cosmetics.OptifineCapes;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Maple's account-backed cosmetics wardrobe and live skin preview. */
public final class WardrobeScreen extends MapleScreen {
    private enum Scene {
        OVERWORLD("Overworld", 0xFF172534, 0xFF29443A),
        NETHER("Nether", 0xFF281719, 0xFF54241B),
        END("The End", 0xFF171629, 0xFF30274C);
        final String label;
        final int top, bottom;
        Scene(String label, int top, int bottom) { this.label = label; this.top = top; this.bottom = bottom; }
    }

    private enum CapeSource { MINECRAFT, OPTIFINE }

    private static final String[] CATEGORIES = {"Capes", "Wings", "Hats", "Pets", "Emotes"};
    private static final int[] CATEGORY_ICONS = {Icons.COSMETICS, Icons.SPARKLES, Icons.CUBE, Icons.HEART, Icons.CHAT};
    private static final String OPTIFINE_KEY = "wardrobe.optifine";
    private static Scene scene = Scene.OVERWORLD;
    private static int category;
    private static CapeSource picked;
    private static String query = "";
    private static int listScroll;

    private final Supplier<PlayerSkin> skin;
    private final List<WardrobeItemButton> itemButtons = new ArrayList<>();
    private PlayerSkinWidget model;
    private EditBox search;
    private int px, py, pw, ph, leftW, leftX, rightX, rightW;
    private int sceneX, sceneY, sceneW, sceneH, listX, listY, listW, listH;
    private int listBottom, footerY, searchY, searchW, categoryRows;
    private int rowOffset, visibleRows;
    private boolean operationPending, refreshing;
    private String busyId, message = "", sessionSignature = "", shownCapeState = "";

    public WardrobeScreen(Screen parent) {
        super(Component.literal("Maple Wardrobe"), parent);
        Minecraft mc = Minecraft.getInstance();
        this.skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
    }

    @Override protected Tab activeTab() { return Tab.WARDROBE; }

    @Override protected void init() {
        buildHeader();
        px = contentX;
        py = contentY;
        pw = contentW;
        ph = contentBottom - contentY;
        boolean dense = denseLayout();
        int pad = compact() ? 7 : 12;
        leftW = Math.max(84, Math.min(246, Math.round(pw * (dense ? 0.32f : 0.355f))));
        leftX = px + pad;
        rightX = px + leftW + pad * 2;
        rightW = Math.max(72, pw - leftW - pad * 3);

        int top = py + pad;
        int previewHeadingH = dense ? 14 : 18;
        sceneX = leftX;
        sceneY = top + previewHeadingH + (dense ? 2 : 5);
        sceneW = Math.max(72, leftW - pad);
        int controlsY = py + ph - pad - (dense ? 20 : 44);
        sceneH = Math.max(36, controlsY - sceneY - 7);

        Minecraft mc = Minecraft.getInstance();
        model = new PlayerSkinWidget(Math.max(1, sceneW - 12), Math.max(1, sceneH - 12), mc.getEntityModels(), skin);
        model.setPosition(sceneX + 6, sceneY + 6);
        addRenderableWidget(model);

        int controlGap = 5;
        int half = (sceneW - controlGap) / 2;
        if (dense) {
            MapleButton reset = MapleButton.icon(sceneX, controlsY, half, Icons.REFRESH, b -> rebuildWidgets());
            reset.mapleTooltip("Reset preview rotation");
            MapleButton changeScene = MapleButton.icon(sceneX + half + controlGap, controlsY, sceneW - half - controlGap, Icons.SUN,
                b -> { scene = Scene.values()[(scene.ordinal() + 1) % Scene.values().length]; });
            changeScene.mapleTooltip("Preview scene: " + scene.label);
            addRenderableWidget(reset);
            addRenderableWidget(changeScene);
        } else {
            addRenderableWidget(MapleButton.tab(sceneX, controlsY, half, 20, Component.literal("Reset view"), -1, false,
                b -> rebuildWidgets()));
            addRenderableWidget(MapleButton.tab(sceneX + half + controlGap, controlsY, sceneW - half - controlGap, 20,
                Component.literal(scene.label), -1, false, b -> { scene = Scene.values()[(scene.ordinal() + 1) % Scene.values().length]; }));
        }

        if (!dense) {
            int capeY = controlsY + 23;
            int capeW = (sceneW - controlGap) / 2;
            PlayerSkin currentSkin = skin.get();
            boolean hasMcCape = currentSkin != null && currentSkin.cape() != null;
            MapleConfig cfg = config();
            boolean lookup = cfg.getBoolean(OPTIFINE_KEY, true);
            if (lookup) OptifineCapes.request(mc.getUser().getName());
            OptifineCapes.State of = lookup ? OptifineCapes.state() : OptifineCapes.State.OFF;
            MapleButton mcCape = MapleButton.tab(sceneX, capeY, capeW, 20, Component.literal("Minecraft cape"), -1,
                effective() == CapeSource.MINECRAFT, b -> { picked = picked == CapeSource.MINECRAFT ? null : CapeSource.MINECRAFT; rebuildWidgets(); });
            mcCape.active = hasMcCape;
            MapleButton ofCape = MapleButton.tab(sceneX + capeW + controlGap, capeY, sceneW - capeW - controlGap, 20,
                Component.literal("OptiFine"), -1, effective() == CapeSource.OPTIFINE,
                b -> { picked = picked == CapeSource.OPTIFINE ? null : CapeSource.OPTIFINE; rebuildWidgets(); });
            ofCape.active = of == OptifineCapes.State.FOUND;
            addRenderableWidget(mcCape);
            addRenderableWidget(ofCape);
        } else if (config().getBoolean(OPTIFINE_KEY, true)) {
            OptifineCapes.request(mc.getUser().getName());
        }

        buildCollectionControls(pad, top, previewHeadingH);
        shownCapeState = OptifineCapes.state().name();
        sessionSignature = signature(MaplePlatformState.current());
        rebuildItemWidgets();
    }

    private void buildCollectionControls(int pad, int top, int headingH) {
        MaplePlatformState.Snapshot account = MaplePlatformState.current();
        int headingY = top;
        boolean dense = denseLayout();
        if (dense) { query = ""; listScroll = 0; }
        int categoryY = headingY + headingH + (dense ? 3 : 10);
        int gap = 4;
        int perRow = rightW >= 400 ? CATEGORIES.length : (rightW >= 250 ? 3 : 1);
        if (dense || perRow == 1) {
            addRenderableWidget(MapleButton.tab(rightX, categoryY, rightW, 20,
                Component.literal(CATEGORIES[category]), CATEGORY_ICONS[category], true,
                b -> { category = (category + 1) % CATEGORIES.length; listScroll = 0; rebuildWidgets(); }));
            categoryRows = 1;
            if (dense) {
                MapleButton refresh = MapleButton.icon(rightX + rightW - 22, headingY - 1, 20, Icons.REFRESH, b -> requestRefresh());
                refresh.active = account.signedIn() && !refreshing && !operationPending;
                refresh.mapleTooltip("Refresh your Maple collection");
                addRenderableWidget(refresh);
            }
        } else {
            int cellW = (rightW - gap * (perRow - 1)) / perRow;
            for (int i = 0; i < CATEGORIES.length; i++) {
                int index = i;
                int x = rightX + (i % perRow) * (cellW + gap);
                int y = categoryY + (i / perRow) * 24;
                addRenderableWidget(MapleButton.tab(x, y, cellW, 20, Component.literal(CATEGORIES[i]), CATEGORY_ICONS[i],
                    i == category, b -> { category = index; listScroll = 0; rebuildWidgets(); }));
            }
            categoryRows = (CATEGORIES.length + perRow - 1) / perRow;
        }
        int foot = py + ph - pad - 22;
        if (denseLayout()) {
            searchY = categoryY;
            searchW = 0;
            search = null;
            listY = categoryY + 25;
            footerY = py + ph - pad - 6;
            listBottom = footerY;
            listH = Math.max(0, listBottom - listY);
            visibleRows = listH >= 30 ? Math.max(1, listH / 36) : 0;
        } else {
            searchY = categoryY + categoryRows * 24 + 5;
            searchW = Math.max(32, rightW - 30);
            search = new EditBox(font, rightX + 27, searchY + 5, Math.max(22, searchW - 35), 12, Component.literal("Search Maple cosmetics"));
            search.setBordered(false);
            search.setMaxLength(48);
            search.setValue(query);
            search.setHint(MapleUi.small("Search your collection"));
            search.setResponder(value -> { query = value; listScroll = 0; rebuildItemWidgets(); });
            addRenderableWidget(search);

            MapleButton refresh = MapleButton.icon(rightX + rightW - 24, searchY, 22, Icons.REFRESH, b -> requestRefresh());
            refresh.active = account.signedIn() && !refreshing && !operationPending;
            refresh.mapleTooltip("Load the latest owned cosmetics from your Maple account");
            addRenderableWidget(refresh);
            listY = searchY + 31;
            footerY = foot;
            listBottom = footerY - 18;
            listH = Math.max(0, listBottom - listY);
            visibleRows = Math.max(0, listH / 48);
        }

        listX = rightX;
        listW = rightW;
    }

    private void rebuildItemWidgets() {
        for (WardrobeItemButton button : new ArrayList<>(itemButtons)) removeWidget(button);
        itemButtons.clear();
        List<MaplePlatformState.Cosmetic> matching = filteredItems();
        int maxScroll = Math.max(0, matching.size() - visibleRows);
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));
        rowOffset = listScroll;
        int count = Math.min(visibleRows, Math.max(0, matching.size() - rowOffset));
        MaplePlatformState.Snapshot account = MaplePlatformState.current();
        for (int i = 0; i < count; i++) {
            MaplePlatformState.Cosmetic item = matching.get(rowOffset + i);
            int rowHeight = denseLayout() ? 32 : 43;
            int rowStep = denseLayout() ? 36 : 48;
            int y = listY + i * rowStep;
            WardrobeItemButton button = new WardrobeItemButton(listX, y, listW, rowHeight, item, category,
                busyId != null && busyId.equals(item.id()),
                (cosmetic) -> setEquipped(cosmetic));
            button.active = account.signedIn() && !operationPending && item.id() != null && !item.id().isBlank();
            itemButtons.add(button);
            addRenderableWidget(button);
        }
    }

    private List<MaplePlatformState.Cosmetic> filteredItems() {
        List<MaplePlatformState.Cosmetic> items = new ArrayList<>();
        MaplePlatformState.Snapshot account = MaplePlatformState.current();
        String filter = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (!account.signedIn()) return items;
        for (MaplePlatformState.Cosmetic item : account.ownedCosmetics()) {
            if (item == null || !item.matchesCategory(CATEGORIES[category])) continue;
            String label = item.name() == null || item.name().isBlank() ? item.id() : item.name();
            if (!filter.isEmpty() && (label == null || !label.toLowerCase(Locale.ROOT).contains(filter))) continue;
            items.add(item);
        }
        items.sort(Comparator.comparing(MaplePlatformState.Cosmetic::equipped).reversed()
            .thenComparing(item -> item.name() == null ? "" : item.name(), String.CASE_INSENSITIVE_ORDER));
        return items;
    }

    private void setEquipped(MaplePlatformState.Cosmetic item) {
        if (item == null || item.id() == null || item.id().isBlank() || operationPending) return;
        operationPending = true;
        busyId = item.id();
        message = item.equipped() ? "Removing cosmetic…" : "Equipping cosmetic…";
        rebuildItemWidgets();
        MapleBridgeClient.setCosmeticEquipped(item.id(), !item.equipped(), result -> {
            operationPending = false;
            busyId = null;
            message = result.message();
            sessionSignature = "";
            rebuildItemWidgets();
            rebuildWidgets();
        });
    }

    private void requestRefresh() {
        if (!MaplePlatformState.current().signedIn() || refreshing || operationPending) return;
        refreshing = true;
        message = "Syncing your collection…";
        rebuildWidgets();
        MapleBridgeClient.refreshCosmetics(result -> {
            refreshing = false;
            message = result.message();
            sessionSignature = "";
            rebuildWidgets();
        });
    }

    @Override public void tick() {
        super.tick();
        String nextSignature = signature(MaplePlatformState.current());
        String capeState = OptifineCapes.state().name();
        if (!nextSignature.equals(sessionSignature) || !capeState.equals(shownCapeState)) {
            sessionSignature = nextSignature;
            shownCapeState = capeState;
            rebuildWidgets();
        }
    }

    private static String signature(MaplePlatformState.Snapshot snapshot) {
        StringBuilder out = new StringBuilder().append(snapshot.signedIn()).append('|');
        for (MaplePlatformState.Cosmetic item : snapshot.ownedCosmetics()) {
            if (item != null) out.append(item.id()).append(':').append(item.equipped()).append(';');
        }
        return out.toString();
    }

    private boolean denseLayout() { return width < 440 || height < 300; }

    /** The preview cape remains independent from the account cosmetics inventory. */
    private CapeSource effective() {
        PlayerSkin currentSkin = skin.get();
        boolean mcCape = currentSkin != null && currentSkin.cape() != null;
        boolean ofCape = OptifineCapes.state() == OptifineCapes.State.FOUND;
        if (picked == CapeSource.MINECRAFT && mcCape) return CapeSource.MINECRAFT;
        if (picked == CapeSource.OPTIFINE && ofCape) return CapeSource.OPTIFINE;
        return mcCape ? CapeSource.MINECRAFT : ofCape ? CapeSource.OPTIFINE : null;
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        MaplePanel.floating(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 7 : 12;
        MaplePlatformState.Snapshot account = MaplePlatformState.current();
        MaplePanel.verticalDivider(g, px + leftW + pad, py + pad, ph - pad * 2, t);

        MapleUi.headingText(g, font, "YOUR LOOK", leftX, py + pad, t.text);
        if (!denseLayout()) MapleUi.smallText(g, font, "Drag to rotate · your Minecraft skin is unchanged", leftX, py + pad + 13, t.muted, false);
        Scene currentScene = scene;
        g.fillGradient(sceneX, sceneY, sceneX + sceneW, sceneY + sceneH, currentScene.top, currentScene.bottom);
        Gfx.fillRound(g, sceneX + 8, sceneY + 8, Math.max(28, sceneW - 16), Math.max(28, sceneH - 16), 12, Gfx.withAlpha(t.accentLight, 0x0C));
        int markSize = Math.min(118, Math.max(48, sceneH / 2));
        MapleAssetTextures.drawMark(g, sceneX + (sceneW - markSize) / 2, sceneY + (sceneH - markSize) / 2,
            markSize, markSize, Gfx.withAlpha(t.accentLight, 0x16));
        Gfx.strokeRound(g, sceneX, sceneY, sceneW, sceneH, 10, 0.7f, t.elevatedBorder);
        drawCapeThumb(g, t);

        MapleUi.headingText(g, font, "COLLECTION", rightX, py + pad, t.text);
        List<MaplePlatformState.Cosmetic> all = account.ownedCosmetics();
        long equipped = all.stream().filter(MaplePlatformState.Cosmetic::equipped).count();
        String summary = account.signedIn() ? all.size() + " owned · " + equipped + " equipped" : "Maple account not connected";
        if (!denseLayout()) {
            MapleUi.rightSmall(g, font, MapleUi.fitSmall(font, summary, Math.max(20, rightW - 86)), rightX + rightW, py + pad + 3, t.muted);
            MapleUi.smallText(g, font, "Account collection", rightX, py + pad + 13, t.muted, false);
        }
        MaplePanel.divider(g, rightX, py + pad + (denseLayout() ? 14 : 26), rightW, t);

        int currentSearchY = searchY;
        int currentSearchW = searchW;
        if (!denseLayout()) {
            Gfx.fillRound(g, rightX, currentSearchY, currentSearchW, 22, 6, t.field);
            Gfx.strokeRound(g, rightX, currentSearchY, currentSearchW, 22, 6, 0.5f, t.elevatedBorder);
            MapleAssetTextures.drawIcon(g, rightX + 7, currentSearchY + 5, 12, Icons.SEARCH, t.muted);
            Gfx.fillRound(g, rightX + rightW - 24, currentSearchY, 22, 22, 6, t.field);
            Gfx.strokeRound(g, rightX + rightW - 24, currentSearchY, 22, 22, 6, 0.5f, t.elevatedBorder);
        }

        if (!denseLayout() && account.signedIn() && !all.isEmpty()) {
            String count = filteredItems().size() + " " + CATEGORIES[category].toLowerCase(Locale.ROOT);
            MapleUi.smallText(g, font, count, listX, listY - 13, t.muted, false);
        }

        List<MaplePlatformState.Cosmetic> matching = filteredItems();
        if (matching.isEmpty()) {
            drawEmptyCollection(g, t, account, listY, listH);
        } else if (matching.size() > visibleRows && listH > 20) {
            float shown = visibleRows / (float) matching.size();
            float offset = listScroll / (float) Math.max(1, matching.size() - visibleRows);
            MapleUi.scrollbar(g, rightX + rightW - 3, listY, listH, offset, shown, t);
        }
        if (!denseLayout() && footerY >= listY) {
            MaplePanel.divider(g, rightX, footerY - 4, rightW, t);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, message, rightW), rightX, footerY + 3, t.muted, false);
        }
        if (!denseLayout()) drawCapePreviewNote(g, t, pad);
    }

    private void drawEmptyCollection(GuiGraphics g, MapleTheme t, MaplePlatformState.Snapshot account, int y, int h) {
        if (h <= 18) {
            if (account.signedIn()) MapleUi.centeredSmall(g, font, "No items in this category", listX + listW / 2, y + 2, t.muted);
            else MapleUi.centeredSmall(g, font, "Sign into Maple Launcher", listX + listW / 2, y + 2, t.muted);
            return;
        }
        if (h <= 30) return;
        int cx = listX + listW / 2;
        int centerY = y + h / 2;
        if (!account.signedIn()) {
            MapleAssetTextures.drawMark(g, cx - 14, centerY - 34, 28, 28, Gfx.withAlpha(t.accentLight, 0xB0));
            MapleUi.centered(g, font, "Connect your Maple account", cx, centerY + 2, t.text);
            MapleUi.centeredSmall(g, font, "Sign into Maple Launcher to load cosmetics you own.", cx, centerY + 18, t.muted);
            return;
        }
        String title = query == null || query.isBlank() ? "Nothing in this category yet" : "No matching cosmetics";
        MapleAssetTextures.drawWardrobeIcon(g, category, cx - 14, centerY - 28, 28, Gfx.withAlpha(t.accentLight, 0xB0));
        MapleUi.centered(g, font, title, cx, centerY + 7, t.text);
        String detail = query == null || query.isBlank()
            ? "Refresh your collection after unlocking a Maple cosmetic."
            : "Try a different name or category.";
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, detail, listW - 18), cx, centerY + 23, t.muted);
    }

    private void drawCapePreviewNote(GuiGraphics g, MapleTheme t, int pad) {
        int y = py + ph - pad - 1;
        String note = switch (OptifineCapes.state()) {
            case LOADING -> "Looking up your OptiFine cape…";
            case FOUND -> "Account capes are shown only in this preview.";
            case NONE -> "Minecraft and OptiFine capes affect this preview only.";
            case OFF -> "Minecraft cape selection is preview only.";
        };
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, note, leftW - 4), leftX, y, t.muted, false);
    }

    /** Draws the chosen cape sheet over the preview scene while keeping Minecraft's real skin renderer untouched. */
    private void drawCapeThumb(GuiGraphics g, MapleTheme t) {
        CapeSource source = effective();
        if (source == null) return;
        PlayerSkin currentSkin = skin.get();
        Identifier capeTexture;
        int textureW, textureH;
        if (source == CapeSource.MINECRAFT) {
            if (currentSkin == null || currentSkin.cape() == null) return;
            capeTexture = currentSkin.cape().texturePath();
            textureW = 64;
            textureH = 32;
        } else {
            capeTexture = OptifineCapes.texture();
            textureW = OptifineCapes.width();
            textureH = OptifineCapes.height();
        }
        int frame = textureW % 46 == 0 && textureH % 22 == 0 && textureW != 64 ? textureW / 46 : Math.max(1, textureW / 64);
        int scale = Math.max(1, Math.min(3, (sceneH - 30) / 40));
        int x = sceneX + sceneW - 10 * scale - 9;
        int y = sceneY + 9;
        Gfx.fillRound(g, x - 4, y - 4, 10 * scale + 8, 16 * scale + 18, 6, 0xA3000000);
        Gfx.region(g, capeTexture, x, y, 10 * scale, 16 * scale, frame, frame, 10 * frame, 16 * frame,
            textureW, textureH, 0xFFFFFFFF);
        MapleUi.centeredSmall(g, font, "Cape", x + 5 * scale, y + 16 * scale + 4, 0xFFE5E8EE);
    }

    @Override protected boolean onMouseScrolled(double x, double y, double horizontal, double vertical) {
        if (x >= listX && x <= listX + listW && y >= listY && y <= listBottom) {
            int count = filteredItems().size();
            int maxScroll = Math.max(0, count - visibleRows);
            listScroll = Math.max(0, Math.min(maxScroll, listScroll + (vertical < 0 ? 1 : -1)));
            rebuildItemWidgets();
            return true;
        }
        return super.onMouseScrolled(x, y, horizontal, vertical);
    }

    private static final class WardrobeItemButton extends AbstractWidget {
        private final MaplePlatformState.Cosmetic cosmetic;
        private final int category;
        private final boolean pending;
        private final java.util.function.Consumer<MaplePlatformState.Cosmetic> action;

        WardrobeItemButton(int x, int y, int width, int height, MaplePlatformState.Cosmetic cosmetic, int category,
                           boolean pending, java.util.function.Consumer<MaplePlatformState.Cosmetic> action) {
            super(x, y, width, height, Component.literal(cosmetic.name() == null ? "Maple cosmetic" : cosmetic.name()));
            this.cosmetic = cosmetic;
            this.category = category;
            this.pending = pending;
            this.action = action;
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            MapleTheme t = MapleTheme.current(MapleConfig.get(Minecraft.getInstance().gameDirectory.toPath()));
            boolean hover = isHoveredOrFocused() && active;
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int fill = hover ? t.cardHoverFill : t.cardSurface;
            int border = cosmetic.equipped() ? Gfx.withAlpha(t.accent, 0xA0) : t.elevatedBorder;
            Gfx.fillRound(g, x, y, w, h, 8, fill);
            Gfx.strokeRound(g, x, y, w, h, 8, cosmetic.equipped() ? 1f : 0.5f, border);
            int iconSize = 27;
            Gfx.fillRound(g, x + 8, y + 8, iconSize, iconSize, 7, t.subtleSurface);
            MapleAssetTextures.drawWardrobeIcon(g, category, x + 13, y + 13, 17, cosmetic.equipped() ? t.accentLight : t.muted);

            Font font = Minecraft.getInstance().font;
            int actionW = Math.min(72, Math.max(54, w / 6));
            boolean validId = cosmetic.id() != null && !cosmetic.id().isBlank();
            String actionText = !validId ? "Unavailable" : pending ? "Saving" : cosmetic.equipped() ? "Unequip" : "Equip";
            int actionX = x + w - actionW - 8;
            int textX = x + 44;
            int textW = Math.max(24, actionX - textX - 8);
            String title = MapleUi.fitBody(font, cosmetic.name() == null || cosmetic.name().isBlank() ? cosmetic.id() : cosmetic.name(), textW);
            MapleUi.text(g, font, title, textX, y + 8, t.text, false);
            String preview = cosmetic.equipped()
                ? (MapleCosmeticManager.isCosmeticReady(cosmetic) ? "Preview ready"
                    : cosmetic.hasVerified3dModel(MaplePlatformState.current().approvedCdnHosts()) ? "Preview loading" : "Preview unavailable")
                : (cosmetic.hasVerified3dModel(MaplePlatformState.current().approvedCdnHosts()) ? "Preview on equip" : "Preview unavailable");
            String detail = CATEGORIES[category].substring(0, CATEGORIES[category].length() - 1)
                + " · " + (cosmetic.equipped() ? "Equipped" : "Owned") + " · " + preview;
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, detail, textW), textX, y + 23, t.muted, false);

            int chipColor = !validId ? t.subtleSurface : cosmetic.equipped() ? Gfx.withAlpha(t.accent, 0x32) : t.subtleSurface;
            Gfx.fillRound(g, actionX, y + 10, actionW, 23, 6, chipColor);
            if (cosmetic.equipped()) Gfx.strokeRound(g, actionX, y + 10, actionW, 23, 6, 0.5f, Gfx.withAlpha(t.accent, 0x90));
            MapleUi.centeredSmall(g, font, actionText, actionX + actionW / 2, y + 17, !validId ? t.muted : cosmetic.equipped() ? t.accentLight : t.text);
        }

        @Override public void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
            if (active && action != null) action.accept(cosmetic);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
