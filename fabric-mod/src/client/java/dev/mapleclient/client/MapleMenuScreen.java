package dev.mapleclient.client;

import dev.mapleclient.client.mod.ModKeys;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.AppearancePage;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleBadgePill;
import dev.mapleclient.client.ui.MapleChrome;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.ModPane;
import dev.mapleclient.client.ui.ProfilesPage;
import dev.mapleclient.client.ui.SettingsPanel;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Redesigned Maple Mod Menu: unified single chrome header &amp; tab strip, spacious matte container,
 * horizontal category filter bar + search + favorites + quick utilities, and a responsive 1–4 column
 * Feather-style module card grid with clean vector icons, Gear settings buttons, and semantic Enabled/Disabled/Required pills.
 */
public final class MapleMenuScreen extends MapleScreen {
    private static final int CARD_GAP = 8;

    private record FilterPill(ModCategory category, String label, int x, int y, int w, int h) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Cell(MapleMod mod, int col, int y) { }

    private ModCategory category; // null = All
    private boolean favoritesOnly, profilesPage, appearancePage, dirty = true, cellsDirty = true, resizing;
    private String query = "";
    private EditBox search;
    private ClickGuiLayout layout;
    private MapleChrome chrome;
    private int prefW, prefH, contentH;
    private float scroll, scrollTarget;
    private final Anim.Clock clock = new Anim.Clock();
    private List<MapleMod> mods = List.of();
    private List<Cell> cells = List.of();
    private List<FilterPill> filterPills = List.of();
    private MapleMod selected;
    private ModPane pane;
    private final ProfilesPage profiles;
    private final AppearancePage appearance = new AppearancePage();
    private String tooltip, pendingModule = "";
    private boolean profileMenu;
    private String toast = "";
    private long toastUntil;

    public MapleMenuScreen(Screen parent) { this(parent, false); }

    public MapleMenuScreen(Screen parent, boolean openProfiles) {
        super(Component.literal("Maple Mod Menu"), parent);
        MapleConfig cfg = config();
        String view = cfg.getString("ui.menu.view", "ALL");
        if (view.equals("FAVORITES")) favoritesOnly = true;
        else for (ModCategory c : ModCategory.values()) if (c.name().equals(view)) category = c;
        prefW = cfg.getInt("ui.menu.w", 0);
        prefH = cfg.getInt("ui.menu.h", 0);
        profiles = new ProfilesPage(Minecraft.getInstance());
        profilesPage = openProfiles;
    }

    public MapleMenuScreen withProfileMenu() { profileMenu = true; return this; }

    private void toast(String text) { toast = text; toastUntil = Anim.now() + 3200; }

    public MapleMenuScreen withModule(String id) { pendingModule = id; return this; }

    public MapleMenuScreen withAppearance() { appearancePage = true; profilesPage = false; return this; }

    public boolean openChoiceForTest(String key) { return pane != null && pane.openChoiceForTest(key); }

    @Override protected Tab activeTab() { return null; }

    private MapleChrome.Section activeChromeSection() {
        if (appearancePage) return MapleChrome.Section.APPEARANCE;
        if (profilesPage) return MapleChrome.Section.PROFILES;
        return MapleChrome.Section.MODS;
    }

    @Override protected void init() {
        search = new EditBox(font, 0, 0, 100, 12, Component.literal("Search modules"));
        search.setBordered(false);
        search.setTextShadow(false);
        search.addFormatter((value, cursor) -> MapleUi.formatSearch(value));
        search.setHint(MapleUi.small("Search..."));
        search.setValue(query);
        search.setResponder(v -> { query = v; dirty = true; cellsDirty = true; scrollTarget = 0; });

        int reserve = MapleChrome.reserve(width, height);
        ClickGuiLayout prelim = new ClickGuiLayout(width, height, prefW, prefH, 0, reserve);
        chrome = new MapleChrome(this, activeChromeSection(), parent, this::closeAll, this::switchSection);
        chrome.attach(prelim.window.x(), prelim.window.w(), this::addRenderableWidget);

        addRenderableWidget(search);
        addRenderableWidget(profiles.nameBox());
        applyLayout();

        if (!pendingModule.isEmpty()) {
            String id = pendingModule;
            pendingModule = "";
            ModRegistry.find(id).ifPresent(this::select);
        } else if (appearancePage) {
            showAppearance();
        } else if (profilesPage) {
            profiles.refresh();
            profiles.layout(font, layout.content.x(), layout.content.y(), layout.content.w(), layout.content.h());
        } else if (pane != null) {
            select(pane.mod());
        }
        syncWidgets();
    }

