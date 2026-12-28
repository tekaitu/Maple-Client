package dev.mapleclient.client;

import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.runtime.MapleNearbyServerAccess;
import dev.mapleclient.client.runtime.MapleServerListAccess;
import dev.mapleclient.client.ui.MapleChrome;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.render.McTextMetrics;
import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.layout.ServersLayout;
import dev.mapleclient.core.runtime.HookId;
import dev.mapleclient.core.runtime.HookRegistry;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.core.ui.ServersPage;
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
    private final Anim.Clock clock = new Anim.Clock();
    private final float[] hover = new float[ServersPage.Action.values().length];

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
    @Override protected void repositionElements() {
        super.repositionElements();
        ServersLayout at = new ServersLayout(width, height);
        if (serverSelectionList != null) serverSelectionList.updateSizeAndPosition(at.list.w(), at.list.h() - 4, at.list.x(), at.list.y() + 2);
        for (var child : List.copyOf(children())) {
            if (child instanceof net.minecraft.client.gui.components.StringWidget label) { label.visible = false; continue; }
            if (!(child instanceof Button b)) continue;
            if (b.getMessage().getContents() instanceof TranslatableContents tc && tc.getKey().equals("gui.back")) { b.visible = false; continue; }
            ServersPage.Action action = actionOf(b);
            if (action == null) continue;
            var place = at.button(action.ordinal());
            b.setX(place.x()); b.setY(place.y());
            b.setWidth(place.w()); b.setHeight(place.h());
            b.setAlpha(0f);   // Maple draws it in drawMapleButtons.
        }
    }

    /** What the details panel shows, or null when nothing is selected. */
    private ServersPage.Server selected() {
        if (serverSelectionList == null) return null;
        if (serverSelectionList.getSelected() instanceof ServerSelectionList.OnlineServerEntry entry) {
            ServerData data = entry.getServerData();
            return new ServersPage.Server(data.name, data.ip, switch (data.state()) {
                case SUCCESSFUL -> ServersPage.Status.ONLINE;
                case INCOMPATIBLE -> ServersPage.Status.OTHER_VERSION;
                case UNREACHABLE -> ServersPage.Status.UNREACHABLE;
                default -> ServersPage.Status.CHECKING;
            }, data.status == null ? null : data.status.getString(), data.ping, data.version == null ? null : data.version.getString());
        }
        if (serverSelectionList.getSelected() instanceof MapleNearbyServerAccess entry) {
            var game = entry.maple$server();
            return new ServersPage.Server(game.getMotd(), minecraft.options.hideServerAddress ? null : game.getAddress(), ServersPage.Status.NEARBY, null, 0, null);
        }
        return null;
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
        ServersPage.draw(McCanvas.of(g), McTextMetrics.INSTANCE, new ServersLayout(width, height), selected(), dev.mapleclient.client.ui.Look.CURRENT);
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
        float seconds = clock.tick();
        for (var child : this.children()) {
            if (!(child instanceof Button b) || !b.visible) continue;
            ServersPage.Action action = actionOf(b);
            if (action == null) continue;
            int i = action.ordinal();
            hover[i] = Motion.approach(hover[i], b.active && b.isHovered() ? 1f : 0f, seconds, 18f);
            ServersPage.button(McCanvas.of(g), McTextMetrics.INSTANCE, b.getX(), b.getY(), b.getWidth(), b.getHeight(), action, b.getMessage().getString(),
                new Buttons.State(b.active, b.isFocused(), false, hover[i], 0f, 0f), dev.mapleclient.client.ui.Look.CURRENT);
        }
    }

    /** Null for a button that is not one of Minecraft's own on this page. */
    private static ServersPage.Action actionOf(Button button) {
        if (!(button.getMessage().getContents() instanceof TranslatableContents tc)) return null;
        return switch (tc.getKey()) {
            case "selectServer.select" -> ServersPage.Action.JOIN;
            case "selectServer.direct" -> ServersPage.Action.DIRECT;
            case "selectServer.add" -> ServersPage.Action.ADD;
            case "selectServer.edit" -> ServersPage.Action.EDIT;
            case "selectServer.delete" -> ServersPage.Action.DELETE;
            case "selectServer.refresh" -> ServersPage.Action.REFRESH;
            default -> null;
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
