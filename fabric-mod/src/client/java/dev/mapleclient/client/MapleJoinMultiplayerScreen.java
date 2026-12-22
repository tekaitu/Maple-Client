package dev.mapleclient.client;

import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.runtime.MapleServerListAccess;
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
    private static final int STAR = 0xFFFACC15;
    private static final Component EDIT = Component.translatable("selectServer.edit"), DELETE = Component.translatable("selectServer.delete");

    private final List<PartnerEntry> partnerEntries = new ArrayList<>();
    private DashboardConfig applied;
    private ServerSelectionList appliedList;

    public MapleJoinMultiplayerScreen(Screen parent) { super(parent); }

    @Override protected void init() {
        super.init();
        syncPartners();
        onSelectedChange();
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
        for (PartnerEntry e : partnerEntries) e.startVisible = false;
        super.render(g, mouseX, mouseY, delta);
        drawMapleButtons(g);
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
            g.drawString(font, label, left, ty, color, false);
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

    /** The START button can sit outside the row, where the list does not deliver clicks, so the screen handles it. */
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        ServerSelectionList list = this.serverSelectionList;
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
        private static final int START_W = 46, START_H = 18;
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
            int accentInk = t.light ? t.accent : t.accentLight;
            if (advertised) {
                Gfx.fillRound(g, x - 3, y - 3, w + 6, h + 6, 4, t.accentGlow);
                Gfx.strokeRound(g, x - 3, y - 3, w + 6, h + 6, 4, 1f, accentInk);
            }
            super.renderContent(g, mouseX, mouseY, hovered, delta);

            if (!startLabel.isEmpty()) drawStart(g, mouseX, mouseY, x, y, w, h);

            int starSize = 9;
            int starX = x + w - 12;
            int starY = y + 12;
            if (startVisible && starX + starSize >= startX - 2 && starY + starSize >= startY) {
                starX = Math.max(x + 36, startX - starSize - 4);
            }
            Glyphs.draw(g, Icons.STAR, starX, starY, starSize, STAR);
            if (mouseX >= starX - 2 && mouseX < starX + starSize + 2 && mouseY >= starY - 2 && mouseY < starY + starSize + 2) {
                MapleTooltip.track(starTipKey, "Official Maple partner server", mouseX, mouseY);
            }
        }

        private void drawStart(GuiGraphics g, int mouseX, int mouseY, int x, int y, int w, int h) {
            var font = Minecraft.getInstance().font;
            var t = dev.mapleclient.client.ui.Look.CURRENT;
            int screenW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
            boolean outside = x + w + 6 + START_W + 4 <= screenW;
            startW = outside ? START_W : 40;
            startH = outside ? START_H : 13;
            startX = outside ? x + w + 6 : x + w - startW - 3;
            startY = outside ? y + (h - startH) / 2 : y + h - startH - 1;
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
