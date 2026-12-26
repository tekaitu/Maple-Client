package dev.mapleclient.client;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McInput;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.HudOverlayPlacement;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleIconButton;
import dev.mapleclient.client.ui.MapleModal;
import dev.mapleclient.client.ui.MapleNotificationIndicator;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleTextField;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.SettingsPanel;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.hud.HudDrag;
import dev.mapleclient.core.hud.HudElement;
import dev.mapleclient.core.hud.HudElementRegistry;
import dev.mapleclient.core.hud.HudLayout;
import dev.mapleclient.core.hud.SnapEngine;
import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.ClickGuiLayout;
import dev.mapleclient.core.module.MapleMod;
import dev.mapleclient.core.settings.ModSettings;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.Brand;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Maple's live HUD layout editor:
 * <ul>
 *   <li>Live world (optionally softly blurred) behind the widgets; vanilla HUD temporarily hidden.</li>
 *   <li>Compact centered floating hub: Maple mark + {@code MAPLE SETTINGS} button + quick square action tiles
 *       ({@code Widgets}, {@code Social}, {@code Cosmetics}, {@code Done}).</li>
 *   <li>Selected HUD widgets show a nearby action toolbar that avoids other widgets where possible.</li>
 *   <li>Left-drag snaps with alignment guides; arrow keys nudge; right-click opens context actions; Widgets drawer restores removed widgets.</li>
 * </ul>
 */
public final class HudEditorScreen extends MapleScreen {
    private static final int SNAP_UNITS = 4, NUDGE = 1, NUDGE_BIG = 10;
    private static final int MENU_W = 136, MENU_ROW = 20, LIST_ROW = 22, POP_PAD = 10;

    private enum Pop { NONE, MENU, CUSTOMIZE, LIST }
    private enum Act { TOGGLE, REMOVE, CUSTOMIZE }

    private String selected;
    private final HudDrag drag = new HudDrag();

    // centered hub geometry & test hook coordinates (0 = Mods/Settings, 1 = Widgets, 2 = Done)
    private int markX, markY, markW, markH;
    private int surfaceX, surfaceY, surfaceW;
    private int hubX, hubY, hubW, hubH;
    private int quickY, quickSize;
    private boolean smallHub;
    private final int[] buttonCentreX = new int[3];
    private final int[] buttonCentreY = new int[3];
    private boolean closedThisClick;
    private MapleButton socialQuickBtn;

    // popups: one at a time
    private Pop pop = Pop.NONE;
    private int popX, popY, popW, popH;
    private final List<Act> menuActs = new ArrayList<>();
    private SettingsPanel style;
    private String styleId = "";
    private EditBox search;
    private String query = "";
    private int listScroll, listVisible;
    private final MapleModal.ConfirmDialog confirmResetModal = new MapleModal.ConfirmDialog();

    private Boolean savedHideGui;
    private MapleUiNative.Session rustUi;
    private String[] nativeSettingsRows;
    private int[] nativeSettingsRanges;

    public HudEditorScreen(Screen parent) { this(parent, ""); }

    public HudEditorScreen(Screen parent, String selectedId) {
        super(Component.literal("Maple HUD Editor"), parent);
        this.selected = selectedId == null ? "" : selectedId;
    }

