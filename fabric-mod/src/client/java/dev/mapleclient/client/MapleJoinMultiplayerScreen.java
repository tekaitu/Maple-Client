package dev.mapleclient.client;

import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.runtime.MapleServerListAccess;
import dev.mapleclient.client.ui.MapleChrome;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.core.runtime.HookId;
import dev.mapleclient.core.runtime.HookRegistry;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.render.Icons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft's own Multiplayer screen, with official Maple partner servers from {@link MapleDashboard}
 * pinned cleanly at the top above personal saved servers, preserving vanilla server Ping bars with a
 * gold partner star underneath the indicator, delayed {@link MapleTooltip} cards, and non-destructive button theming.
 */
public class MapleJoinMultiplayerScreen extends JoinMultiplayerScreen {
    private static final int STAR = 0xFFFACC15, STAR_ON_LIGHT = 0xFFC27803;
    private static final Component EDIT = Component.translatable("selectServer.edit"), DELETE = Component.translatable("selectServer.delete");

    private final List<PartnerEntry> partnerEntries = new ArrayList<>();
    private Screen parent;
    private MapleChrome chrome;
    private DashboardConfig applied;
    private ServerSelectionList appliedList;

    public MapleJoinMultiplayerScreen(Screen parent) { super(parent); this.parent = parent; }

    /** Opened while playing, the list leads back to the pause menu. That has no world any more once another server is joined. */
    @Override public void join(net.minecraft.client.multiplayer.ServerData server) {
        if (minecraft.level != null) parent = new MapleTitleScreen();
        super.join(server);
    }

    @Override protected void init() {
        super.init();
        syncPartners();
        onSelectedChange();
        int margin = width < 360 ? 8 : 12;
        int stageW = Math.min(780, width - margin * 2), left = (width - stageW) / 2;
        chrome = new MapleChrome(this, MapleChrome.Section.MULTIPLAYER, parent, this::onClose, null);
        chrome.attach(left, stageW, this::addRenderableWidget);
    }
    /** The page: the list, the details beside it where there is room, and one or two rows of buttons below. */
    private record Layout(int x, int stageW, int listY, int listW, int listH, int footerY, int perRow) {
        static Layout of(int width, int height) {
            int margin = width < 360 ? 8 : 12, stageW = Math.min(780, width - margin * 2), perRow = stageW >= 490 ? 6 : 3;
            int listY = stageW < 360 ? 42 : 46, footerY = height - margin - 6 / perRow * 24;
            int listW = stageW >= 480 ? stageW - Math.min(182, stageW / 3) - 8 : stageW;
            return new Layout((width - stageW) / 2, stageW, listY, listW, Math.max(24, footerY - listY - 8), footerY, perRow);
        }
        boolean details() { return listW < stageW; }
    }

    @Override protected void repositionElements() {
        super.repositionElements();
        Layout at = Layout.of(width, height);
        if (serverSelectionList != null) serverSelectionList.updateSizeAndPosition(at.listW, at.listH - 4, at.x, at.listY + 2);
        String[] keys = {"selectServer.direct", "selectServer.add", "selectServer.refresh", "selectServer.edit", "selectServer.delete", "selectServer.select"};
        for (var child : List.copyOf(children())) {
            if (child instanceof net.minecraft.client.gui.components.StringWidget label) { label.visible = false; continue; }
            if (!(child instanceof Button b) || !(b.getMessage().getContents() instanceof TranslatableContents tc)) continue;
            String key = tc.getKey();
            if (key.equals("gui.back")) {
                b.visible = false;
                continue;
            }
            int index = List.of(keys).indexOf(key);
            if (index < 0) continue;
            int gap = 4, bw = (at.stageW - gap * (at.perRow - 1)) / at.perRow;
            b.setX(at.x + index % at.perRow * (bw + gap)); b.setY(at.footerY + index / at.perRow * 24);
            b.setWidth(bw); b.setHeight(20);
            b.setAlpha(0f);   // Maple draws it in drawMapleButtons.
        }
    }

