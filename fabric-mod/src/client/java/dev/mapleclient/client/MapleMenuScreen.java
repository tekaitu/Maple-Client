package dev.mapleclient.client;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.AppearancePage;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.KeybindsPage;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleAvatar;
import dev.mapleclient.client.ui.MapleChrome;
import dev.mapleclient.client.ui.MapleNavigationBar;
import dev.mapleclient.client.ui.MapleNotificationIndicator;
import dev.mapleclient.client.ui.MapleNotificationTray;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.ModPane;
import dev.mapleclient.client.ui.ProfilesPage;
import dev.mapleclient.client.ui.SettingsPanel;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.ClickGuiLayout;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Unified OneConfig-inspired Maple Mod Menu:
 * persistent opaque navigation sidebar (Mods, Profiles, Keybinds, Themes, Cosmetics, Preferences, Edit HUD,
 * live player status footer + notification bell), top back/forward breadcrumb bar, category filters + search,
 * 4-column mod showcase grid with solid status footer bars, and guarded Reset confirmation modals.
 */
public final class MapleMenuScreen extends MapleScreen {
    private static final int CARD_GAP = 8;

    private enum View { MODS, PROFILES, KEYBINDS, THEMES, PREFERENCES, MODULE }
    private record NavEntry(View view, String moduleId) { }

    private record FilterPill(ModCategory category, String label, int x, int y, int w, int h) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record SidebarAction(int id, String label, int icon, boolean active, ClickGuiLayout.Rect rect) {
        boolean contains(double mx, double my) { return rect != null && rect.contains(mx, my); }
    }

    private record Cell(MapleMod mod, int col, int y) { }

    private static final int SB_EDIT_HUD = 0, SB_MODS = 1, SB_PROFILES = 2, SB_KEYBINDS = 3,
        SB_THEMES = 4, SB_COSMETICS = 5, SB_PREFS = 6, SB_BELL = 7;

    private View view = View.MODS;
    private final List<NavEntry> history = new ArrayList<>();
    private int historyIdx = -1;

    private ModCategory category; // null = All
    private boolean favoritesOnly, dirty = true, cellsDirty = true, resizing;
    private String query = "";
    private EditBox search;
    private ClickGuiLayout layout;
    private MapleChrome chrome;
    private MapleNotificationTray sidebarNotifications;
    private Supplier<PlayerSkin> skinLookup;
    private String playerName = "Player";
    private int prefW, prefH, contentH;
    private float scroll, scrollTarget;
    private final Anim.Clock clock = new Anim.Clock();
    private List<MapleMod> mods = List.of();
    private List<Cell> cells = List.of();
    private List<FilterPill> filterPills = List.of();
    private final List<SidebarAction> sidebarActions = new ArrayList<>();
    private ClickGuiLayout.Rect bellRect;
    private MapleMod selected;
    private ModPane pane;
    private final ProfilesPage profiles;
    private final AppearancePage appearance = new AppearancePage();
    private final KeybindsPage keybindsPage = new KeybindsPage();
    private String pendingModule = "";
    private boolean pendingAppearance;
    private boolean profileMenu;
    private String toast = "";
    private long toastUntil;

    public MapleMenuScreen(Screen parent) { this(parent, false); }

    public MapleMenuScreen(Screen parent, boolean openProfiles) {
        super(Component.literal("Maple Mod Menu"), parent);
        MapleConfig cfg = config();
        String viewCfg = cfg.getString("ui.menu.view", "ALL");
        if (viewCfg.equals("FAVORITES")) favoritesOnly = true;
        else for (ModCategory c : ModCategory.values()) if (c.name().equals(viewCfg)) category = c;
        prefW = cfg.getInt("ui.menu.w", 0);
        prefH = cfg.getInt("ui.menu.h", 0);
        Minecraft mc = Minecraft.getInstance();
        profiles = new ProfilesPage(mc);
        playerName = mc.getUser() == null ? "Player" : mc.getUser().getName();
        skinLookup = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        sidebarNotifications = new MapleNotificationTray(convId -> mc.setScreen(new SocialScreen(parent).withConversation(convId)));
        if (openProfiles) {
            this.view = View.PROFILES;
            recordNav(View.PROFILES, "");
        } else {
            recordNav(View.MODS, "");
        }
    }

    public MapleMenuScreen withProfileMenu() { profileMenu = true; return this; }

    private void toast(String text) { toast = text; toastUntil = Anim.now() + 3200; }

    public MapleMenuScreen withModule(String id) { pendingModule = id == null ? "" : id; return this; }

    public MapleMenuScreen withAppearance() {
        pendingAppearance = true;
        view = View.THEMES;
        appearance.setPreferencesMode(false);
        return this;
    }

    public boolean openChoiceForTest(String key) { return pane != null && pane.openChoiceForTest(key); }

    @Override protected Tab activeTab() { return null; }

    private MapleChrome.Section activeChromeSection() {
        if (view == View.THEMES || view == View.PREFERENCES) return MapleChrome.Section.APPEARANCE;
        if (view == View.PROFILES) return MapleChrome.Section.PROFILES;
        return MapleChrome.Section.MODS;
    }

    private void recordNav(View v, String modId) {
        String id = modId == null ? "" : modId;
        if (historyIdx >= 0 && historyIdx < history.size()) {
            NavEntry cur = history.get(historyIdx);
            if (cur.view() == v && cur.moduleId().equals(id)) return;
        }
        while (history.size() > historyIdx + 1) history.remove(history.size() - 1);
        history.add(new NavEntry(v, id));
        historyIdx = history.size() - 1;
    }

    private void navigateTo(View v, String modId, boolean record) {
        SettingsPanel.closeOpenDropdown();
        if (record) recordNav(v, modId);
        if (v == View.MODULE) {
            String id = modId == null ? "" : modId;
            MapleMod m = ModRegistry.find(id).orElse(null);
            if (m != null) {
                selectInternal(m);
                return;
            }
            v = View.MODS;
        }
        pane = null;
        selected = null;
        view = v;
        if (v == View.PROFILES) {
            profiles.refresh();
        } else if (v == View.THEMES) {
            appearance.setPreferencesMode(false);
        } else if (v == View.PREFERENCES) {
            appearance.setPreferencesMode(true);
        } else if (v == View.KEYBINDS) {
            keybindsPage.setQuery(query);
        }
        if (layout != null) {
            layoutSubPages();
            syncWidgets();
        }
    }

    private boolean canGoBack() { return historyIdx > 0; }
    private boolean canGoForward() { return historyIdx >= 0 && historyIdx + 1 < history.size(); }

    private void goBack() {
        if (!canGoBack()) return;
        NavEntry entry = history.get(--historyIdx);
        navigateTo(entry.view(), entry.moduleId(), false);
    }

    private void goForward() {
        if (!canGoForward()) return;
        NavEntry entry = history.get(++historyIdx);
        navigateTo(entry.view(), entry.moduleId(), false);
    }