    private void switchSection(MapleChrome.Section sec) {
        SettingsPanel.closeOpenDropdown();
        pane = null;
        selected = null;
        appearancePage = sec == MapleChrome.Section.APPEARANCE;
        profilesPage = sec == MapleChrome.Section.PROFILES;
        if (profilesPage) profiles.refresh();
        rebuildWidgets();
    }

    private void applyLayout() {
        int reserve = MapleChrome.reserve(width, height);
        layout = new ClickGuiLayout(width, height, prefW, prefH, 0, reserve);
        var s = layout.search;
        search.setX(s.x() + 18);
        search.setHeight(9);
        search.setY(s.y() + (s.h() - 9) / 2);
        search.setWidth(Math.max(10, s.w() - 18 - 14));

        buildFilterPills();
        if (pane != null) layoutPane();
        profiles.layout(font, layout.content.x(), layout.content.y(), layout.content.w(), layout.content.h());
        appearance.layout(font, layout.content.x(), layout.content.y(), layout.content.w(), layout.content.h());
        cellsDirty = true;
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

    private void layoutPane() {
        pane.layout(font, layout.pane.x(), layout.pane.y(), layout.pane.w(), layout.pane.h(), true);
    }

    private void syncWidgets() {
        boolean list = listVisible();
        search.visible = list;
        search.active = list;
        var box = profiles.nameBox();
        box.visible = profilesPage;
        box.active = profilesPage;
        if (!list && search.isFocused()) search.setFocused(false);
        if (!profilesPage && box.isFocused()) box.setFocused(false);
    }

    private void select(MapleMod mod) {
        selected = mod;
        profilesPage = false;
        appearancePage = false;
        pane = new ModPane(mod, () -> minecraft.setScreen(new HudEditorScreen(this, mod.id())), this::closePane);
        layoutPane();
        syncWidgets();
    }

    public void showAppearance() {
        pane = null;
        selected = null;
        profilesPage = false;
        appearancePage = true;
        appearance.layout(font, layout.content.x(), layout.content.y(), layout.content.w(), layout.content.h());
        syncWidgets();
    }

    private void closePane() {
        SettingsPanel.closeOpenDropdown();
        pane = null;
        syncWidgets();
    }

    private void openProfiles() {
        switchSection(MapleChrome.Section.PROFILES);
    }

    private boolean listVisible() { return !profilesPage && !appearancePage && pane == null; }
    private boolean searching() { return !query.isBlank(); }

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
        return layout.columns >= 3 ? 84 : 76;
    }

    private int cellW() {
        int sb = maxScroll() > 0 ? 7 : 0;
        return Math.max(64, (layout.list.w() - sb - CARD_GAP * (layout.columns - 1)) / layout.columns);
    }

    private int maxScroll() { return Math.max(0, contentH - layout.list.h()); }
    private int cellX(Cell c) { return layout.list.x() + c.col() * (cellW() + CARD_GAP); }
    private int cellY(Cell c) { return layout.list.y() + c.y() - Math.round(scroll); }

    private static ClickGuiLayout.Rect gearRect(int x, int y, int w, int h) {
        int bh = 18;
        return new ClickGuiLayout.Rect(x + 7, y + h - 7 - bh, bh, bh);
    }

    private static ClickGuiLayout.Rect statusPillRect(int x, int y, int w, int h) {
        int bh = 18;
        int gx = x + 7 + bh + 5;
        return new ClickGuiLayout.Rect(gx, y + h - 7 - bh, Math.max(36, x + w - 7 - gx), bh);
    }

    private static ClickGuiLayout.Rect starRect(int x, int y, int w) {
        return new ClickGuiLayout.Rect(x + w - 21, y + 6, 15, 15);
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
        tooltip = null;

        if (chrome != null) chrome.drawHeader(g, t);

        var w = layout.window;
        MaplePanel.floating(g, w.x(), w.y(), w.w(), w.h(), 10, t);

        if (profilesPage) {
            profiles.render(g, mx, my, t);
            if (layout.content.contains(mx, my)) tooltip = profiles.tooltip(mx, my);
        } else if (appearancePage) {
            appearance.render(g, mx, my, t);
            if (layout.content.contains(mx, my)) tooltip = appearance.tooltip(mx, my);
        } else if (pane != null) {
            pane.render(g, mx, my, dt, t);
            if (pane.contains(mx, my)) tooltip = pane.tooltip(mx, my);
        } else {
            drawToolbar(g, mx, my, t);
            drawGrid(g, mx, my, t);
        }

        boolean gripHover = layout.grip.contains(mx, my) || resizing;
        int accentInk = t.light ? t.accent : t.accentLight;
        Glyphs.draw(g, Icons.GRIP, layout.grip.x() + 1, layout.grip.y() + 1, 10, gripHover ? accentInk : Gfx.scaleAlpha(t.muted, 0.55f));
        if (gripHover && tooltip == null) tooltip = "Drag to resize. Double-click to reset.";
    }