    private HudElement selectedElement() { return selected.isEmpty() ? null : HudElementRegistry.find(selected).orElse(null); }
    private static boolean hasOptions(HudElement e) { return e instanceof MapleMod m && !m.settings().isEmpty(); }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(Math.max(lo, hi), v)); }

    // ---- lifecycle ------------------------------------------------------------------------------------------------------

    @Override protected void init() {
        if (rustUi != null) { rustUi.close(); rustUi = null; }
        if (savedHideGui == null) savedHideGui = minecraft.options.hideGui;
        minecraft.options.hideGui = true;

        rustUi = MapleUiNative.createHudEditor(width, height, (float) minecraft.getWindow().getGuiScale(), selected, config());
        if (rustUi != null) {
            if (!selected.isEmpty()) syncNativeSettings();
            return;
        }

        smallHub = width < 360 || height < 210;
        int barW = smallHub ? Math.min(242, width - 12) : 292;
        int barH = 32, margin = 8;
        int barX = (width - barW) / 2;
        int topY = margin, bottomY = height - margin - barH;
        var cfg = config();
        int topHits = 0, bottomHits = 0;
        for (HudElement e : HudElementRegistry.all()) {
            if (e.removed(cfg)) continue;
            int ex = e.x(cfg, width), ey = e.y(cfg, height);
            if (ex < barX + barW && ex + e.width() > barX) {
                if (ey < topY + barH && ey + e.height() > topY) topHits++;
                if (ey < bottomY + barH && ey + e.height() > bottomY) bottomHits++;
            }
        }
        int barY = bottomHits <= topHits ? bottomY : topY;
        surfaceX = barX; surfaceY = barY; surfaceW = barW;
        markH = 16; markW = Brand.markWidth(markH);
        markX = barX + 6; markY = barY + (barH - markH) / 2;
        hubX = markX + markW + 5; hubY = barY + 5;
        hubW = smallHub ? 66 : 80; hubH = 22;
        quickY = hubY; quickSize = 22;
        int gap = 4, qx = hubX + hubW + gap;
        int widgetsW = smallHub ? 48 : 62;
        addRenderableWidget(MapleButton.of(hubX, hubY, hubW, hubH, Component.literal("Settings"),
            b -> minecraft.setScreen(parent instanceof MapleMenuScreen ? parent : new MapleMenuScreen(this))));
        addRenderableWidget(MapleButton.of(qx, quickY, widgetsW, quickSize, Component.literal("Widgets"), b -> {
            if (pop == Pop.LIST) closePop(); else if (!closedThisClick) openList();
        }));
        int sx = qx + widgetsW + gap;
        socialQuickBtn = MapleIconButton.widget(sx, quickY, quickSize, Icons.CHAT, "Friends & Chat",
            b -> minecraft.setScreen(new SocialScreen(this)));
        socialQuickBtn.withAlertDot(MapleNotificationIndicator.hasAlerts());
        addRenderableWidget(socialQuickBtn);
        addRenderableWidget(MapleIconButton.widget(sx + quickSize + gap, quickY, quickSize, Icons.COSMETICS, "Cosmetics",
            b -> minecraft.setScreen(new WardrobeScreen(this))));
        int doneX = sx + (quickSize + gap) * 2;
        addRenderableWidget(MapleButton.primary(doneX, quickY, smallHub ? 34 : 42, quickSize, Component.literal("Done"),
            b -> minecraft.setScreen(parent)));
        buttonCentreX[0] = hubX + hubW / 2; buttonCentreY[0] = hubY + hubH / 2;
        buttonCentreX[1] = qx + widgetsW / 2; buttonCentreY[1] = quickY + quickSize / 2;
        buttonCentreX[2] = doneX + (smallHub ? 34 : 42) / 2; buttonCentreY[2] = quickY + quickSize / 2;
        search = new EditBox(font, 0, 0, 100, 12, Component.literal("Search widgets"));
        search.setBordered(false);
        search.setTextShadow(false);
        search.addFormatter((value, cursor) -> MapleUi.formatSearch(value));
        search.setHint(MapleUi.small("Search widgets..."));
        search.setValue(query);
        search.setResponder(v -> { query = v; listScroll = 0; layoutList(); });
        search.visible = false;
        search.active = false;
        addRenderableWidget(search);

        if (pop == Pop.MENU) pop = Pop.NONE;
        if (pop == Pop.LIST) layoutList();
        if (pop == Pop.CUSTOMIZE) {
            if (selectedElement() == null || !hasOptions(selectedElement())) pop = Pop.NONE;
            else layoutCustomize(selectedElement());
        }
    }

    @Override public void removed() {
        if (rustUi != null) { rustUi.close(); rustUi = null; }
        restoreHideGui();
        drag.end();
        super.removed();
    }

    private void restoreHideGui() {
        if (savedHideGui != null) { minecraft.options.hideGui = savedHideGui; savedHideGui = null; }
    }

    private boolean nativeResizable(HudElement element) {
        return element instanceof MapleMod mod && mod.settings().stream()
            .anyMatch(setting -> setting.key().equals("scale") && setting.kind() == Setting.Kind.SLIDER);
    }

    private int nativeWidgetState(HudElement element) {
        int flags = (element.enabled(config()) ? 1 : 0) | (element.removed(config()) ? 2 : 0)
            | (HudLayout.isLocked(element, config()) ? 4 : 0);
        if (nativeResizable(element)) flags |= 8;
        return flags;
    }

    private void syncNativeWidget(int index) {
        if (rustUi == null || index < 0 || index >= HudElementRegistry.all().size()) return;
        HudElement element = HudElementRegistry.all().get(index);
        rustUi.syncHudWidget(index, element.x(config(), width), element.y(config(), height),
            element.width(), element.height(), nativeWidgetState(element));
    }

    private void syncNativeSettings() {
        if (rustUi == null) return;
        HudElement element = selectedElement();
        if (!(element instanceof MapleMod mod) || mod.settings().isEmpty()) {
            if (nativeSettingsRows == null || nativeSettingsRows.length != 0) {
                nativeSettingsRows = new String[0];
                nativeSettingsRanges = new int[0];
                rustUi.setHudSettings(nativeSettingsRows, nativeSettingsRanges);
            }
            return;
        }
        List<Setting> settings = mod.settings();
        MapleConfig cfg = config();
        String[] rows = new String[settings.size() * 11];
        int[] ranges = new int[settings.size() * 3];
        for (int i = 0; i < settings.size(); i++) {
            Setting setting = settings.get(i);
            int at = i * 11;
            rows[at] = setting.key();
            rows[at + 1] = setting.label();
            rows[at + 2] = setting.kind().name();
            rows[at + 3] = ModSettings.get(cfg, mod.id(), settings, setting.key());
            rows[at + 4] = setting.defaultValue();
            rows[at + 5] = setting.hint();
            rows[at + 6] = setting.unit();
            rows[at + 7] = setting.requiresKey() == null ? "" : setting.requiresKey();
            rows[at + 8] = setting.requiresValue() == null ? "" : setting.requiresValue();
            rows[at + 9] = String.join("\u001f", setting.choices());
            rows[at + 10] = Boolean.toString(ModSettings.active(cfg, mod.id(), settings, setting));
            ranges[i * 3] = setting.min();
            ranges[i * 3 + 1] = setting.max();
            ranges[i * 3 + 2] = setting.step();
        }
        if (!java.util.Arrays.equals(nativeSettingsRows, rows) || !java.util.Arrays.equals(nativeSettingsRanges, ranges)) {
            nativeSettingsRows = rows;
            nativeSettingsRanges = ranges;
            rustUi.setHudSettings(rows, ranges);
        }
    }

    private void applyNativeMove(int index, float x, float y, float requestedWidth, float requestedHeight) {
        if (index < 0 || index >= HudElementRegistry.all().size()) return;
        HudElement element = HudElementRegistry.all().get(index);
        if (nativeResizable(element)) {
            MapleMod mod = (MapleMod) element;
            Setting scale = mod.settings().stream().filter(setting -> setting.key().equals("scale")).findFirst().orElse(null);
            if (scale != null) {
                int oldWidth = Math.max(1, element.width());
                int oldHeight = Math.max(1, element.height());
                float ratio = Math.min(requestedWidth / oldWidth, requestedHeight / oldHeight);
                if (Float.isFinite(ratio) && ratio > 0 && Math.abs(ratio - 1f) > 0.012f) {
                    int current = ModSettings.number(config(), mod.id(), mod.settings(), scale.key());
                    ModSettings.set(config(), mod.id(), scale, Integer.toString(Math.round(current * ratio)));
                }
            }
        }
        element.setPosition(config(), Math.round(x), Math.round(y), width, height);
        syncNativeWidget(index);
    }

    private void drainNativeEvents() {
        if (rustUi == null) return;
        MapleUiNative.Session source = rustUi;
        for (String message; (message = source.pollHudEvent()) != null;) {
            String[] fields = message.split("\\t", -1);
            if (fields.length == 0) continue;
            switch (fields[0]) {
                case "navigate" -> {
                    switch (fields.length > 1 ? fields[1] : "") {
                        case "settings" -> minecraft.setScreen(new MapleMenuScreen(this));
                        case "social" -> minecraft.setScreen(new SocialScreen(this));
                        case "cosmetics" -> minecraft.setScreen(new WardrobeScreen(this));
                        case "done" -> {
                            restoreHideGui();
                            minecraft.setScreen(parent);
                        }
                        default -> { }
                    }
                }
                case "select" -> {
                    if (fields.length > 1) {
                        int index = Integer.parseInt(fields[1]);
                        if (index >= 0 && index < HudElementRegistry.all().size()) {
                            selected = HudElementRegistry.all().get(index).id();
                            syncNativeSettings();
                        }
                    }
                }
                case "move" -> {
                    if (fields.length >= 6) applyNativeMove(Integer.parseInt(fields[1]), Float.parseFloat(fields[2]),
                        Float.parseFloat(fields[3]), Float.parseFloat(fields[4]), Float.parseFloat(fields[5]));
                }
                case "enabled" -> {
                    if (fields.length >= 3) {
                        int index = Integer.parseInt(fields[1]);
                        if (index >= 0 && index < HudElementRegistry.all().size()) {
                            HudElement element = HudElementRegistry.all().get(index);
                            element.setEnabled(config(), Boolean.parseBoolean(fields[2]));
                            syncNativeWidget(index);
                        }
                    }
                }
                case "locked" -> {
                    if (fields.length >= 3) {
                        int index = Integer.parseInt(fields[1]);
                        if (index >= 0 && index < HudElementRegistry.all().size()) {
                            HudLayout.setLocked(HudElementRegistry.all().get(index), config(), Boolean.parseBoolean(fields[2]));
                            syncNativeWidget(index);
                        }
                    }
                }
                case "removed" -> {
                    if (fields.length >= 3) {
                        int index = Integer.parseInt(fields[1]);
                        if (index >= 0 && index < HudElementRegistry.all().size()) {
                            HudElement element = HudElementRegistry.all().get(index);
                            element.setRemoved(config(), Boolean.parseBoolean(fields[2]));
                            if (element.id().equals(selected)) selected = "";
                            syncNativeWidget(index);
                        }
                    }
                }
                case "restore" -> {
                    if (fields.length > 1) {
                        int index = Integer.parseInt(fields[1]);
                        if (index >= 0 && index < HudElementRegistry.all().size()) {
                            HudElement element = HudElementRegistry.all().get(index);
                            HudLayout.restore(element, config());
                            selected = element.id();
                            syncNativeWidget(index);
                            syncNativeSettings();
                        }
                    }
                }
                case "reset-position" -> {
                    if (fields.length > 1) {
                        int index = Integer.parseInt(fields[1]);
                        if (index >= 0 && index < HudElementRegistry.all().size()) {
                            HudLayout.resetPosition(HudElementRegistry.all().get(index), config(), width, height);
                            syncNativeWidget(index);
                        }
                    }
                }
                case "reset-options" -> {
                    if (fields.length > 1) {
                        int index = Integer.parseInt(fields[1]);
                        if (index >= 0 && index < HudElementRegistry.all().size() && HudElementRegistry.all().get(index) instanceof MapleMod mod) {
                            ModSettings.reset(config(), mod.id(), mod.settings());
                            syncNativeSettings();
                            syncNativeWidget(index);
                        }
                    }
                }
                case "setting" -> {
                    if (fields.length > 2 && selectedElement() instanceof MapleMod mod) {
                        Setting setting = mod.settings().stream().filter(candidate -> candidate.key().equals(fields[1])).findFirst().orElse(null);
                        if (setting != null) {
                            ModSettings.set(config(), mod.id(), setting, fields[2]);
                            syncNativeSettings();
                            int index = HudElementRegistry.all().indexOf(mod);
                            syncNativeWidget(index);
                        }
                    }
                }
                default -> { }
            }
            if (rustUi != source) return;
        }
    }

    private void select(String id) { selected = id; }
    private void deselect() { selected = ""; }

    // ---- popups ---------------------------------------------------------------------------------------------------------

    private void closePop() {
        SettingsPanel.closeOpenDropdown();
        pop = Pop.NONE;
        style = null;
        styleId = "";
        if (search != null) { search.setFocused(false); search.visible = false; search.active = false; }
    }

    private boolean inPop(double mx, double my) { return pop != Pop.NONE && mx >= popX && mx < popX + popW && my >= popY && my < popY + popH; }

    private void openMenu(HudElement e, double mx, double my) {
        closePop();
        select(e.id());
        menuActs.clear();
        menuActs.add(Act.TOGGLE);
        menuActs.add(Act.REMOVE);
        if (hasOptions(e)) menuActs.add(Act.CUSTOMIZE);
        popW = MENU_W;
        popH = menuActs.size() * MENU_ROW + 8;
        popX = clamp((int) mx, 4, width - popW - 4);
        popY = clamp((int) my, 4, height - popH - 4);
        pop = Pop.MENU;
    }

    private void openCustomize(HudElement e) {
        if (!(e instanceof MapleMod mod) || mod.settings().isEmpty()) return;
        closePop();
        select(e.id());
        style = new SettingsPanel(mod);
        styleId = e.id();
        pop = Pop.CUSTOMIZE;
        popW = Math.min(240, width - 16);
        popH = Math.min(height - 16, 300);
        var cfg = config();
        int ex = e.x(cfg, width), ey = e.y(cfg, height);
        int px = ex + e.width() + 12;
        if (px + popW > width - 8) px = ex - popW - 12;
        popX = clamp(px, 8, width - popW - 8);
        popY = clamp(ey - 8, 8, height - popH - 8);
        layoutCustomize(e);
    }

    private void layoutCustomize(HudElement e) {
        if (style == null) style = new SettingsPanel((MapleMod) e);
        style.layout(popX + POP_PAD, popY + 34, popW - POP_PAD * 2, popH - 34 - 36, true);
    }

    private void openList() {
        closePop();
        pop = Pop.LIST;
        search.visible = true;
        search.active = true;
        listScroll = 0;
        layoutList();
    }

    private List<HudElement> listMatches() { return HudLayout.filter(HudElementRegistry.all(), query); }

    private void layoutList() {
        if (pop != Pop.LIST) return;
        popW = Math.min(220, width - 16);
        int rows = Math.max(1, listMatches().size());
        boolean dockLeft = hubX - 12 >= popW + 8;
        if (dockLeft) {
            int maxRows = Math.max(1, (height - 24 - 58) / LIST_ROW);
            listVisible = Math.min(rows, maxRows);
            popH = 58 + listVisible * LIST_ROW;
            popX = clamp(hubX - popW - 14, 8, width - popW - 8);
            popY = clamp((height - popH) / 2, 8, height - popH - 8);
        } else {
            popY = Math.min(quickY + quickSize + 6, Math.max(8, height - 120));
            int maxRows = Math.max(1, (height - popY - 10 - 58) / LIST_ROW);
            listVisible = Math.min(rows, maxRows);
            popH = 58 + listVisible * LIST_ROW;
            popX = clamp((width - popW) / 2, 8, width - popW - 8);
        }
        listScroll = clamp(listScroll, 0, Math.max(0, rows - listVisible));
        search.setX(popX + POP_PAD + 18);
        search.setY(popY + 33);
        search.setWidth(popW - POP_PAD * 2 - 18 - 8);
    }

    private int listTop() { return popY + 52; }

    // ---- drawing --------------------------------------------------------------------------------------------------------

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        if (minecraft.level == null) { MapleAssetTextures.drawBackdrop(g, width, height); MapleUi.backdrop(g, width, height, theme()); return; }
        if (Appearance.blurHudEditor(config())) renderBlurredBackground(g);
        McCanvas.of(g).fill(0, 0, width, height, 0x22000000);
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        if (rustUi != null) {
            rustUi.resizeIfNeeded(width, height, (float) minecraft.getWindow().getGuiScale());
            if (rustUi.hudPopup() == 2) syncNativeSettings();
            rustUi.frame(delta);
            rustUi.draw(g, font, rustUi.render(mx, my), (graphics, hostId, x, y, widgetWidth, widgetHeight, flags) -> {
                List<HudElement> elements = HudElementRegistry.all();
                if (hostId >= elements.size()) return;
                HudElement element = elements.get(hostId);
                element.render(McCanvas.of(graphics), Math.round(x), Math.round(y), delta, ClientModContext.INSTANCE);
                if ((flags & 2) == 0) Gfx.fillRound(graphics, x, y, widgetWidth, widgetHeight, 4, 0x52000000);
            });
            drainNativeEvents();
            return;
        }
        if (socialQuickBtn != null) socialQuickBtn.withAlertDot(MapleNotificationIndicator.hasAlerts());
        if (search != null) {
            search.setTextColor(t.text);
            search.setTextColorUneditable(t.muted);
        }
        drawCanvas(g, mx, my, t);
        Gfx.fillRound(g, surfaceX, surfaceY, surfaceW, 32, 8, t.panel);
        Gfx.strokeRound(g, surfaceX, surfaceY, surfaceW, 32, 8, 0.5f, t.border);
        int markTint = t.light ? t.accent : 0xFFFFFFFF;
        MapleAssetTextures.drawMark(g, markX, markY, markW, markH, markTint);
        if (pop == Pop.LIST) drawList(g, mx, my, t);
    }

    private int[] microToolbarBounds(HudElement e, int ex, int ey, int ew, int eh) {
        int count = hasOptions(e) ? 4 : 3;
        int btn = 13, gap = 3, pad = 4;
        int tbW = pad * 2 + count * btn + (count - 1) * gap;
        int tbH = 19;
        var cfg = config();
        var obstacles = new ArrayList<HudOverlayPlacement.Rect>();
        for (HudElement other : HudElementRegistry.all()) {
            if (other == e || other.removed(cfg)) continue;
            obstacles.add(new HudOverlayPlacement.Rect(other.x(cfg, width), other.y(cfg, height), other.width(), other.height()));
        }
        var bounds = HudOverlayPlacement.beside(new HudOverlayPlacement.Rect(ex, ey, ew, eh),
            tbW, tbH, width, height, obstacles);
        return new int[] { bounds.x(), bounds.y(), tbW, tbH, btn, gap, pad };
    }

    private int toolbarButtonAt(HudElement e, int ex, int ey, int ew, int eh, double mx, double my) {
        int[] tb = microToolbarBounds(e, ex, ey, ew, eh);
        int tbX = tb[0], tbY = tb[1], tbW = tb[2], tbH = tb[3], btn = tb[4], gap = tb[5], pad = tb[6];
        if (mx < tbX || mx >= tbX + tbW || my < tbY || my >= tbY + tbH) return -1;
        int count = hasOptions(e) ? 4 : 3;
        for (int i = 0; i < count; i++) {
            int bx = tbX + pad + i * (btn + gap);
            int by = tbY + (tbH - btn) / 2;
            if (mx >= bx && mx < bx + btn && my >= by && my < by + btn) return i;
        }
        return -1;
    }

    /** The live HUD: every widget in the layout, Studio selection outline & micro-toolbar, snap guides, and restrained hint. */
    private void drawCanvas(GuiGraphics g, int mx, int my, MapleTheme t) {
        var cfg = config();
        var canvas = McCanvas.of(g);
        int accentInk = t.light ? t.accent : t.accentLight;
        HudElement hover = inPop(mx, my) || drag.active() || confirmResetModal.isOpen() ? null
            : HudLayout.hit(HudElementRegistry.all(), cfg, width, height, mx, my, 4);
        boolean any = false;
        for (HudElement e : HudElementRegistry.all()) {
            if (e.removed(cfg)) continue;
            any = true;
            int x = e.x(cfg, width), y = e.y(cfg, height), w = e.width(), h = e.height();
            boolean sel = e.id().equals(selected);
            boolean hov = e == hover;
            boolean locked = HudLayout.isLocked(e, cfg);
            if (sel) {
                Gfx.fillRound(g, x - 3, y - 3, w + 6, h + 6, 5, t.accentGlow);
                Gfx.strokeRound(g, x - 3, y - 3, w + 6, h + 6, 5, 0.8f, locked ? t.warning : accentInk);
            } else if (hov) {
                Gfx.fillRound(g, x - 3, y - 3, w + 6, h + 6, 5, 0x1AFFFFFF);
                Gfx.strokeRound(g, x - 3, y - 3, w + 6, h + 6, 5, 0.5f, t.elevatedBorder);
            } else {
                Gfx.strokeRound(g, x - 2, y - 2, w + 4, h + 4, 4, 0.4f, Gfx.withAlpha(t.border, 0x70));
            }

            e.render(canvas, x, y, 0, ClientModContext.INSTANCE);

            if (!e.enabled(cfg)) {
                // Keep preview text legible and in place; a soft tint signals the off state without covering the widget label.
                Gfx.fillRound(g, x, y, w, h, 4, 0x52000000);
            }

            if (sel) {
                String badge = w + "x" + h + " · " + x + ", " + y + (locked ? " · Locked" : "");
                int cw = MapleUi.smallWidth(font, badge) + 10;
                int cy = y >= 18 ? y - 16 : Math.min(height - 15, y + h + 28);
                int cx = Math.max(4, Math.min(width - cw - 4, x));
                Gfx.fillRound(g, cx, cy, cw, 12, 4, t.popup);
                Gfx.strokeRound(g, cx, cy, cw, 12, 4, 0.5f, Gfx.withAlpha(locked ? t.warning : t.accent, 0x95));
                MapleUi.smallText(g, font, badge, cx + 5, cy + 2, locked ? t.warning : accentInk, false);
            }
        }
        HudElement active = selectedElement();
        if (active != null && !active.removed(cfg) && pop == Pop.NONE && !drag.active() && !confirmResetModal.isOpen()) {
            drawMicroToolbar(g, active, active.x(cfg, width), active.y(cfg, height), active.width(), active.height(),
                mx, my, active.enabled(cfg), HudLayout.isLocked(active, cfg), t);
        }
        if (drag.active()) {
            int midX = width / 2, midY = height / 2;
            canvas.fill(midX, 0, midX + 1, 10, Gfx.withAlpha(t.border, 120));
            canvas.fill(midX, height - 10, midX + 1, height, Gfx.withAlpha(t.border, 120));
            canvas.fill(0, midY, 10, midY + 1, Gfx.withAlpha(t.border, 120));
            canvas.fill(width - 10, midY, width, midY + 1, Gfx.withAlpha(t.border, 120));
            int guide = Gfx.withAlpha(accentInk, 220);
            int halo = Gfx.withAlpha(t.accent, 55);
            if (drag.guideX() != SnapEngine.NONE) {
                int gx = Math.min(drag.guideX(), width - 1);
                canvas.fill(Math.max(0, gx - 1), 0, Math.min(width, gx + 2), height, halo);
                canvas.fill(gx, 0, gx + 1, height, guide);
            }
            if (drag.guideY() != SnapEngine.NONE) {
                int gy = Math.min(drag.guideY(), height - 1);
                canvas.fill(0, Math.max(0, gy - 1), width, Math.min(height, gy + 2), halo);
                canvas.fill(0, gy, width, gy + 1, guide);
            }
        }
        if (!any) {
            String emptyMsg = MapleUi.fitSmall(font, "All widgets removed — click Widgets below to add them back.", Math.max(60, width - 32));
            int ew = MapleUi.smallWidth(font, emptyMsg) + 18;
            Gfx.fillRound(g, (width - ew) / 2f, Math.max(8, markY - 26), ew, 18, 6, t.popup);
            Gfx.strokeRound(g, (width - ew) / 2f, Math.max(8, markY - 26), ew, 18, 6, 0.5f, t.border);
            MapleUi.centeredSmall(g, font, emptyMsg, width / 2, Math.max(13, markY - 21), t.text);
        }
        if (pop == Pop.NONE && !drag.active() && width >= 360 && height >= 240) {
            String hint = "Drag to move  ·  Arrow keys to nudge  ·  Right-click for options";
            int hy = hubY > height / 2 ? hubY - 17 : hubY + 27;
            MapleUi.centeredSmall(g, font, hint, width / 2, hy, t.muted);
        }
    }

    private void drawMicroToolbar(GuiGraphics g, HudElement e, int ex, int ey, int ew, int eh, int mx, int my,
                                  boolean enabled, boolean locked, MapleTheme t) {
        int[] tb = microToolbarBounds(e, ex, ey, ew, eh);
        int tbX = tb[0], tbY = tb[1], tbW = tb[2], tbH = tb[3], btn = tb[4], gap = tb[5], pad = tb[6];
        MaplePanel.popup(g, tbX, tbY, tbW, tbH, 6, t);

        boolean opts = hasOptions(e);
        int count = opts ? 4 : 3;
        int accentInk = t.light ? t.accent : t.accentLight;

        for (int i = 0; i < count; i++) {
            int slot = opts ? i : (i + 1); // 0=settings, 1=visibility, 2=lock, 3=remove
            int bx = tbX + pad + i * (btn + gap);
            int by = tbY + (tbH - btn) / 2;
            boolean hov = mx >= bx && mx < bx + btn && my >= by && my < by + btn;
            int bg = switch (slot) {
                case 2 -> locked ? t.accentMuted : (hov ? t.cardHoverFill : 0x00000000);
                case 3 -> hov ? t.dangerBg : 0x00000000;
                default -> hov ? t.cardHoverFill : 0x00000000;
            };
            if (bg != 0) Gfx.fillRound(g, bx, by, btn, btn, 4, bg);
            int glyph = switch (slot) {
                case 0 -> Icons.SETTINGS;
                case 1 -> enabled ? Icons.EYE : Icons.EYE_OFF;
                case 2 -> Icons.LOCKCHAT;
                default -> Icons.DELETE;
            };
            int fg = switch (slot) {
                case 1 -> enabled ? (hov ? t.text : t.muted) : t.muted;
                case 2 -> locked ? accentInk : (hov ? t.text : t.muted);
                case 3 -> hov ? t.danger : t.muted;
                default -> hov ? t.text : t.muted;
            };
            Glyphs.draw(g, glyph, bx + 2, by + 2, 9, fg);
            if (hov) {
                String tip = switch (slot) {
                    case 0 -> "Widget settings";
                    case 1 -> enabled ? "Hide widget" : "Show widget";
                    case 2 -> locked ? "Unlock position" : "Lock position";
                    default -> "Remove widget";
                };
                MapleTooltip.track("hud:tb:" + slot + ":" + e.id(), tip, mx, my);
            }
        }
    }

    @Override protected void drawOverlay(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        if (pop == Pop.MENU) drawMenu(g, mx, my, t);
        else if (pop == Pop.CUSTOMIZE) drawCustomize(g, mx, my, t);
        if (confirmResetModal.isOpen()) {
            confirmResetModal.render(g, font, width, height, mx, my, t);
        }
    }

    private void drawMenu(GuiGraphics g, int mx, int my, MapleTheme t) {
        HudElement e = selectedElement();
        if (e == null) return;
        MaplePanel.popup(g, popX, popY, popW, popH, 8, t);
        boolean enabled = e.enabled(config());
        int accentInk = t.light ? t.accent : t.accentLight;
        for (int i = 0; i < menuActs.size(); i++) {
            int ry = popY + 4 + i * MENU_ROW;
            boolean hover = mx >= popX + 4 && mx < popX + popW - 4 && my >= ry && my < ry + MENU_ROW;
            if (hover) Gfx.fillRound(g, popX + 4, ry, popW - 8, MENU_ROW, 5, t.cardHoverFill);
            String label = switch (menuActs.get(i)) {
                case TOGGLE -> enabled ? "Disable widget" : "Enable widget";
                case REMOVE -> "Remove widget";
                case CUSTOMIZE -> "Customize";
            };
            MapleUi.text(g, font, label, popX + 12, ry + (MENU_ROW - MapleUi.LINE) / 2, t.text, false);
            if (menuActs.get(i) == Act.CUSTOMIZE) MapleUi.icon(g, popX + popW - 22, ry + (MENU_ROW - 10) / 2, 10, MapleUi.ICON_SETTINGS, hover ? accentInk : t.muted);
        }
    }

    // customize popover chips: footer buttons
    private int footY() { return popY + popH - 28; }
    private int chipW() { return (popW - POP_PAD * 2 - 6) / 2; }

    private void drawChip(GuiGraphics g, int x, int y, int w, String label, boolean hover, MapleTheme t) {
        MaplePanel.card(g, x, y, w, 20, 6, hover ? t.cardHoverFill : t.cardSurface, hover ? Gfx.withAlpha(t.accent, 0x80) : t.elevatedBorder, 0);
        MapleUi.centered(g, font, MapleUi.fitBody(font, label, w - 8), x + w / 2, y + (20 - MapleUi.LINE) / 2, t.text);
    }

    private ClickGuiLayout.Rect customizeLockRect() {
        return new ClickGuiLayout.Rect(popX + popW - 76, popY + 8, 46, 16);
    }

    private void drawCustomize(GuiGraphics g, int mx, int my, MapleTheme t) {
        HudElement e = selectedElement();
        if (e == null || style == null) return;
        int accentInk = t.light ? t.accent : t.accentLight;
        MaplePanel.popup(g, popX, popY, popW, popH, 10, t);
        Gfx.fillRound(g, popX + 1, popY + 1, popW - 2, 28, 9, t.headerFill);
        MaplePanel.divider(g, popX + POP_PAD, popY + 29, popW - POP_PAD * 2, t);
        MapleUi.headingText(g, font, MapleUi.fitSmall(font, e.label().toUpperCase(Locale.ROOT), popW - POP_PAD * 2 - 84), popX + POP_PAD, popY + 10, accentInk);

        boolean locked = HudLayout.isLocked(e, config());
        ClickGuiLayout.Rect lockR = customizeLockRect();
        boolean lockHov = !confirmResetModal.isOpen() && lockR.contains(mx, my);
        Gfx.fillRound(g, lockR.x(), lockR.y(), lockR.w(), lockR.h(), 5, locked ? t.accentMuted : (lockHov ? t.cardHoverFill : t.subtleSurface));
        Gfx.strokeRound(g, lockR.x(), lockR.y(), lockR.w(), lockR.h(), 5, 0.5f, locked ? Gfx.withAlpha(t.accent, 0x90) : (lockHov ? t.elevatedBorder : t.border));
        Glyphs.draw(g, Icons.LOCKCHAT, lockR.x() + 4, lockR.y() + 4, 8, locked ? accentInk : t.muted);
        MapleUi.smallText(g, font, locked ? "Locked" : "Lock", lockR.x() + 14, lockR.y() + 5, locked ? accentInk : (lockHov ? t.text : t.muted), false);
        if (lockHov) MapleTooltip.track("hud:lockpill", locked ? "Unlock widget position" : "Lock widget position", mx, my);

        boolean overClose = !confirmResetModal.isOpen() && mx >= popX + popW - 26 && mx < popX + popW - 8 && my >= popY + 8 && my < popY + 26;
        if (overClose) Gfx.fillRound(g, popX + popW - 26, popY + 8, 18, 18, 5, t.cardHoverFill);
        MapleUi.icon(g, popX + popW - 22, popY + 12, 10, MapleUi.ICON_CLOSE, overClose ? t.text : t.muted);
        style.render(g, mx, my, t, true);
        int cw = chipW(), fy = footY();
        drawChip(g, popX + POP_PAD, fy, cw, "Reset options", !confirmResetModal.isOpen() && mx >= popX + POP_PAD && mx < popX + POP_PAD + cw && my >= fy && my < fy + 20, t);
        int rx = popX + POP_PAD + cw + 6;
        drawChip(g, rx, fy, cw, "Reset position", !confirmResetModal.isOpen() && mx >= rx && mx < rx + cw && my >= fy && my < fy + 20, t);
    }

    private void drawList(GuiGraphics g, int mx, int my, MapleTheme t) {
        var cfg = config();
        int accentInk = t.light ? t.accent : t.accentLight;
        MaplePanel.popup(g, popX, popY, popW, popH, 10, t);
        Gfx.fillRound(g, popX + 1, popY + 1, popW - 2, 24, 9, t.headerFill);
        MaplePanel.divider(g, popX + POP_PAD, popY + 25, popW - POP_PAD * 2, t);
        MapleUi.headingText(g, font, "WIDGETS", popX + POP_PAD, popY + 10, accentInk);
        int sx = popX + POP_PAD, sy = popY + 28, sw = popW - POP_PAD * 2;
        boolean focus = search != null && search.isFocused();
        MapleTextField.drawChrome(g, sx, sy, sw, 18, 6f, focus, t);
        MapleUi.icon(g, sx + 6, sy + 4, 10, MapleUi.ICON_SEARCH, focus ? accentInk : t.muted);
        List<HudElement> rows = listMatches();
        if (rows.isEmpty()) { MapleUi.centeredSmall(g, font, "No widgets match.", popX + popW / 2, listTop() + 7, t.muted); return; }
        for (int i = 0; i < listVisible; i++) {
            int idx = listScroll + i;
            if (idx >= rows.size()) break;
            HudElement e = rows.get(idx);
            int ry = listTop() + i * LIST_ROW;
            boolean hover = mx >= popX + 4 && mx < popX + popW - 4 && my >= ry && my < ry + LIST_ROW;
            boolean isSel = e.id().equals(selected);
            if (isSel || hover) Gfx.fillRound(g, popX + 4, ry, popW - 8, LIST_ROW, 5, isSel ? t.cardSelected : t.cardHoverFill);
            boolean removed = e.removed(cfg), off = !removed && !e.enabled(cfg);
            int chipW = 52, chipX = popX + popW - POP_PAD - chipW, cy = ry + 2;
            boolean overChip = mx >= chipX && mx < chipX + chipW && my >= cy && my < cy + LIST_ROW - 4;
            int chipFill = removed ? (overChip ? t.accentLight : t.accent) : (overChip ? t.cardHoverFill : t.cardSurface);
            int chipEdge = removed ? Gfx.withAlpha(accentInk, 0xA0) : t.border;
            Gfx.fillRound(g, chipX, cy, chipW, LIST_ROW - 4, 5, chipFill);
            Gfx.strokeRound(g, chipX, cy, chipW, LIST_ROW - 4, 5, 0.5f, chipEdge);
            MapleUi.centeredSmall(g, font, removed ? "Add" : "Remove", chipX + chipW / 2, cy + (LIST_ROW - 4 - 8) / 2, removed ? t.onAccent : t.text);
            int dotColor = removed ? Gfx.withAlpha(t.muted, 0x70) : (off ? t.muted : t.good);
            Gfx.fillRound(g, popX + POP_PAD, ry + (LIST_ROW - 4) / 2, 4, 4, 2, dotColor);
            int textX = popX + POP_PAD + 8;
            int labelMax = chipX - textX - (off ? 34 : 6);
            MapleUi.text(g, font, MapleUi.fitBody(font, e.label(), labelMax), textX, ry + (LIST_ROW - MapleUi.LINE) / 2, removed || off ? t.muted : t.text, false);
            if (off) MapleUi.rightSmall(g, font, "Off", chipX - 6, ry + (LIST_ROW - 8) / 2, t.muted);
        }
        int total = rows.size();
        if (total > listVisible) MapleUi.scrollbar(g, popX + popW - 5, listTop(), listVisible * LIST_ROW, listScroll / (float) (total - listVisible), listVisible / (float) total, t);
    }

    // ---- input ----------------------------------------------------------------------------------------------------------

    private boolean snapping() { return (McInput.INSTANCE.modifiers() & Keys.MOD_ALT) == 0; }

    @Override protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (rustUi != null) {
            boolean handled = rustUi.mouse(event.x(), event.y(), event.button(), true);
            drainNativeEvents();
            return handled || super.onMouseClicked(event, doubleClick);
        }
        closedThisClick = false;
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (confirmResetModal.isOpen()) return confirmResetModal.mouseClicked(mx, my, button);

        if (pop == Pop.NONE && button == 0 && selectedElement() != null) {
            HudElement sel = selectedElement();
            var cfg = config();
            if (!sel.removed(cfg)) {
                int ex = sel.x(cfg, width), ey = sel.y(cfg, height), ew = sel.width(), eh = sel.height();
                int tbIdx = toolbarButtonAt(sel, ex, ey, ew, eh, mx, my);
                if (tbIdx >= 0) {
                    int slot = hasOptions(sel) ? tbIdx : (tbIdx + 1);
                    switch (slot) {
                        case 0 -> openCustomize(sel);
                        case 1 -> { if (sel.enabled(cfg)) HudLayout.disable(sel, cfg); else HudLayout.enable(sel, cfg); }
                        case 2 -> HudLayout.setLocked(sel, cfg, !HudLayout.isLocked(sel, cfg));
                        default -> { HudLayout.remove(sel, cfg); deselect(); }
                    }
                    return true;
                }
            }
        }

        if (pop != Pop.NONE && !inPop(mx, my)) { closePop(); closedThisClick = true; }
        else if (pop != Pop.NONE) return clickPopup(event, doubleClick);

        if (button == 0 && super.onMouseClicked(event, doubleClick)) return true;
        var cfg = config();

        HudElement hit = HudLayout.hit(HudElementRegistry.all(), cfg, width, height, mx, my, 4);
        if (button == 1) {
            if (hit != null) openMenu(hit, mx, my); else deselect();
            return true;
        }
        if (button != 0) return false;
        if (hit != null) {
            select(hit.id());
            drag.begin(hit, cfg, width, height, mx, my);
            return true;
        }
        deselect();
        return false;
    }

    private boolean clickPopup(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        int button = event.button();
        HudElement e = selectedElement();
        var cfg = config();
        switch (pop) {
            case MENU -> {
                if (button != 0 || e == null) return true;
                int i = (int) ((my - (popY + 4)) / MENU_ROW);
                if (i < 0 || i >= menuActs.size()) return true;
                switch (menuActs.get(i)) {
                    case TOGGLE -> { if (e.enabled(cfg)) HudLayout.disable(e, cfg); else HudLayout.enable(e, cfg); closePop(); }
                    case REMOVE -> { HudLayout.remove(e, cfg); deselect(); closePop(); }
                    case CUSTOMIZE -> openCustomize(e);
                }
            }
            case CUSTOMIZE -> {
                if (e == null || style == null) { closePop(); return true; }
                if (button == 0 && customizeLockRect().contains(mx, my)) {
                    HudLayout.setLocked(e, cfg, !HudLayout.isLocked(e, cfg));
                    return true;
                }
                if (button == 0 && mx >= popX + popW - 26 && mx < popX + popW - 8 && my >= popY + 8 && my < popY + 26) { closePop(); return true; }
                if (style.contains(mx, my)) { style.mouseClicked(mx, my, button); return true; }
                if (button == 0 && my >= footY() && my < footY() + 20) {
                    if (mx >= popX + POP_PAD && mx < popX + POP_PAD + chipW()) {
                        confirmResetModal.open(
                            "Reset Options",
                            "Restore default style options for " + e.label() + "?",
                            "Reset",
                            "Cancel",
                            Icons.SETTINGS,
                            style::reset
                        );
                    } else if (mx >= popX + POP_PAD + chipW() + 6 && mx < popX + popW - POP_PAD) {
                        confirmResetModal.open(
                            "Reset Position",
                            "Move " + e.label() + " back to its default position?",
                            "Reset",
                            "Cancel",
                            Icons.MOVE,
                            () -> HudLayout.resetPosition(e, cfg, width, height)
                        );
                    }
                }
            }
            case LIST -> {
                if (super.onMouseClicked(event, doubleClick)) return true;
                if (search.isFocused() && !(mx >= search.getX() && mx < search.getX() + search.getWidth() && my >= search.getY() - 3 && my < search.getY() + 15)) search.setFocused(false);
                if (button != 0) return true;
                int i = (int) ((my - listTop()) / LIST_ROW);
                List<HudElement> rows = listMatches();
                if (my < listTop() || i < 0 || i >= listVisible || listScroll + i >= rows.size()) return true;
                HudElement row = rows.get(listScroll + i);
                boolean chip = mx >= popX + popW - POP_PAD - 52;
                if (row.removed(cfg)) { HudLayout.restore(row, cfg); select(row.id()); }
                else if (chip) { HudLayout.remove(row, cfg); if (row.id().equals(selected)) deselect(); }
                else { select(row.id()); closePop(); }
                layoutList();
            }
            default -> { }
        }
        return true;
    }

    private void moveDragged(MouseButtonEvent event) {
        drag.update(config(), width, height, event.x(), event.y(), HudElementRegistry.all(), snapping() ? SNAP_UNITS : 0);
    }

    @Override protected boolean onMouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (rustUi != null) {
            rustUi.pointerMoved(event.x(), event.y());
            drainNativeEvents();
            return true;
        }
        if (drag.active()) { moveDragged(event); return true; }
        if (pop == Pop.CUSTOMIZE && style != null && style.mouseDragged(event.x())) return true;
        return super.onMouseDragged(event, dx, dy);
    }

    @Override protected boolean onMouseReleased(MouseButtonEvent event) {
        if (rustUi != null) {
            boolean handled = rustUi.mouse(event.x(), event.y(), event.button(), false);
            drainNativeEvents();
            return handled || super.onMouseReleased(event);
        }
        drag.end();
        if (style != null) style.mouseReleased();
        return super.onMouseReleased(event);
    }

    @Override protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (rustUi != null) {
            boolean handled = rustUi.scroll(x, y, h, v);
            drainNativeEvents();
            return handled || super.onMouseScrolled(x, y, h, v);
        }
        if (pop == Pop.CUSTOMIZE && style != null && style.mouseScrolled(x, y, v)) return true;
        if (pop == Pop.LIST && inPop(x, y)) {
            listScroll = listScroll - (int) Math.signum(v);
            layoutList();
            return true;
        }
        return super.onMouseScrolled(x, y, h, v);
    }

    @Override protected boolean onKeyPressed(KeyEvent event) {
        if (rustUi != null) {
            boolean handled = rustUi.key(event, true);
            drainNativeEvents();
            return handled || super.onKeyPressed(event);
        }
        int key = event.key();
        if (confirmResetModal.isOpen()) return confirmResetModal.keyPressed(key);
        boolean typing = search != null && search.isFocused();
        if (typing) {
            if (key == Keys.ESCAPE) { if (!query.isEmpty()) search.setValue(""); else search.setFocused(false); return true; }
            return super.onKeyPressed(event);
        }
        if (key == Keys.ESCAPE) {
            if (pop != Pop.NONE) { closePop(); return true; }
            if (!selected.isEmpty()) { deselect(); return true; }
            return super.onKeyPressed(event);
        }
        if (key == Keys.F && (event.modifiers() & Keys.MOD_CONTROL) != 0) { openList(); setFocused(search); search.setFocused(true); return true; }
        HudElement sel = selectedElement();
        if (pop == Pop.CUSTOMIZE && style != null && style.contains(McInput.INSTANCE.mouseX(), McInput.INSTANCE.mouseY()) && style.keyPressed(key)) return true;
        if (sel != null && pop != Pop.CUSTOMIZE && !sel.removed(config())) {
            if (key == Keys.DELETE) { HudLayout.remove(sel, cfgRemove()); return true; }
            int step = (event.modifiers() & Keys.MOD_SHIFT) != 0 ? NUDGE_BIG : NUDGE;
            int dx = key == Keys.LEFT ? -step : key == Keys.RIGHT ? step : 0, dy = key == Keys.UP ? -step : key == Keys.DOWN ? step : 0;
            if (dx != 0 || dy != 0) { HudLayout.nudge(sel, config(), dx, dy, width, height); return true; }
        }
        return super.onKeyPressed(event);
    }

    @Override protected boolean onKeyReleased(KeyEvent event) {
        if (rustUi != null) {
            boolean handled = rustUi.key(event, false);
            return handled;
        }
        return super.onKeyReleased(event);
    }

    @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return rustUi != null && rustUi.compositionCommit(event.codepointAsString()) || super.charTyped(event);
    }

    @Override protected void updateNarrationState(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (rustUi != null && !rustUi.narration().isBlank()) {
            output.add(net.minecraft.client.gui.narration.NarratedElementType.HINT, Component.literal(rustUi.narration()));
        }
    }

    private dev.mapleclient.core.config.MapleConfig cfgRemove() {
        var cfg = config();
        HudElement sel = selectedElement();
        if (sel != null) HudLayout.remove(sel, cfg);
        deselect();
        closePop();
        return cfg;
    }

    // ---- test hooks -----------------------------------------------------------------------------------------------------
    // The in-game check drives this screen with real mouse input and needs to know where things are (GUI units).

    public String openPopup() {
        return rustUi == null ? pop.name() : switch (rustUi.hudPopup()) {
            case 1 -> "LIST";
            case 2 -> "CUSTOMIZE";
            case 3 -> "MENU";
            default -> "NONE";
        };
    }
    public int[] widgetCentre(String id) {
        var cfg = config();
        return HudElementRegistry.find(id).map(e -> new int[] {e.x(cfg, width) + e.width() / 2, e.y(cfg, height) + e.height() / 2}).orElse(null);
    }
    public int[] widgetBounds(String id) {
        var cfg = config();
        return HudElementRegistry.find(id).map(e -> new int[] {e.x(cfg, width), e.y(cfg, height), e.width(), e.height()}).orElse(null);
    }
    /** 0 = Mods/Settings, 1 = Widgets, 2 = Done. */
    public int[] clusterButtonCentre(int index) {
        if (rustUi != null) {
            int componentId = index == 0 ? 310 : index == 1 ? 311 : 314;
            float[] bounds = rustUi.componentBounds(componentId);
            if (bounds != null) return new int[] {Math.round(bounds[0] + bounds[2] / 2), Math.round(bounds[1] + bounds[3] / 2)};
        }
        return new int[] {buttonCentreX[index], buttonCentreY[index]};
    }
    public int[] menuRowCentre(int index) {
        if (rustUi != null) {
            float[] bounds = rustUi.componentBounds(345);
            if (bounds != null) return new int[] {Math.round(bounds[0] + bounds[2] / 2), Math.round(bounds[1] + 11 + index * 22)};
        }
        return new int[] {popX + popW / 2, popY + 4 + index * MENU_ROW + MENU_ROW / 2};
    }
    public int[] listRowCentre(int index) {
        if (rustUi != null) {
            float[] bounds = rustUi.componentBounds(331);
            if (bounds != null) return new int[] {Math.round(bounds[0] + bounds[2] / 2), Math.round(bounds[1] + 12 + index * 24)};
        }
        return new int[] {popX + POP_PAD + 20, listTop() + (index - listScroll) * LIST_ROW + LIST_ROW / 2};
    }
    public int[] listChipCentre(int index) {
        if (rustUi != null) {
            float[] bounds = rustUi.componentBounds(331);
            if (bounds != null) return new int[] {Math.round(bounds[0] + bounds[2] - 34), Math.round(bounds[1] + 12 + index * 24)};
        }
        return new int[] {popX + popW - POP_PAD - 26, listTop() + (index - listScroll) * LIST_ROW + LIST_ROW / 2};
    }
    public int[] customizeChipCentre(int index) {
        if (rustUi != null) {
            float[] bounds = rustUi.componentBounds(index == 0 ? 334 : 333);
            if (bounds != null) return new int[] {Math.round(bounds[0] + bounds[2] / 2), Math.round(bounds[1] + bounds[3] / 2)};
        }
        return new int[] {popX + POP_PAD + index * (chipW() + 6) + chipW() / 2, footY() + 10};
    }
    public int[] confirmResetButtonCentre() {
        if (rustUi != null) {
            float[] bounds = rustUi.componentBounds(350);
            if (bounds != null) return new int[] {Math.round(bounds[0] + bounds[2] / 2), Math.round(bounds[1] + bounds[3] / 2)};
        }
        return confirmResetModal.confirmCentre();
    }
    public java.util.List<String> menuLabels() {
        if (rustUi != null) {
            HudElement element = selectedElement();
            if (element == null) return java.util.List.of();
            java.util.ArrayList<String> labels = new java.util.ArrayList<>();
            labels.add(element.enabled(config()) ? "Disable widget" : "Enable widget");
            labels.add("Remove widget");
            if (hasOptions(element)) labels.add("Customize");
            return labels;
        }
        java.util.List<String> out = new ArrayList<>();
        HudElement e = selectedElement();
        for (Act a : menuActs) out.add(switch (a) {
            case TOGGLE -> e != null && e.enabled(config()) ? "Disable widget" : "Enable widget";
            case REMOVE -> "Remove widget";
            case CUSTOMIZE -> "Customize";
        });
        return out;
    }
}