    @Override protected void init() {
        search = new EditBox(font, 0, 0, 100, 12, Component.literal("Search modules"));
        search.setBordered(false);
        search.setTextShadow(false);
        search.addFormatter((value, cursor) -> MapleUi.formatSearch(value));
        search.setHint(MapleUi.small("Search..."));
        search.setValue(query);
        search.setResponder(v -> {
            query = v;
            dirty = true;
            cellsDirty = true;
            scrollTarget = 0;
            keybindsPage.setQuery(v);
        });

        int reserve = computeReserve();
        ClickGuiLayout prelim = new ClickGuiLayout(width, height, prefW, prefH, 0, reserve);
        if (prelim.sidebar.w() <= 0) {
            chrome = new MapleChrome(this, activeChromeSection(), parent, this::closeAll, this::switchSection);
            chrome.attach(prelim.window.x(), prelim.window.w(), this::addRenderableWidget);
        } else {
            chrome = null;
        }

        addRenderableWidget(search);
        addRenderableWidget(profiles.nameBox());
        applyLayout();

        if (!pendingModule.isEmpty()) {
            String id = pendingModule;
            pendingModule = "";
            ModRegistry.find(id).ifPresent(m -> {
                recordNav(View.MODULE, m.id());
                selectInternal(m);
            });
        } else if (pendingAppearance) {
            pendingAppearance = false;
            showAppearance();
        } else if (view == View.PROFILES) {
            profiles.refresh();
            layoutSubPages();
        } else if (view == View.THEMES || view == View.PREFERENCES) {
            appearance.setPreferencesMode(view == View.PREFERENCES);
            layoutSubPages();
        } else if (view == View.KEYBINDS) {
            keybindsPage.setQuery(query);
            layoutSubPages();
        } else if (pane != null) {
            selectInternal(pane.mod());
        }
        syncWidgets();
    }

    private int computeReserve() {
        if (width < 540 || height < 262) return MapleChrome.reserve(width, height);
        return 10;
    }

    private void switchSection(MapleChrome.Section sec) {
        if (sec == MapleChrome.Section.APPEARANCE) navigateTo(View.THEMES, "", true);
        else if (sec == MapleChrome.Section.PROFILES) navigateTo(View.PROFILES, "", true);
        else navigateTo(View.MODS, "", true);
        if (chrome != null) rebuildWidgets();
    }

    private ClickGuiLayout.Rect subContentRect() {
        int sy = layout.header.h() > 0 ? layout.header.bottom() + 6 : layout.content.y();
        int sh = Math.max(40, layout.content.bottom() - sy);
        return new ClickGuiLayout.Rect(layout.content.x(), sy, layout.content.w(), sh);
    }

    private void applyLayout() {
        int reserve = computeReserve();
        layout = new ClickGuiLayout(width, height, prefW, prefH, 0, reserve);
        positionSearchBox();
        buildFilterPills();
        buildSidebarActions();
        layoutSubPages();
        cellsDirty = true;
    }

    private void positionSearchBox() {
        if (search == null || layout == null) return;
        ClickGuiLayout.Rect s = activeSearchRect();
        search.setX(s.x() + 18);
        search.setHeight(9);
        search.setY(s.y() + (s.h() - 9) / 2);
        search.setWidth(Math.max(10, s.w() - 18 - 14));
        search.setHint(MapleUi.small(view == View.KEYBINDS ? "Search keybinds..." : "Search..."));
    }

    private ClickGuiLayout.Rect activeSearchRect() {
        if (view == View.KEYBINDS && layout.header.h() > 0) {
            int sw = Math.min(140, Math.max(76, layout.header.w() / 3));
            int rightEdge = layout.closeButton.w() > 0 ? layout.closeButton.x() - 6 : layout.header.right();
            int sx = Math.max(layout.forwardButton.right() + 70, rightEdge - sw);
            return new ClickGuiLayout.Rect(sx, layout.header.y(), Math.max(40, rightEdge - sx), layout.header.h());
        }
        return layout.search;
    }

    private void layoutSubPages() {
        ClickGuiLayout.Rect sub = subContentRect();
        if (pane != null) pane.layout(font, sub.x(), sub.y(), sub.w(), sub.h(), true);
        profiles.layout(font, sub.x(), sub.y(), sub.w(), sub.h());
        appearance.layout(font, sub.x(), sub.y(), sub.w(), sub.h());
        keybindsPage.layout(font, sub.x(), sub.y(), sub.w(), sub.h());
    }

    private void buildSidebarActions() {
        sidebarActions.clear();
        bellRect = null;
        if (layout.sidebar.w() <= 0) return;

        ClickGuiLayout.Rect sb = layout.sidebar;
        int pad = 7;
        int x = sb.x() + pad;
        int w = Math.max(20, sb.w() - pad * 2);
        int y = sb.y() + 34;

        sidebarActions.add(new SidebarAction(SB_EDIT_HUD, "Edit HUD", Icons.HUD, false, new ClickGuiLayout.Rect(x, y, w, 20)));
        y += 38; // 20 (button) + 6 (gap) + 12 (MODS & OPTIONS heading)
        sidebarActions.add(new SidebarAction(SB_MODS, "Mods", Icons.SETTINGS, view == View.MODS || view == View.MODULE, new ClickGuiLayout.Rect(x, y, w, 18)));
        y += 20;
        sidebarActions.add(new SidebarAction(SB_PROFILES, "Profiles", Icons.LAYERS, view == View.PROFILES, new ClickGuiLayout.Rect(x, y, w, 18)));
        y += 20;
        sidebarActions.add(new SidebarAction(SB_KEYBINDS, "Keybinds", Icons.KEY, view == View.KEYBINDS, new ClickGuiLayout.Rect(x, y, w, 18)));
        y += 37; // 18 (button) + 7 (gap) + 12 (PERSONALIZATION heading)
        sidebarActions.add(new SidebarAction(SB_THEMES, "Themes", Icons.DROPLET, view == View.THEMES, new ClickGuiLayout.Rect(x, y, w, 18)));
        y += 20;
        sidebarActions.add(new SidebarAction(SB_COSMETICS, "Cosmetics", Icons.COSMETICS, false, new ClickGuiLayout.Rect(x, y, w, 18)));
        y += 20;
        sidebarActions.add(new SidebarAction(SB_PREFS, "Preferences", Icons.TOOLS, view == View.PREFERENCES, new ClickGuiLayout.Rect(x, y, w, 18)));

        int bellSize = 18;
        int footerY = sb.bottom() - 26;
        bellRect = new ClickGuiLayout.Rect(sb.right() - pad - bellSize, footerY + 3, bellSize, bellSize);
    }

    private void buildFilterPills() {
        List<FilterPill> pills = new ArrayList<>();
        var bar = layout.filterBar;
        int x = bar.x();
        int y = bar.y();
        int h = bar.h();
        int maxRight = bar.right();
        int gap = 4;

        int allW = MapleUi.smallWidth(font, "All") + 16;
        if (x + allW <= maxRight) {
            pills.add(new FilterPill(null, "All", x, y, allW, h));
            x += allW + gap;
        }
        for (ModCategory c : ModCategory.values()) {
            if (c == ModCategory.SOCIAL || !hasAnyIn(c)) continue;
            int pw = MapleUi.smallWidth(font, c.label) + 14;
            if (x + pw > maxRight) break;
            pills.add(new FilterPill(c, c.label, x, y, pw, h));
            x += pw + gap;
        }
        filterPills = pills;
    }