    private void drawToolbar(GuiGraphics g, int mx, int my, MapleTheme t) {
        int accentInk = t.light ? t.accent : t.accentLight;
        for (FilterPill p : filterPills) {
            boolean active = !searching() && !favoritesOnly && p.category() == category;
            boolean hover = p.contains(mx, my);
            int fill = active ? t.accent : (hover ? t.cardHoverFill : t.cardSurface);
            int border = active ? Gfx.withAlpha(0xFFFFFFFF, 0x30) : (hover ? t.elevatedBorder : t.border);
            int fg = active ? t.onAccent : (hover ? t.text : t.muted);
            Gfx.fillRound(g, p.x(), p.y(), p.w(), p.h(), 5, fill);
            Gfx.strokeRound(g, p.x(), p.y(), p.w(), p.h(), 5, 0.5f, border);
            MapleUi.centeredSmall(g, font, p.label(), p.x() + p.w() / 2, p.y() + (p.h() - 7) / 2, fg);
        }

        var s = layout.search;
        boolean focus = search != null && search.isFocused();
        MapleUi.card(g, s.x(), s.y(), s.w(), s.h(), 5, focus ? Look.FIELD_HOVER : Look.FIELD, focus ? Gfx.withAlpha(accentInk, 0xC0) : t.border);
        Glyphs.draw(g, Icons.SEARCH, s.x() + 6, s.y() + (s.h() - 10) / 2, 10, focus ? accentInk : t.muted);
        if (searching()) {
            var cr = clearRect();
            boolean hover = cr.contains(mx, my);
            if (hover) Gfx.fillRound(g, cr.x(), cr.y(), cr.w(), cr.h(), cr.h() / 2f, t.cardHoverFill);
            Glyphs.draw(g, Icons.CLOSE, cr.x() + 2, cr.y() + 2, 8, hover ? t.text : t.muted);
        }

        headerButton(g, layout.favoritesButton, Icons.STAR, null, mx, my, t, favoritesOnly ? "Show all modules" : "Favorites only", favoritesOnly);
        String active = profiles.activeName();
        String pl = layout.profileLabel ? (active.isEmpty() ? "Profiles" : MapleUi.fitSmall(font, active, 42)) : null;
        headerButton(g, layout.profileButton, Icons.LAYERS, pl, mx, my, t, "Profiles: switch or save setup", profileMenu);
        headerButton(g, layout.shareButton, Icons.EXTERNAL, null, mx, my, t, "Copy profile share code", false);
        headerButton(g, layout.hudButton, Icons.HUD, layout.hudLabel ? "HUD" : null, mx, my, t, "Open HUD Editor", false);
    }

    private ClickGuiLayout.Rect clearRect() {
        var s = layout.search;
        return new ClickGuiLayout.Rect(s.right() - 14, s.y() + (s.h() - 12) / 2, 12, 12);
    }

    private void headerButton(GuiGraphics g, ClickGuiLayout.Rect r, int glyph, String label, int mx, int my, MapleTheme t, String tip, boolean activeState) {
        boolean hover = r.contains(mx, my);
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
        if (hover) tooltip = tip;
    }