    private void drawWorkspace(GuiGraphics g) {
        var t = dev.mapleclient.client.ui.Look.CURRENT;
        Layout at = Layout.of(width, height);
        dev.mapleclient.client.ui.MaplePage.surface(g, at.x, at.listY, at.listW, at.listH, t);
        if (!at.details()) return;
        int x = at.x + at.listW + 8, w = at.stageW - at.listW - 8, left = x + 10, room = w - 20, bottom = at.listY + at.listH - 8;
        dev.mapleclient.client.ui.MaplePage.surface(g, x, at.listY, w, at.listH, t);
        dev.mapleclient.client.ui.MaplePage.section(g, font, left, at.listY + 12, "Server details", t);
        dev.mapleclient.client.ui.MaplePanel.divider(g, left, at.listY + 27, room, t);
        int y = at.listY + 38;
        if (serverSelectionList == null || !(serverSelectionList.getSelected() instanceof ServerSelectionList.OnlineServerEntry entry)) {
            for (String line : MapleUi.wrapSmall(font, "Select a server to see its details.", room, 3)) {
                MapleUi.smallText(g, font, line, left, y, t.muted, false);
                y += 11;
            }
            return;
        }
        ServerData data = entry.getServerData();
        MapleUi.text(g, font, MapleUi.fitBody(font, data.name, room), left, y, t.text, false);
        y += 17;
        for (String[] row : details(data)) {
            if (y + 20 > bottom) return;
            MapleUi.smallText(g, font, row[0], left, y, t.muted, false);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, row[1], room), left, y + 10, t.text, false);
            y += 25;
        }
    }

    /** What is known about a server, as pairs of a label and a value. */
    private static List<String[]> details(ServerData data) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"Address", data.ip});
        boolean answered = data.state() == ServerData.State.SUCCESSFUL || data.state() == ServerData.State.INCOMPATIBLE;
        rows.add(new String[] {"Status", switch (data.state()) {
            case SUCCESSFUL -> "Online";
            case INCOMPATIBLE -> "Another version of Minecraft";
            case UNREACHABLE -> "Can't be reached";
            default -> "Checking";
        }});
        if (!answered) return rows;
        if (data.state() == ServerData.State.SUCCESSFUL) {
            if (data.status != null && !data.status.getString().isBlank()) rows.add(new String[] {"Players", data.status.getString()});
            rows.add(new String[] {"Ping", data.ping + " ms"});
        }
        if (data.version != null && !data.version.getString().isBlank()) rows.add(new String[] {"Version", data.version.getString()});
        return rows;
    }

    @Override public void tick() {
        super.tick();
        syncPartners();
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        MapleAssetTextures.drawBackdrop(g, width, height);
        dev.mapleclient.client.ui.MapleUi.backdrop(g, width, height, dev.mapleclient.client.ui.Look.CURRENT);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        dev.mapleclient.client.ui.Look.refresh(dev.mapleclient.core.config.MapleConfig.get(minecraft.gameDirectory.toPath()));
        MapleTooltip.beginFrame(this);
        syncPartners();
        chrome.drawHeader(g, dev.mapleclient.client.ui.Look.CURRENT);
        for (PartnerEntry e : partnerEntries) e.startVisible = false;
        drawWorkspace(g);
        super.render(g, mouseX, mouseY, delta);
        drawMapleButtons(g);
        chrome.drawOverlay(g, mouseX, mouseY, dev.mapleclient.client.ui.Look.CURRENT);
        MapleTooltip.renderTracked(g, font, width, height, dev.mapleclient.client.ui.Look.CURRENT);
    }

    @Override public void removed() {
        MapleTooltip.reset();
        super.removed();
    }

    /**
     * Styles ONLY recognized vanilla Multiplayer buttons so third-party mod buttons injected into this screen keep
     * their original rendering untouched.
     */
    private void drawMapleButtons(GuiGraphics g) {
        var font = Minecraft.getInstance().font;
        var t = dev.mapleclient.client.ui.Look.CURRENT;
        int accentInk = t.light ? t.accent : t.accentLight;
        for (var child : this.children()) {
            if (!(child instanceof Button b) || !b.visible) continue;
            Component label = b.getMessage();
            int icon = iconFor(label);
            if (icon < 0) continue;
            int x = b.getX(), y = b.getY(), w = b.getWidth(), h = b.getHeight();
            boolean lit = b.active && b.isHoveredOrFocused();
            int fill = !b.active ? Gfx.scaleAlpha(t.panel, 0.72f) : (lit ? t.cardHoverFill : (t.panel | 0xFF000000));
            if (t.glass && b.active && !lit) fill = Gfx.withAlpha(t.panel, 0xCC);
            int edge = !b.active ? t.border : lit ? Gfx.withAlpha(accentInk, 0xB8) : t.border;
            Gfx.fillRound(g, x, y, w, h, 5, fill);
            Gfx.strokeRound(g, x, y, w, h, 5, 0.5f, edge);
            int color = b.active ? t.text : t.muted;
            int textW = font.width(label), iconW = textW + 22 <= w ? 10 : 0;
            int total = textW + (iconW > 0 ? iconW + 4 : 0), left = x + (w - total) / 2, ty = y + (h - 8) / 2;
            if (iconW > 0) { Glyphs.draw(g, icon, left, y + (h - 10) / 2, 10, lit ? accentInk : color); left += iconW + 4; }
            MapleUi.text(g, font, MapleUi.fitBody(font, label.getString(), Math.max(12, x + w - left - 5)), left, ty, color, false);
        }
    }

    private static int iconFor(Component label) {
        if (!(label.getContents() instanceof TranslatableContents tc)) return -1;
        return switch (tc.getKey()) {
            case "selectServer.select" -> Icons.MULTIPLAYER;
            case "selectServer.direct" -> Icons.GLOBE;
            case "selectServer.add" -> Icons.ADD;
            case "selectServer.edit" -> Icons.EDIT;
            case "selectServer.delete" -> Icons.DELETE;
            case "selectServer.refresh" -> Icons.REFRESH;
            case "gui.back" -> Icons.BACK;
            default -> -1;
        };
    }

    /** The START button joins with one click, where a row needs two, so the screen handles it. */
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        ServerSelectionList list = this.serverSelectionList;
        if (chrome.mouseClicked(event.x(), event.y(), event.button())) return true;
        if (list != null && event.button() == 0) {
            for (PartnerEntry e : partnerEntries) {
                if (e.hitsStart(event.x(), event.y(), list.getY(), list.getY() + list.getHeight())) {
                    join(e.serverData());
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** Pins partner rows to the TOP of the list above personal servers whenever vanilla rebuilds the list or dashboard updates. */
    private void syncPartners() {
        ServerSelectionList list = this.serverSelectionList;
        if (list == null) return;
        DashboardConfig cfg = MapleDashboard.get();
        boolean atTop = true;
        if (!partnerEntries.isEmpty()) {
            if (list.children().size() < partnerEntries.size()) {
                atTop = false;
            } else {
                for (int i = 0; i < partnerEntries.size(); i++) {
                    if (list.children().get(i) != partnerEntries.get(i)) {
                        atTop = false;
                        break;
                    }
                }
            }
        }
        if (cfg == applied && list == appliedList && (atTop || cfg.partners().isEmpty())) return;

        if (!(list instanceof MapleServerListAccess listAccess)) {
            HookRegistry.recordSkipped(HookId.SERVER_LIST_ACCESS, "ServerSelectionListMixin not applied");
            return;
        }
        HookRegistry.recordRan(HookId.SERVER_LIST_ACCESS);
        ServerSelectionList.Entry prevSelected = list.getSelected();
        for (PartnerEntry e : partnerEntries) {
            if (list.children().contains(e)) listAccess.maple$removeEntry(e);
        }
        partnerEntries.clear();

        List<ServerSelectionList.Entry> personal = new ArrayList<>(list.children());
        for (ServerSelectionList.Entry entry : personal) {
            listAccess.maple$removeEntry(entry);
        }

        DashboardConfig.Advertised ad = cfg.advertised();
        for (DashboardConfig.Partner p : cfg.partners()) {
            boolean advertised = ad != null && ad.partnerId().equals(p.id());
            PartnerEntry e = new PartnerEntry(list, this, p, advertised, advertised && ad.startButton() ? ad.label() : "");
            partnerEntries.add(e);
            listAccess.maple$addEntry(e);
        }
        for (ServerSelectionList.Entry entry : personal) {
            listAccess.maple$addEntry(entry);
        }
        if (prevSelected != null && list.children().contains(prevSelected)) {
            list.setSelected(prevSelected);
        }
        applied = cfg;
        appliedList = list;
        onSelectedChange();
    }

    /** Partner rows are managed by the dashboard, so the Edit and Delete buttons stay off while one is selected. */
    @Override protected void onSelectedChange() {
        super.onSelectedChange();
        if (this.serverSelectionList == null || !(this.serverSelectionList.getSelected() instanceof PartnerEntry)) return;
        for (var child : this.children()) {
            if (child instanceof AbstractWidget w && (EDIT.equals(w.getMessage()) || DELETE.equals(w.getMessage()))) w.active = false;
        }
    }

    /** Vanilla reorders saved servers with Shift+Up/Down by list index; never reorder partner rows or move a personal row above partners. */
    @Override public boolean keyPressed(KeyEvent event) {
        if (chrome.keyPressed(event.key())) return true;
        boolean shift = (event.modifiers() & Keys.MOD_SHIFT) != 0;
        boolean vertical = event.key() == Keys.UP || event.key() == Keys.DOWN;
        if (shift && vertical && this.serverSelectionList != null) {
            var sel = this.serverSelectionList.getSelected();
            if (sel instanceof PartnerEntry) return true;
            if (event.key() == Keys.UP && sel != null && this.serverSelectionList.children().indexOf(sel) <= partnerEntries.size()) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    /** A partner row: normal vanilla server row + subtle gold star underneath the 5-bar ping indicator + optional START CTA. */
    static final class PartnerEntry extends ServerSelectionList.OnlineServerEntry {
        private static final int START_W = 42, START_H = 14;
        private final ServerData data;
        private final boolean advertised;
        private final String startLabel;
        private final String partnerName;
        private final Object starTipKey = new Object();
        private final Object startTipKey = new Object();
        private int startX, startY, startW, startH;
        boolean startVisible;

        PartnerEntry(ServerSelectionList list, JoinMultiplayerScreen screen, DashboardConfig.Partner partner, boolean advertised, String startLabel) {
            list.super(screen, new ServerData(partner.name(), partner.address(), ServerData.Type.OTHER));
            this.data = getServerData();
            this.advertised = advertised;
            this.startLabel = startLabel;
            this.partnerName = partner.name();
            this.data.name = partner.name();
        }

        @Override public void renderContent(GuiGraphics g, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = getContentX(), y = getContentY(), w = getContentWidth(), h = getContentHeight();
            var t = dev.mapleclient.client.ui.Look.CURRENT;
            if (advertised) Gfx.fillRound(g, getX(), getY(), getWidth(), getHeight(), 5, t.accentGlow);
            super.renderContent(g, mouseX, mouseY, hovered, delta);

            if (!startLabel.isEmpty()) drawStart(g, mouseX, mouseY, x, y, w, h);

            int starSize = 9;
            int starX = x + w - 12;
            int starY = y + 12;
            if (startVisible && starX + starSize >= startX - 2 && starY + starSize >= startY) {
                starX = Math.max(x + 36, startX - starSize - 4);
            }
            Glyphs.draw(g, Icons.STAR, starX, starY, starSize, t.light ? STAR_ON_LIGHT : STAR);
            if (mouseX >= starX - 2 && mouseX < starX + starSize + 2 && mouseY >= starY - 2 && mouseY < starY + starSize + 2) {
                MapleTooltip.track(starTipKey, "Official Maple partner server", mouseX, mouseY);
            }
        }

        private void drawStart(GuiGraphics g, int mouseX, int mouseY, int x, int y, int w, int h) {
            var font = Minecraft.getInstance().font;
            var t = dev.mapleclient.client.ui.Look.CURRENT;
            startW = START_W;
            startH = START_H;
            startX = x + w - startW - 3;
            startY = y + h - startH;
            startVisible = true;
            boolean over = mouseX >= startX && mouseX < startX + startW && mouseY >= startY && mouseY < startY + startH;
            Gfx.fillRound(g, startX, startY, startW, startH, 5, over ? t.accentLight : t.accent);
            Gfx.strokeRound(g, startX, startY, startW, startH, 5, 0.5f, over ? t.onAccent : t.accentDark);
            String label = MapleUi.fitBody(font, startLabel, startW - 6);
            MapleUi.centered(g, font, label, startX + startW / 2, startY + (startH - MapleUi.LINE) / 2, t.onAccent);
            if (over) MapleTooltip.track(startTipKey, "Connect to " + partnerName, mouseX, mouseY);
        }

        ServerData serverData() { return data; }

        boolean hitsStart(double mx, double my, int listTop, int listBottom) {
            return startVisible && startY >= listTop && startY + startH <= listBottom
                && mx >= startX && mx < startX + startW && my >= startY && my < startY + startH;
        }

        @Override public Component getNarration() {
            return Component.literal("Official Maple partner server ").append(super.getNarration());
        }
    }
}