    private static boolean hasAnyIn(ModCategory c) {
        for (MapleMod m : ModRegistry.userVisible()) if (m.category() == c) return true;
        return false;
    }

    private void syncWidgets() {
        boolean showSearch = view == View.MODS || (view == View.KEYBINDS && layout != null && layout.header.h() > 0);
        if (search != null) {
            search.visible = showSearch;
            search.active = showSearch;
            if (!showSearch && search.isFocused()) search.setFocused(false);
            else positionSearchBox();
        }
        var box = profiles.nameBox();
        boolean showProfileInput = view == View.PROFILES;
        box.visible = showProfileInput;
        box.active = showProfileInput;
        if (!showProfileInput && box.isFocused()) box.setFocused(false);
    }

    private void select(MapleMod mod) {
        recordNav(View.MODULE, mod.id());
        selectInternal(mod);
    }

    private void selectInternal(MapleMod mod) {
        selected = mod;
        view = View.MODULE;
        pane = new ModPane(mod, () -> minecraft.setScreen(new HudEditorScreen(this, mod.id())), this::closePane);
        layoutSubPages();
        syncWidgets();
    }

    public void showAppearance() {
        navigateTo(View.THEMES, "", true);
    }

    private void closePane() {
        SettingsPanel.closeOpenDropdown();
        navigateTo(View.MODS, "", true);
    }

    private void openProfiles() {
        navigateTo(View.PROFILES, "", true);
    }

    private boolean listVisible() { return view == View.MODS && pane == null; }
    private boolean searching() { return !query.isBlank(); }

    private boolean anyModalOpen() {
        return (pane != null && pane.isModalOpen())
            || ((view == View.THEMES || view == View.PREFERENCES) && appearance.isModalOpen())
            || (view == View.KEYBINDS && keybindsPage.isModalOpen())
            || (sidebarNotifications != null && sidebarNotifications.isOpen())
            || (chrome != null && chrome.isNotificationsOpen())
            || profileMenu;
    }

    private void rebuild() {
        if (dirty) {
            MapleConfig cfg = config();
            String q = query.toLowerCase(Locale.ROOT).trim();
            List<MapleMod> out = new ArrayList<>();
            for (MapleMod m : ModRegistry.userVisible()) {
                if (m.category() == ModCategory.SOCIAL) continue;
                if (searching()) {
                    if ((m.name() + " " + m.description() + " " + m.category().label).toLowerCase(Locale.ROOT).contains(q)) {
                        out.add(m);
                    }
                } else if (favoritesOnly) {
                    if (m.favorite(cfg)) out.add(m);
                } else if (category == null || m.category() == category) {
                    out.add(m);
                }
            }
            out.sort(Comparator.comparingInt((MapleMod m) -> m.available() ? 0 : 1)
                .thenComparing(m -> m.name().toLowerCase(Locale.ROOT)));
            mods = out;
            dirty = false;
            cellsDirty = true;
        }
        if (cellsDirty) {
            int cols = layout.columns;
            int step = cardH() + CARD_GAP;
            int y = 0, col = 0;
            List<Cell> out = new ArrayList<>(mods.size());
            for (MapleMod m : mods) {
                out.add(new Cell(m, col, y));
                if (++col == cols) {
                    col = 0;
                    y += step;
                }
            }
            if (col != 0) y += step;
            cells = out;
            contentH = Math.max(0, y - CARD_GAP);
            cellsDirty = false;
        }
    }

    // Card grid geometry
    private int cardH() {
        if (layout.window.h() < 230) return 68;
        return layout.columns >= 3 ? 82 : 74;
    }

    private int cellW() {
        int sb = maxScroll() > 0 ? 7 : 0;
        return Math.max(64, (layout.list.w() - sb - CARD_GAP * (layout.columns - 1)) / layout.columns);
    }

    private int maxScroll() { return Math.max(0, contentH - layout.list.h()); }
    private int cellX(Cell c) { return layout.list.x() + c.col() * (cellW() + CARD_GAP); }
    private int cellY(Cell c) { return layout.list.y() + c.y() - Math.round(scroll); }

    private static ClickGuiLayout.Rect cardFooterRect(int x, int y, int w, int h) {
        int barH = h >= 76 ? 22 : 20;
        return new ClickGuiLayout.Rect(x, y + h - barH, w, barH);
    }

    private static ClickGuiLayout.Rect gearRect(int x, int y, int w, int h) {
        ClickGuiLayout.Rect bar = cardFooterRect(x, y, w, h);
        return new ClickGuiLayout.Rect(bar.right() - bar.h(), bar.y(), bar.h(), bar.h());
    }