    private void drawGrid(GuiGraphics g, int mx, int my, MapleTheme t) {
        var l = layout.list;
        McCanvas.of(g).pushClip(l.x(), l.y(), l.w(), l.h());
        int cw = cellW();
        int ch = cardH();
        MapleConfig cfg = config();
        for (Cell c : cells) {
            int y = cellY(c);
            if (y + ch < l.y() || y > l.bottom()) continue;
            drawModuleCard(g, c.mod(), cellX(c), y, cw, ch, mx, my, cfg, t);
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

    private void drawModuleCard(GuiGraphics g, MapleMod m, int x, int y, int cw, int ch, int mx, int my, MapleConfig cfg, MapleTheme t) {
        boolean avail = m.available();
        boolean on = m.enabled(cfg);
        boolean coreProtected = m.isCoreProtected();
        boolean sel = selected == m;
        boolean hover = mx >= x && mx < x + cw && my >= y && my < y + ch && layout.list.contains(mx, my);
        int accentInk = t.light ? t.accent : t.accentLight;

        int bg = hover ? t.cardHoverFill : t.cardSurface;
        int border = sel ? accentInk : (hover ? t.elevatedBorder : (on && avail ? Gfx.withAlpha(t.good, 0x38) : t.border));
        MapleUi.card(g, x, y, cw, ch, 7, bg, border);

        // Title top-left
        String fittedName = MapleUi.fitBody(font, m.name(), Math.max(30, cw - 30));
        MapleUi.text(g, font, fittedName, x + 8, y + 8, avail ? t.text : t.muted, false);

        // Top-right: Core shield OR Favorite star
        var sr = starRect(x, y, cw);
        boolean fav = m.favorite(cfg);
        boolean starHover = hover && sr.contains(mx, my);
        if (coreProtected) {
            Gfx.fillRound(g, sr.x(), sr.y(), sr.w(), sr.h(), 4, t.accentMuted);
            Glyphs.draw(g, Icons.SHIELD, sr.x() + 2, sr.y() + 2, 11, accentInk);
        } else {
            int starCol = fav ? accentInk : (starHover ? t.text : Gfx.scaleAlpha(t.muted, hover ? 0.8f : 0.45f));
            Glyphs.draw(g, Icons.STAR, sr.x() + 2, sr.y() + 2, 11, starCol);
        }

        // Centered vector icon (large clean symbol without an orange square tile behind it)
        int iconSize = ch >= 80 ? 26 : 22;
        int iconY = y + 22 + Math.max(0, (ch - 52 - iconSize) / 2);
        int iconInk = avail ? (on ? t.text : Gfx.mix(t.muted, t.text, 0.35f)) : Gfx.scaleAlpha(t.muted, 0.55f);
        Glyphs.draw(g, m.icon(), x + (cw - iconSize) / 2, iconY, iconSize, iconInk);

        // Bottom row: Gear settings tile + Enabled/Disabled/Required/Planned pill button
        var gr = gearRect(x, y, cw, ch);
        var pr = statusPillRect(x, y, cw, ch);
        boolean gearHover = hover && gr.contains(mx, my);
        boolean pillHover = hover && pr.contains(mx, my);

        Gfx.fillRound(g, gr.x(), gr.y(), gr.w(), gr.h(), 4.5f, gearHover ? t.cardHoverFill : t.subtleSurface);
        Gfx.strokeRound(g, gr.x(), gr.y(), gr.w(), gr.h(), 4.5f, 0.5f, gearHover ? t.elevatedBorder : t.border);
        Glyphs.draw(g, Icons.SETTINGS, gr.x() + 4, gr.y() + 4, 10, gearHover ? t.text : t.muted);

        int pFill, pBorder, pText;
        String pLabel;
        if (coreProtected) {
            pFill = pillHover ? Gfx.withAlpha(t.accent, 0x45) : t.accentMuted;
            pBorder = Gfx.withAlpha(t.accent, 0x85);
            pText = accentInk;
            pLabel = "Required";
        } else if (!avail) {
            pFill = t.subtleSurface;
            pBorder = t.border;
            pText = t.muted;
            pLabel = m.statusLabel();
        } else if (on) {
            pFill = pillHover ? Gfx.mix(t.goodBg, 0xFFFFFFFF, 0.10f) : t.goodBg;
            pBorder = t.goodBorder;
            pText = 0xFFFFFFFF;
            pLabel = "Enabled";
        } else {
            pFill = pillHover ? t.cardHoverFill : t.subtleSurface;
            pBorder = pillHover ? t.elevatedBorder : t.border;
            pText = pillHover ? t.text : t.muted;
            pLabel = "Disabled";
        }
        Gfx.fillRound(g, pr.x(), pr.y(), pr.w(), pr.h(), 4.5f, pFill);
        Gfx.strokeRound(g, pr.x(), pr.y(), pr.w(), pr.h(), 4.5f, 0.5f, pBorder);
        MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, pLabel, pr.w() - 6), pr.x() + pr.w() / 2, pr.y() + (pr.h() - 7) / 2, pText);

        if (hover) {
            if (starHover) {
                tooltip = coreProtected ? "Core Maple module — always active." : (fav ? "Remove from favorites" : "Add to favorites");
            } else if (gearHover) {
                tooltip = "Configure " + m.name();
            } else if (pillHover) {
                if (coreProtected) tooltip = "Required Maple identity module. Click to view settings.";
                else if (!avail) tooltip = m.statusLabel() + ": coming soon.";
                else tooltip = on ? "Click to disable" : "Click to enable";
            } else if (!m.description().isEmpty()) {
                tooltip = m.description();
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
        if (profileMenu) { drawProfileMenu(g, mx, my, t); tooltip = null; }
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
        if (tooltip != null && !tooltip.isEmpty()) {
            MapleTooltip.draw(g, font, tooltip, mx, my, width, height, t);
        }
    }

    // ---- input -------------------------------------------------------------------------------------------------------

    @Override protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (chrome != null && chrome.mouseClicked(mx, my, event.button())) return true;
        if (pane != null && pane.isListening()) { pane.mouseClicked(mx, my, event.button()); return true; }
        if (profileMenu) { clickProfileMenu(mx, my); return true; }
        if (super.onMouseClicked(event, doubleClick)) return true;
        if (event.button() != 0 && event.button() != 1) return false;
        if (search.isFocused() && !layout.search.contains(mx, my)) search.setFocused(false);

        if (layout.grip.contains(mx, my)) {
            if (doubleClick) { prefW = 0; prefH = 0; saveSize(); applyLayout(); } else resizing = true;
            return true;
        }
        if (profilesPage) { profiles.nameBox().setFocused(false); return profiles.mouseClicked(mx, my); }
        if (appearancePage) return appearance.mouseClicked(mx, my, event.button());
        if (pane != null) return pane.mouseClicked(mx, my, event.button());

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
                } else if (statusPillRect(x, y, cw, ch).contains(mx, my)) {
                    if (m.available() && !m.isCoreProtected()) m.setEnabled(cfg, !m.enabled(cfg));
                    else select(m);
                } else if (event.button() == 1 || m.isCoreProtected() || !m.available()) {
                    select(m);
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
            int reserve = MapleChrome.reserve(width, height);
            prefW = (int) Math.round((event.x() - width / 2.0 + 6) * 2);
            prefH = (int) Math.round((event.y() - (height + reserve) / 2.0 + 6) * 2);
            applyLayout();
            prefW = layout.window.w();
            prefH = layout.window.h();
            return true;
        }
        if (appearancePage && appearance.mouseDragged(event.x())) return true;
        if (pane != null && pane.mouseDragged(event.x())) return true;
        return super.onMouseDragged(event, dx, dy);
    }