    private static ClickGuiLayout.Rect starRect(int x, int y, int w) {
        return new ClickGuiLayout.Rect(x + w - 19, y + 5, 14, 14);
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        float dt = clock.tick();
        if (search != null) {
            search.setTextColor(t.text);
            search.setTextColorUneditable(t.muted);
        }
        rebuild();
        syncWidgets();
        scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget));
        scroll = Anim.approach(scroll, scrollTarget, dt, 16f);

        if (chrome != null) chrome.drawHeader(g, t);

        var w = layout.window;
        MaplePanel.floating(g, w.x(), w.y(), w.w(), w.h(), 10, t);

        if (layout.sidebar.w() > 0) {
            drawSidebar(g, mx, my, t);
        }
        if (layout.header.h() > 0) {
            drawTopHeader(g, mx, my, t);
        }

        boolean suppressTips = anyModalOpen();
        if (view == View.PROFILES) {
            profiles.render(g, mx, my, t);
            if (!suppressTips) {
                String tip = profiles.tooltip(mx, my);
                if (tip != null) MapleTooltip.track("prof:" + tip, tip, mx, my);
            }
        } else if (view == View.THEMES || view == View.PREFERENCES) {
            appearance.render(g, mx, my, t);
            if (!suppressTips) {
                String tip = appearance.tooltip(mx, my);
                if (tip != null) MapleTooltip.track(appearance.tooltipKey(mx, my), tip, mx, my);
            }
        } else if (view == View.KEYBINDS) {
            keybindsPage.render(g, mx, my, t);
            if (!suppressTips && keybindsPage.tooltip() != null) {
                MapleTooltip.track(keybindsPage.tooltipKey(), keybindsPage.tooltip(), mx, my);
            }
        } else if (view == View.MODULE && pane != null) {
            pane.render(g, mx, my, dt, t);
            if (!suppressTips) {
                String tip = pane.tooltip(mx, my);
                if (tip != null) MapleTooltip.track("pane:" + tip, tip, mx, my);
            }
        } else {
            drawToolbar(g, mx, my, t, suppressTips);
            drawGrid(g, mx, my, t, suppressTips);
        }

        boolean gripHover = !suppressTips && (layout.grip.contains(mx, my) || resizing);
        int accentInk = t.light ? t.accent : t.accentLight;
        Glyphs.draw(g, Icons.GRIP, layout.grip.x() + 1, layout.grip.y() + 1, 10, gripHover ? accentInk : Gfx.scaleAlpha(t.muted, 0.55f));
        if (gripHover) MapleTooltip.track(layout.grip, "Drag to resize. Double-click to reset.", mx, my);
    }

    private void drawSidebar(GuiGraphics g, int mx, int my, MapleTheme t) {
        ClickGuiLayout.Rect sb = layout.sidebar;
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, sb.x(), sb.y(), sb.w(), sb.h(), 8, t.railBg);
        Gfx.strokeRound(g, sb.x(), sb.y(), sb.w(), sb.h(), 8, 0.5f, t.border);

        // Top brand
        ClickGuiLayout.Rect b = layout.brand;
        int markSize = 15;
        MapleAssetTextures.drawMark(g, b.x(), b.y() + 3, markSize, markSize, accentInk);
        MapleUi.headingText(g, font, MapleUi.fit(font, "MAPLE CLIENT", Math.max(24, b.w() - markSize - 6), MapleUi::heading), b.x() + markSize + 6, b.y() + 6, t.text);

        // Section headings aligned cleanly above nav groups with zero overlap
        int x = sb.x() + 8;
        int labelMaxW = Math.max(24, sb.w() - 16);
        int hdr1Y = sb.y() + 60;
        int hdr2Y = sb.y() + 137;
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, "MODS & OPTIONS", labelMaxW), x, hdr1Y, t.muted, false);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, "PERSONALIZATION", labelMaxW), x, hdr2Y, t.muted, false);

        boolean suppress = anyModalOpen();
        for (SidebarAction a : sidebarActions) {
            ClickGuiLayout.Rect r = a.rect();
            boolean hover = !suppress && a.contains(mx, my);
            if (a.id() == SB_EDIT_HUD) {
                Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 6, hover ? t.cardHoverFill : t.subtleSurface);
                Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 6, 0.5f, hover ? accentInk : t.elevatedBorder);
                Glyphs.draw(g, a.icon(), r.x() + 8, r.y() + 4, 11, hover ? accentInk : t.text);
                MapleUi.text(g, font, a.label(), r.x() + 24, r.y() + (r.h() - MapleUi.LINE) / 2, t.text, false);
                if (hover) MapleTooltip.track("sb:hud", "Open live HUD layout editor", mx, my);
                continue;
            }
            int fill = a.active() ? t.accent : (hover ? t.cardHoverFill : 0x00000000);
            int fg = a.active() ? t.onAccent : (hover ? t.text : t.muted);
            if (fill != 0) Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 5, fill);
            Glyphs.draw(g, a.icon(), r.x() + 7, r.y() + 4, 11, fg);
            MapleUi.text(g, font, MapleUi.fitBody(font, a.label(), r.w() - 28), r.x() + 23, r.y() + (r.h() - MapleUi.LINE) / 2, fg, false);
        }

        // Bottom profile & bell footer
        int footerTop = sb.bottom() - 31;
        MaplePanel.divider(g, sb.x() + 6, footerTop, sb.w() - 12, t);
        int py = sb.bottom() - 25;
        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        int statusDot = snap.signedIn() ? MapleNavigationBar.statusColor(MapleSocialClient.selfStatus(), t) : 0;
        MapleAvatar.drawWithStatus(g, skinLookup != null ? skinLookup.get() : null, playerName, sb.x() + 7, py + 1, 18, statusDot, t);

        int textMax = (bellRect != null ? bellRect.x() - 4 : sb.right() - 6) - (sb.x() + 30);
        int nameX = sb.x() + 30;
        if (snap.signedIn() && snap.verifiedPlayer()) {
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), nameX, py + 1, 9);
            nameX += 11;
            textMax -= 11;
        }
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, playerName, Math.max(16, textMax)), nameX, py + 2, t.text, false);
        MapleUi.smallText(g, font, "Fabric", sb.x() + 30, py + 12, t.muted, false);

        if (bellRect != null) {
            boolean bellOpen = sidebarNotifications != null && sidebarNotifications.isOpen();
            boolean bellHover = !suppress && bellRect.contains(mx, my);
            if (bellOpen || bellHover) {
                Gfx.fillRound(g, bellRect.x(), bellRect.y(), bellRect.w(), bellRect.h(), 5, bellOpen ? t.accentMuted : t.cardHoverFill);
            }
            Glyphs.draw(g, Icons.BELL, bellRect.x() + 3, bellRect.y() + 3, 12, bellOpen ? accentInk : (bellHover ? t.text : t.muted));
            if (MapleNotificationIndicator.hasAlerts()) {
                MapleNotificationIndicator.drawDot(g, bellRect.right() - 5, bellRect.y() + 2, 4, t);
            }
            if (bellHover) MapleTooltip.track(bellRect, "Notifications", mx, my);
        }
    }

    private void drawTopHeader(GuiGraphics g, int mx, int my, MapleTheme t) {
        boolean suppress = anyModalOpen();
        ClickGuiLayout.Rect hdr = layout.header;
        int accentInk = t.light ? t.accent : t.accentLight;

        // Back button
        ClickGuiLayout.Rect back = layout.backButton;
        boolean backEn = canGoBack();
        boolean backHov = !suppress && backEn && back.contains(mx, my);
        Gfx.fillRound(g, back.x(), back.y(), back.w(), back.h(), 5, backHov ? t.cardHoverFill : t.cardSurface);
        Gfx.strokeRound(g, back.x(), back.y(), back.w(), back.h(), 5, 0.5f, backHov ? t.elevatedBorder : t.border);
        Glyphs.draw(g, Icons.BACK, back.x() + 5, back.y() + 5, 12, backEn ? (backHov ? t.text : t.muted) : Gfx.scaleAlpha(t.muted, 0.35f));
        if (backHov) MapleTooltip.track(back, "Back", mx, my);

        // Forward button
        ClickGuiLayout.Rect fwd = layout.forwardButton;
        boolean fwdEn = canGoForward();
        boolean fwdHov = !suppress && fwdEn && fwd.contains(mx, my);
        Gfx.fillRound(g, fwd.x(), fwd.y(), fwd.w(), fwd.h(), 5, fwdHov ? t.cardHoverFill : t.cardSurface);
        Gfx.strokeRound(g, fwd.x(), fwd.y(), fwd.w(), fwd.h(), 5, 0.5f, fwdHov ? t.elevatedBorder : t.border);
        drawForwardArrow(g, fwd, fwdEn ? (fwdHov ? t.text : t.muted) : Gfx.scaleAlpha(t.muted, 0.35f));
        if (fwdHov) MapleTooltip.track(fwd, "Forward", mx, my);

        String pageTitle = switch (view) {
            case MODS -> "Mods";
            case PROFILES -> "Profiles";
            case KEYBINDS -> "Keybinds";
            case THEMES -> "Themes";
            case PREFERENCES -> "Preferences";
            case MODULE -> pane != null ? "Mods  >  " + pane.mod().name() : "Mods";
        };
        int tx = fwd.right() + 10;
        int maxTitleW = Math.max(40, (view == View.KEYBINDS ? activeSearchRect().x() : layout.closeButton.x()) - tx - 8);
        MapleUi.headingText(g, font, MapleUi.fit(font, pageTitle, maxTitleW, MapleUi::heading), tx, hdr.y() + 6, t.text);

        if (view == View.KEYBINDS && search != null) {
            drawSearchBoxChrome(g, activeSearchRect(), mx, my, t, suppress);
        }

        // Close button
        ClickGuiLayout.Rect close = layout.closeButton;
        boolean closeHov = !suppress && close.contains(mx, my);
        Gfx.fillRound(g, close.x(), close.y(), close.w(), close.h(), 5, closeHov ? t.danger : t.subtleSurface);
        Gfx.strokeRound(g, close.x(), close.y(), close.w(), close.h(), 5, 0.5f, closeHov ? t.danger : t.border);
        Glyphs.draw(g, Icons.CLOSE, close.x() + 5, close.y() + 5, 12, closeHov ? 0xFFFFFFFF : t.muted);
        if (closeHov) MapleTooltip.track(close, "Close menu (Esc)", mx, my);
    }

    private void drawForwardArrow(GuiGraphics g, ClickGuiLayout.Rect fwd, int ink) {
        int cx = fwd.centerX();
        int cy = fwd.centerY();
        McCanvas c = McCanvas.of(g);
        c.fill(cx - 4, cy, cx + 4, cy + 1, ink);
        c.fill(cx + 1, cy - 3, cx + 2, cy + 4, ink);
        c.fill(cx + 2, cy - 2, cx + 3, cy + 3, ink);
        c.fill(cx + 3, cy - 1, cx + 4, cy + 2, ink);
    }

    private void drawSearchBoxChrome(GuiGraphics g, ClickGuiLayout.Rect s, int mx, int my, MapleTheme t, boolean suppressTips) {
        int accentInk = t.light ? t.accent : t.accentLight;
        boolean focus = search != null && search.isFocused();
        MapleUi.card(g, s.x(), s.y(), s.w(), s.h(), 5, focus ? Look.FIELD_HOVER : Look.FIELD, focus ? Gfx.withAlpha(accentInk, 0xC0) : t.border);
        Glyphs.draw(g, Icons.SEARCH, s.x() + 6, s.y() + (s.h() - 10) / 2, 10, focus ? accentInk : t.muted);
        if (searching()) {
            var cr = clearRect();
            boolean hover = !suppressTips && cr.contains(mx, my);
            if (hover) Gfx.fillRound(g, cr.x(), cr.y(), cr.w(), cr.h(), cr.h() / 2f, t.cardHoverFill);
            Glyphs.draw(g, Icons.CLOSE, cr.x() + 2, cr.y() + 2, 8, hover ? t.text : t.muted);
            if (hover) MapleTooltip.track(cr, "Clear search", mx, my);
        }
    }

    private void drawToolbar(GuiGraphics g, int mx, int my, MapleTheme t, boolean suppressTips) {
        for (FilterPill p : filterPills) {
            boolean active = !searching() && !favoritesOnly && p.category() == category;
            boolean hover = !suppressTips && p.contains(mx, my);
            int fill = active ? t.accent : (hover ? t.cardHoverFill : t.cardSurface);
            int border = active ? Gfx.withAlpha(0xFFFFFFFF, 0x30) : (hover ? t.elevatedBorder : t.border);
            int fg = active ? t.onAccent : (hover ? t.text : t.muted);
            Gfx.fillRound(g, p.x(), p.y(), p.w(), p.h(), 5, fill);
            Gfx.strokeRound(g, p.x(), p.y(), p.w(), p.h(), 5, 0.5f, border);
            MapleUi.centeredSmall(g, font, p.label(), p.x() + p.w() / 2, p.y() + (p.h() - 7) / 2, fg);
        }

        drawSearchBoxChrome(g, layout.search, mx, my, t, suppressTips);

        headerButton(g, layout.favoritesButton, Icons.STAR, null, mx, my, t, favoritesOnly ? "Show all modules" : "Favorites only", favoritesOnly, suppressTips);
        String active = profiles.activeName();
        String pl = layout.profileLabel ? (active.isEmpty() ? "Profiles" : MapleUi.fitSmall(font, active, 42)) : null;
        headerButton(g, layout.profileButton, Icons.LAYERS, pl, mx, my, t, "Profiles: switch or save setup", profileMenu, suppressTips);
        headerButton(g, layout.shareButton, Icons.EXTERNAL, null, mx, my, t, "Copy profile share code", false, suppressTips);
        headerButton(g, layout.hudButton, Icons.HUD, layout.hudLabel ? "HUD" : null, mx, my, t, "Open HUD Editor", false, suppressTips);
    }

    private ClickGuiLayout.Rect clearRect() {
        var s = activeSearchRect();
        return new ClickGuiLayout.Rect(s.right() - 14, s.y() + (s.h() - 12) / 2, 12, 12);
    }

    private void headerButton(GuiGraphics g, ClickGuiLayout.Rect r, int glyph, String label, int mx, int my, MapleTheme t, String tip, boolean activeState, boolean suppressTips) {
        boolean hover = !suppressTips && r.contains(mx, my);
        int accentInk = t.light ? t.accent : t.accentLight;
        int fill = activeState ? t.accentMuted : (hover ? t.cardHoverFill : t.cardSurface);
        int border = activeState ? Gfx.withAlpha(t.accent, 0x90) : (hover ? t.elevatedBorder : t.border);
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 5, fill);
        Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 5, 0.5f, border);
        int ink = activeState ? accentInk : (hover ? t.text : t.muted);
        if (label == null) {
            Glyphs.draw(g, glyph, r.x() + (r.w() - 12) / 2, r.y() + (r.h() - 12) / 2, 12, ink);
        } else {
            Glyphs.draw(g, glyph, r.x() + 6, r.y() + (r.h() - 11) / 2, 11, ink);
            MapleUi.smallText(g, font, label, r.x() + 21, r.y() + (r.h() - 7) / 2, activeState ? t.text : ink, false);
        }
        if (hover) MapleTooltip.track(r, tip, mx, my);
    }

    private void drawGrid(GuiGraphics g, int mx, int my, MapleTheme t, boolean suppressTips) {
        var l = layout.list;
        McCanvas.of(g).pushClip(l.x(), l.y(), l.w(), l.h());
        int cw = cellW();
        int ch = cardH();
        MapleConfig cfg = config();
        for (Cell c : cells) {
            int y = cellY(c);
            if (y + ch < l.y() || y > l.bottom()) continue;
            drawModuleCard(g, c.mod(), cellX(c), y, cw, ch, mx, my, cfg, t, suppressTips);
        }
        McCanvas.of(g).popClip();
        if (maxScroll() > 0) {
            MapleUi.scrollbar(g, l.right() - 3, l.y(), l.h(), scroll / maxScroll(), (float) l.h() / Math.max(1, contentH), t);
        }
        if (cells.isEmpty()) {
            String msg = searching() ? "No modules match your search." : (favoritesOnly ? "No favorites yet. Click the star on any module card." : "No modules in this category.");
            MapleUi.centeredSmall(g, font, msg, l.x() + l.w() / 2, l.y() + l.h() / 2 - 4, t.muted);
        }
    }

    private void drawModuleCard(GuiGraphics g, MapleMod m, int x, int y, int cw, int ch, int mx, int my, MapleConfig cfg, MapleTheme t, boolean suppressTips) {
        boolean avail = m.available();
        boolean on = m.enabled(cfg);
        boolean coreProtected = m.isCoreProtected();
        boolean sel = selected == m;
        boolean hover = !suppressTips && mx >= x && mx < x + cw && my >= y && my < y + ch && layout.list.contains(mx, my);
        int accentInk = t.light ? t.accent : t.accentLight;

        int bg = hover ? t.cardHoverFill : t.cardSurface;
        int border = sel ? accentInk : (hover ? t.elevatedBorder : (on && avail ? Gfx.withAlpha(t.accent, 0x55) : t.border));
        MapleUi.card(g, x, y, cw, ch, 7, bg, border);

        // Top-right favorite star or core protection shield
        var sr = starRect(x, y, cw);
        boolean fav = m.favorite(cfg);
        boolean starHover = hover && sr.contains(mx, my);
        if (coreProtected) {
            Gfx.fillRound(g, sr.x(), sr.y(), sr.w(), sr.h(), 4, t.accentMuted);
            Glyphs.draw(g, Icons.SHIELD, sr.x() + 1, sr.y() + 1, 11, accentInk);
        } else if (fav || hover) {
            int starCol = fav ? accentInk : (starHover ? t.text : Gfx.scaleAlpha(t.muted, 0.7f));
            Glyphs.draw(g, Icons.STAR, sr.x() + 1, sr.y() + 1, 11, starCol);
        }

        // Upper showcase icon (clean OneConfig presentation)
        ClickGuiLayout.Rect bar = cardFooterRect(x, y, cw, ch);
        int upperH = bar.y() - y;
        int iconSize = ch >= 78 ? 24 : 20;
        int iconInk = avail ? (on ? t.text : Gfx.mix(t.muted, t.text, 0.4f)) : Gfx.scaleAlpha(t.muted, 0.55f);
        Glyphs.draw(g, m.icon(), x + (cw - iconSize) / 2, y + (upperH - iconSize) / 2, iconSize, iconInk);

        // Solid footer bar + right gear action
        ClickGuiLayout.Rect gr = gearRect(x, y, cw, ch);
        boolean gearHover = hover && gr.contains(mx, my);
        boolean barHover = hover && bar.contains(mx, my) && !gearHover;

        int barFill;
        int barFg;
        if (!avail) {
            barFill = t.subtleSurface;
            barFg = t.muted;
        } else if (on || coreProtected) {
            barFill = barHover ? t.accentLight : t.accent;
            barFg = t.onAccent;
        } else {
            barFill = barHover ? Gfx.mix(t.subtleSurface, t.cardHoverFill, 0.6f) : t.subtleSurface;
            barFg = barHover ? t.text : t.muted;
        }

        McCanvas.of(g).pushClip(x, bar.y(), cw, bar.h());
        Gfx.fillRound(g, x, y + 6, cw, ch - 6, 7, barFill);
        McCanvas.of(g).popClip();
        McCanvas.of(g).fill(x + 1, bar.y(), x + cw - 1, bar.y() + 1, Gfx.withAlpha(t.border, 0x60));

        // Gear divider + icon inside bar
        McCanvas.of(g).fill(gr.x(), bar.y() + 4, gr.x() + 1, bar.bottom() - 4, Gfx.withAlpha(barFg, 0x35));
        if (gearHover) Gfx.fillRound(g, gr.x() + 2, gr.y() + 2, gr.w() - 4, gr.h() - 4, 4, Gfx.withAlpha(0xFFFFFFFF, 0x22));
        Glyphs.draw(g, Icons.SETTINGS, gr.x() + (gr.w() - 10) / 2, gr.y() + (gr.h() - 10) / 2, 10, gearHover ? t.text : barFg);

        String barLabel = avail ? m.name() : m.name() + " · " + m.statusLabel();
        int textMax = gr.x() - x - 12;
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, barLabel, Math.max(24, textMax)),
            x + (gr.x() - x) / 2, bar.y() + (bar.h() - 7) / 2, barFg);

        if (hover) {
            if (starHover) {
                MapleTooltip.track("card:star:" + m.id(), coreProtected ? "Core Maple module — always active." : (fav ? "Remove from favorites" : "Add to favorites"), mx, my);
            } else if (gearHover) {
                MapleTooltip.track("card:gear:" + m.id(), "Configure " + m.name(), mx, my);
            } else if (barHover) {
                String tip = coreProtected ? "Required Maple identity module." : (!avail ? m.statusLabel() + ": coming soon." : (on ? "Click to disable " + m.name() : "Click to enable " + m.name()));
                MapleTooltip.track("card:bar:" + m.id(), tip, mx, my);
            } else if (!m.description().isEmpty()) {
                MapleTooltip.track("card:desc:" + m.id(), m.description(), mx, my);
            }
        }
    }

    // ---- profile drop-down and toast ---------------------------------------------------------------------------------

    private record PItem(String label, int glyph, int kind, String arg, boolean active) { }
    private static final int P_LOAD = 0, P_SAVE = 1, P_MANAGE = 2, P_ROW = 20;

    private List<PItem> profileItems() {
        List<PItem> out = new ArrayList<>();
        String active = profiles.activeName();
        int room = Math.max(1, (layout.window.bottom() - layout.profileButton.bottom() - 70) / P_ROW);
        int shown = 0;
        for (String n : profiles.names()) { if (shown++ >= room) break; out.add(new PItem(n, Icons.CHECK, P_LOAD, n, n.equalsIgnoreCase(active))); }
        if (!active.isEmpty()) out.add(new PItem("Save to " + active, Icons.LAYERS, P_SAVE, active, false));
        out.add(new PItem("Manage profiles...", Icons.SETTINGS, P_MANAGE, "", false));
        return out;
    }

    private ClickGuiLayout.Rect profilePopup(int items) {
        var b = layout.profileButton;
        int w = Math.max(150, b.w()), h = items * P_ROW + 8;
        int x = Math.max(layout.window.x() + 4, Math.min(b.right() - w, layout.window.right() - w - 4));
        int y = b.bottom() + 2;
        if (y + h > height - 4 && b.y() - h - 2 >= 4) y = b.y() - h - 2;
        y = Math.max(4, Math.min(y, Math.max(4, height - h - 4)));
        return new ClickGuiLayout.Rect(x, y, w, h);
    }

    private void drawProfileMenu(GuiGraphics g, int mx, int my, MapleTheme t) {
        List<PItem> items = profileItems();
        var r = profilePopup(items.size());
        MapleUi.popup(g, r.x(), r.y(), r.w(), r.h(), 8, t);
        for (int i = 0; i < items.size(); i++) {
            PItem it = items.get(i);
            int y = r.y() + 4 + i * P_ROW;
            boolean hover = mx >= r.x() + 4 && mx < r.right() - 4 && my >= y && my < y + P_ROW;
            if (it.kind() != P_LOAD && i > 0 && items.get(i - 1).kind() == P_LOAD) McCanvas.of(g).fill(r.x() + 8, y - 1, r.right() - 8, y, t.divider);
            if (hover) Gfx.fillRound(g, r.x() + 4, y, r.w() - 8, P_ROW, 5, t.cardHoverFill);
            if (it.kind() == P_LOAD) {
                if (it.active()) Glyphs.draw(g, Icons.CHECK, r.x() + 9, y + (P_ROW - 10) / 2, 10, t.light ? t.accent : t.accentLight);
            } else Glyphs.draw(g, it.glyph(), r.x() + 9, y + (P_ROW - 10) / 2, 10, t.muted);
            MapleUi.text(g, font, MapleUi.fitBody(font, it.label(), r.w() - 36), r.x() + 24, y + (P_ROW - MapleUi.LINE) / 2, it.kind() == P_LOAD ? t.text : t.muted, false);
        }
    }

    private boolean clickProfileMenu(double mx, double my) {
        List<PItem> items = profileItems();
        var r = profilePopup(items.size());
        profileMenu = false;
        if (!r.contains(mx, my)) return true;
        int i = (int) ((my - r.y() - 4) / P_ROW);
        if (i < 0 || i >= items.size()) return true;
        PItem it = items.get(i);
        switch (it.kind()) {
            case P_LOAD -> { toast(profiles.load(it.arg())); dirty = true; cellsDirty = true; }
            case P_SAVE -> toast(profiles.saveActive());
            default -> openProfiles();
        }
        return true;
    }

    @Override protected void drawOverlay(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        if (profileMenu) drawProfileMenu(g, mx, my, t);
        if (view == View.MODULE && pane != null) pane.renderModal(g, width, height, mx, my, t);
        if (view == View.THEMES || view == View.PREFERENCES) appearance.renderModal(g, width, height, mx, my, t);
        if (view == View.KEYBINDS) keybindsPage.renderModal(g, width, height, mx, my, t);

        long left = toastUntil - Anim.now();
        if (left > 0 && !toast.isEmpty()) {
            String text = MapleUi.fitSmall(font, toast, layout.window.w() - 40);
            int tw = MapleUi.smallWidth(font, text) + 20, th = 20;
            int tx = layout.window.x() + (layout.window.w() - tw) / 2, ty = layout.window.bottom() - th - 14;
            float a = Math.min(1f, left / 400f);
            Gfx.fillRound(g, tx, ty, tw, th, 8, Gfx.scaleAlpha(t.popup, a));
            Gfx.strokeRound(g, tx, ty, tw, th, 8, 0.5f, Gfx.scaleAlpha(Gfx.withAlpha(t.light ? t.accent : t.accentLight, 0x80), a));
            MapleUi.centeredSmall(g, font, text, tx + tw / 2, ty + (th - MapleUi.LINE) / 2, Gfx.withAlpha(t.text, Math.round(255 * a)));
        }
        if (chrome != null) chrome.drawOverlay(g, mx, my, t);
        if (sidebarNotifications != null && sidebarNotifications.isOpen()) {
            sidebarNotifications.render(g, font, mx, my, t);
        }
    }

    // ---- input -------------------------------------------------------------------------------------------------------

    @Override protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (sidebarNotifications != null && sidebarNotifications.isOpen()) {
            if (sidebarNotifications.mouseClicked(mx, my, event.button())) return true;
        }
        if (chrome != null && chrome.mouseClicked(mx, my, event.button())) return true;

        if (view == View.MODULE && pane != null && pane.isModalOpen()) return pane.mouseClicked(mx, my, event.button());
        if ((view == View.THEMES || view == View.PREFERENCES) && appearance.isModalOpen()) return appearance.mouseClicked(mx, my, event.button());
        if (view == View.KEYBINDS && keybindsPage.isModalOpen()) return keybindsPage.mouseClicked(mx, my, event.button());

        if (pane != null && pane.isListening()) { pane.mouseClicked(mx, my, event.button()); return true; }
        if (view == View.KEYBINDS && keybindsPage.isListening()) { keybindsPage.mouseClicked(mx, my, event.button()); return true; }
        if (profileMenu) { clickProfileMenu(mx, my); return true; }
        if (super.onMouseClicked(event, doubleClick)) return true;
        if (event.button() != 0 && event.button() != 1) return false;
        if (search.isFocused() && !activeSearchRect().contains(mx, my)) search.setFocused(false);

        if (layout.grip.contains(mx, my)) {
            if (doubleClick) { prefW = 0; prefH = 0; saveSize(); applyLayout(); } else resizing = true;
            return true;
        }

        if (event.button() == 0 && layout.header.h() > 0) {
            if (layout.closeButton.contains(mx, my)) { closeAll(); return true; }
            if (canGoBack() && layout.backButton.contains(mx, my)) { goBack(); return true; }
            if (canGoForward() && layout.forwardButton.contains(mx, my)) { goForward(); return true; }
            if (view == View.KEYBINDS && searching() && clearRect().contains(mx, my)) { query = ""; search.setValue(""); return true; }
        }

        if (event.button() == 0 && layout.sidebar.w() > 0 && layout.sidebar.contains(mx, my)) {
            if (bellRect != null && bellRect.contains(mx, my) && sidebarNotifications != null) {
                sidebarNotifications.toggle(bellRect.right() + 180, Math.max(12, bellRect.y() - 226), width, height);
                return true;
            }
            for (SidebarAction a : sidebarActions) {
                if (!a.contains(mx, my)) continue;
                switch (a.id()) {
                    case SB_EDIT_HUD -> minecraft.setScreen(new HudEditorScreen(this, ""));
                    case SB_MODS -> navigateTo(View.MODS, "", true);
                    case SB_PROFILES -> navigateTo(View.PROFILES, "", true);
                    case SB_KEYBINDS -> navigateTo(View.KEYBINDS, "", true);
                    case SB_THEMES -> navigateTo(View.THEMES, "", true);
                    case SB_COSMETICS -> minecraft.setScreen(new WardrobeScreen(this));
                    case SB_PREFS -> navigateTo(View.PREFERENCES, "", true);
                }
                return true;
            }
            return true;
        }

        if (view == View.PROFILES) { profiles.nameBox().setFocused(false); return profiles.mouseClicked(mx, my); }
        if (view == View.THEMES || view == View.PREFERENCES) return appearance.mouseClicked(mx, my, event.button());
        if (view == View.KEYBINDS) return keybindsPage.mouseClicked(mx, my, event.button());
        if (view == View.MODULE && pane != null) return pane.mouseClicked(mx, my, event.button());

        for (FilterPill p : filterPills) {
            if (p.contains(mx, my)) {
                category = p.category();
                favoritesOnly = false;
                query = "";
                search.setValue("");
                dirty = true;
                scrollTarget = 0;
                config().put("ui.menu.view", category == null ? "ALL" : category.name());
                return true;
            }
        }
        if (layout.favoritesButton.contains(mx, my)) {
            favoritesOnly = !favoritesOnly;
            if (favoritesOnly) category = null;
            dirty = true;
            scrollTarget = 0;
            config().put("ui.menu.view", favoritesOnly ? "FAVORITES" : "ALL");
            return true;
        }
        if (layout.hudButton.contains(mx, my)) { minecraft.setScreen(new HudEditorScreen(this, "")); return true; }
        if (layout.profileButton.contains(mx, my)) { profiles.refresh(); profileMenu = true; return true; }
        if (layout.shareButton.contains(mx, my)) { toast(profiles.copyShareCode()); return true; }
        if (searching() && clearRect().contains(mx, my)) { query = ""; search.setValue(""); return true; }

        if (layout.list.contains(mx, my)) {
            int cw = cellW(), ch = cardH();
            for (Cell c : cells) {
                int x = cellX(c), y = cellY(c);
                if (mx < x || mx >= x + cw || my < y || my >= y + ch) continue;
                MapleMod m = c.mod();
                MapleConfig cfg = config();
                if (!m.isCoreProtected() && starRect(x, y, cw).contains(mx, my)) {
                    m.setFavorite(cfg, !m.favorite(cfg));
                    dirty = true;
                } else if (gearRect(x, y, cw, ch).contains(mx, my)) {
                    select(m);
                } else if (cardFooterRect(x, y, cw, ch).contains(mx, my)) {
                    if (m.available() && !m.isCoreProtected()) m.setEnabled(cfg, !m.enabled(cfg));
                    else select(m);
                } else {
                    select(m);
                }
                return true;
            }
        }
        return false;
    }

    @Override protected boolean onMouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (resizing) {
            int reserve = computeReserve();
            prefW = (int) Math.round((event.x() - width / 2.0 + 6) * 2);
            prefH = (int) Math.round((event.y() - (height + reserve) / 2.0 + 6) * 2);
            applyLayout();
            prefW = layout.window.w();
            prefH = layout.window.h();
            return true;
        }
        if ((view == View.THEMES || view == View.PREFERENCES) && appearance.mouseDragged(event.x())) return true;
        if (view == View.MODULE && pane != null && pane.mouseDragged(event.x())) return true;
        return super.onMouseDragged(event, dx, dy);
    }

    @Override protected boolean onMouseReleased(MouseButtonEvent event) {
        if (resizing) { resizing = false; saveSize(); }
        if (view == View.THEMES || view == View.PREFERENCES) appearance.mouseReleased();
        if (view == View.MODULE && pane != null) pane.mouseReleased();
        return super.onMouseReleased(event);
    }

    private void saveSize() {
        MapleConfig cfg = config();
        cfg.put("ui.menu.w", Integer.toString(prefW));
        cfg.put("ui.menu.h", Integer.toString(prefH));
    }

    @Override protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (view == View.PROFILES) return profiles.mouseScrolled(x, y, v) || super.onMouseScrolled(x, y, h, v);
        if (view == View.THEMES || view == View.PREFERENCES) return appearance.mouseScrolled(x, y, v) || super.onMouseScrolled(x, y, h, v);
        if (view == View.KEYBINDS) return keybindsPage.mouseScrolled(x, y, v) || super.onMouseScrolled(x, y, h, v);
        if (view == View.MODULE && pane != null) { if (pane.mouseScrolled(x, y, v)) return true; }
        else if (layout.list.contains(x, y)) {
            scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget - (float) (v * (cardH() + CARD_GAP) * 0.9)));
            return true;
        }
        return super.onMouseScrolled(x, y, h, v);
    }

    @Override protected boolean onKeyPressed(KeyEvent event) {
        int key = event.key();
        if (sidebarNotifications != null && sidebarNotifications.isOpen() && key == Keys.ESCAPE) {
            sidebarNotifications.close();
            return true;
        }
        if (chrome != null && chrome.keyPressed(key)) return true;
        if (view == View.MODULE && pane != null && pane.isModalOpen()) return pane.keyPressed(key);
        if ((view == View.THEMES || view == View.PREFERENCES) && appearance.isModalOpen()) return appearance.keyPressed(key);
        if (view == View.KEYBINDS && keybindsPage.isModalOpen()) return keybindsPage.keyPressed(key);

        if (pane != null && pane.isListening()) { pane.keyPressed(key); return true; }
        if (view == View.KEYBINDS && keybindsPage.isListening()) { keybindsPage.keyPressed(key); return true; }

        var nameBox = profiles.nameBox();
        if (view == View.PROFILES && nameBox.isFocused() && (key == Keys.ENTER || key == Keys.KP_ENTER)) { profiles.create(); return true; }
        if (key == Keys.F && (event.modifiers() & Keys.MOD_CONTROL) != 0 && (listVisible() || view == View.KEYBINDS)) {
            setFocused(search);
            search.setFocused(true);
            return true;
        }
        boolean typing = search.isFocused() || nameBox.isFocused();
        if (key == Keys.ESCAPE) {
            if (profileMenu) { profileMenu = false; return true; }
            if (search.isFocused() && !query.isEmpty()) { search.setValue(""); return true; }
            if (typing) { search.setFocused(false); nameBox.setFocused(false); return true; }
            if (pane != null) { closePane(); return true; }
            if (view != View.MODS) { navigateTo(View.MODS, "", true); return true; }
        }
        if (!typing) {
            if ((view == View.THEMES || view == View.PREFERENCES) && appearance.keyPressed(key)) return true;
            if (view == View.KEYBINDS && keybindsPage.keyPressed(key)) return true;
            if (pane != null && pane.focused() && pane.keyPressed(key)) return true;
            if (listVisible() && (key == Keys.UP || key == Keys.DOWN)) { moveSelection(key == Keys.UP ? -1 : 1); return true; }
            if (listVisible() && selected != null && key == Keys.ENTER && selected.available() && !selected.isCoreProtected()) {
                selected.setEnabled(config(), !selected.enabled(config()));
                return true;
            }
            if (listVisible() && selected != null && (key == Keys.SPACE || key == Keys.RIGHT)) { select(selected); return true; }
        }
        return super.onKeyPressed(event);
    }

    private void moveSelection(int dir) {
        if (cells.isEmpty()) return;
        int idx = -1;
        for (int i = 0; i < cells.size(); i++) if (cells.get(i).mod() == selected) { idx = i; break; }
        int next = Math.max(0, Math.min(cells.size() - 1, idx < 0 ? 0 : idx + (dir * layout.columns)));
        selected = cells.get(next).mod();
        int ch = cardH();
        int cy = cells.get(next).y();
        if (cy < scrollTarget) scrollTarget = cy;
        else if (cy + ch > scrollTarget + layout.list.h()) scrollTarget = cy + ch - layout.list.h();
    }
}