    @Override protected boolean onMouseReleased(MouseButtonEvent event) {
        if (resizing) { resizing = false; saveSize(); }
        if (appearancePage) appearance.mouseReleased();
        if (pane != null) pane.mouseReleased();
        return super.onMouseReleased(event);
    }

    private void saveSize() {
        MapleConfig cfg = config();
        cfg.put("ui.menu.w", Integer.toString(prefW));
        cfg.put("ui.menu.h", Integer.toString(prefH));
    }

    @Override protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (profilesPage) return profiles.mouseScrolled(x, y, v) || super.onMouseScrolled(x, y, h, v);
        if (appearancePage) return appearance.mouseScrolled(x, y, v) || super.onMouseScrolled(x, y, h, v);
        if (pane != null) { if (pane.mouseScrolled(x, y, v)) return true; }
        else if (layout.list.contains(x, y)) {
            scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget - (float) (v * (cardH() + CARD_GAP) * 0.9)));
            return true;
        }
        return super.onMouseScrolled(x, y, h, v);
    }

    @Override protected boolean onKeyPressed(KeyEvent event) {
        int key = event.key();
        if (chrome != null && chrome.keyPressed(key)) return true;
        if (pane != null && pane.isListening()) { pane.keyPressed(key); return true; }
        var nameBox = profiles.nameBox();
        if (profilesPage && nameBox.isFocused() && (key == Keys.ENTER || key == Keys.KP_ENTER)) { profiles.create(); return true; }
        if (key == Keys.F && (event.modifiers() & Keys.MOD_CONTROL) != 0 && listVisible()) {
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
            if (profilesPage) { switchSection(MapleChrome.Section.MODS); return true; }
            if (appearancePage) { switchSection(MapleChrome.Section.MODS); return true; }
        }
        if (!typing) {
            if (appearancePage && appearance.keyPressed(key)) return true;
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
