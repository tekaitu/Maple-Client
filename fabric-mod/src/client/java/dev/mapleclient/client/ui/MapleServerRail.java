package dev.mapleclient.client.ui;

import dev.mapleclient.client.MapleJoinMultiplayerScreen;
import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.ServerStatus;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Iconic Feather-inspired left vertical Server Rail backed exclusively by real saved servers
 * ({@code servers.dat}) and configured {@link DashboardConfig.Partner} servers. Renders an honest empty
 * state linking to Multiplayer when no servers exist, plus a crisp selected-server detail popup.
 */
public final class MapleServerRail {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<MapleServerTile.EntryData> entries = new ArrayList<>();
    private final List<MapleServerTile> tiles = new ArrayList<>();
    private int selectedIndex = -1;
    private final List<Hit> hits = new ArrayList<>();
    private MenuLayout.Rect popupRect;

    public List<MapleServerTile.EntryData> reload(Minecraft mc, DashboardConfig dashboard) {
        entries.clear();
        Set<String> seen = new LinkedHashSet<>();
        if (dashboard != null) {
            for (DashboardConfig.Partner p : dashboard.partners()) {
                if (p.address() == null || p.address().isBlank()) continue;
                seen.add(p.address().trim().toLowerCase(Locale.ROOT));
                entries.add(new MapleServerTile.EntryData(p.name(), p.address(), p.tagline(), true, null));
            }
        }
        try {
            ServerList saved = new ServerList(mc);
            saved.load();
            int count = saved.size();
            for (int i = 0; i < count; i++) {
                ServerData data = saved.get(i);
                if (data == null || data.ip == null || data.ip.isBlank()) continue;
                String key = data.ip.trim().toLowerCase(Locale.ROOT);
                if (!seen.add(key)) continue;
                entries.add(new MapleServerTile.EntryData(
                    data.name == null || data.name.isBlank() ? data.ip : data.name,
                    data.ip,
                    "",
                    false,
                    data.getIconBytes()
                ));
            }
        } catch (Exception ignored) {
            // Keep rail safe if servers.dat is missing or unreadable.
        }
        if (selectedIndex >= entries.size()) selectedIndex = -1;
        return entries;
    }

    public int count() { return entries.size(); }

    public boolean isVisible(MenuLayout layout) { return layout != null && layout.sidebar != null; }

    public void attachWidgets(MenuLayout layout, java.util.function.Consumer<MapleServerTile> adder) {
        tiles.clear();
        for (int n = 0; n < layout.partnerTiles.length && n < entries.size(); n++) {
            final int idx = n;
            MapleServerTile.EntryData e = entries.get(n);
            MenuLayout.Rect r = layout.partnerTiles[n];
            MapleServerTile tile = new MapleServerTile(r.x(), r.y(), r.w(), e, b -> {
                if (selectedIndex == idx) {
                    connect(e);
                } else {
                    selectedIndex = idx;
                    syncSelection();
                }
            });
            tile.setSelected(n == selectedIndex);
            tiles.add(tile);
            adder.accept(tile);
            ServerStatus.ensurePinged(e.name(), e.address());
        }
    }

    private void syncSelection() {
        for (int i = 0; i < tiles.size(); i++) {
            tiles.get(i).setSelected(i == selectedIndex);
        }
    }

    public void tick() {
        for (MapleServerTile tile : tiles) tile.refreshTooltip();
    }

    public void renderRailAndDetail(GuiGraphics g, Font font, MenuLayout layout, int screenW, int screenH, int mx, int my, MapleTheme t, Screen host) {
        hits.clear();
        popupRect = null;
        if (layout == null || layout.sidebar == null) return;
        MenuLayout.Rect s = layout.sidebar;
        MaplePanel.rail(g, s.x(), s.y(), s.w(), s.h(), 8, t);

        if (entries.isEmpty()) {
            int cx = s.x() + s.w() / 2;
            int iconSize = Math.min(s.w() - 8, 18);
            MapleAssetTextures.drawEmptyServers(g, cx - iconSize / 2, s.y() + 8, iconSize, iconSize);
            boolean addHover = mx >= s.x() && mx < s.right() && my >= s.y() && my < s.bottom();
            int addY = s.bottom() - iconSize - 6;
            Gfx.fillRound(g, cx - iconSize / 2, addY, iconSize, iconSize, 5, addHover ? t.accent : t.cardFill);
            Gfx.strokeRound(g, cx - iconSize / 2, addY, iconSize, iconSize, 5, 0.5f, addHover ? t.accentLight : t.border);
            Glyphs.draw(g, Icons.ADD, cx - 5, addY + (iconSize - 10) / 2, 10, addHover ? t.onAccent : t.text);
            hits.add(new Hit(s.x(), s.y(), s.w(), s.h(), () -> Minecraft.getInstance().setScreen(new MapleJoinMultiplayerScreen(host))));
            if (addHover) {
                MapleTooltip.draw(g, font, "No saved servers yet — click to open Multiplayer", mx, my, screenW, screenH, t);
            }
            return;
        }

        if (selectedIndex >= 0 && selectedIndex < tiles.size()) {
            MapleServerTile tile = tiles.get(selectedIndex);
            MapleServerTile.EntryData e = tile.entry();
            MenuLayout.Rect tileRect = layout.partnerTiles[selectedIndex];
            MenuLayout.Rect pop = MenuLayout.serverPopup(s, tileRect, 178, 86, screenW, screenH);
            popupRect = pop;
            MaplePanel.popup(g, pop.x(), pop.y(), pop.w(), pop.h(), 9, t);

            int pad = 9;
            int px = pop.x() + pad;
            int py = pop.y() + pad;
            ServerStatus.State st = ServerStatus.state(e.name(), e.address());
            int online = ServerStatus.online(e.name(), e.address());
            int max = ServerStatus.max(e.name(), e.address());
            long ping = ServerStatus.ping(e.name(), e.address());
            int dot = st == ServerStatus.State.ONLINE ? t.statusOnline : st == ServerStatus.State.CHECKING ? t.warning : t.statusOffline;

            Gfx.fillRound(g, px, py + 2, 6, 6, 3, dot);
            MapleUi.headingText(g, font, MapleUi.fit(font, e.name(), pop.w() - 32, MapleUi::heading), px + 10, py, t.text);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, e.address(), pop.w() - pad * 2), px, py + 13, t.muted, false);

            String statusText = switch (st) {
                case ONLINE -> (online >= 0 ? online + " / " + max + " online" : "Online") + (ping > 0 ? " · " + ping + " ms" : "");
                case CHECKING -> "Checking server status…";
                case OFFLINE -> "Offline or unreachable";
            };
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, statusText, pop.w() - pad * 2), px, py + 25,
                st == ServerStatus.State.ONLINE ? t.statusOnline : t.muted, false);

            if (!e.tagline().isEmpty()) {
                MapleUi.smallText(g, font, MapleUi.fitSmall(font, e.tagline(), pop.w() - pad * 2), px, py + 37, t.muted, false);
            }

            int btnY = pop.bottom() - pad - 18;
            int joinW = (pop.w() - pad * 2 - 6) * 58 / 100;
            int copyW = pop.w() - pad * 2 - 6 - joinW;
            boolean overJoin = mx >= px && mx < px + joinW && my >= btnY && my < btnY + 18;
            boolean overCopy = mx >= px + joinW + 6 && mx < px + joinW + 6 + copyW && my >= btnY && my < btnY + 18;
            Gfx.fillRound(g, px, btnY, joinW, 18, 5, overJoin ? t.accentLight : t.accent);
            MapleUi.centeredSmall(g, font, "Join Server", px + joinW / 2, btnY + 5, t.onAccent);
            Gfx.fillRound(g, px + joinW + 6, btnY, copyW, 18, 5, overCopy ? t.cardHover : t.cardFill);
            Gfx.strokeRound(g, px + joinW + 6, btnY, copyW, 18, 5, 0.5f, overCopy ? t.accentLight : t.border);
            MapleUi.centeredSmall(g, font, "Copy IP", px + joinW + 6 + copyW / 2, btnY + 5, t.text);

            hits.add(new Hit(px, btnY, joinW, 18, () -> connect(e)));
            hits.add(new Hit(px + joinW + 6, btnY, copyW, 18, () -> Minecraft.getInstance().keyboardHandler.setClipboard(e.address())));
        }
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        for (Hit h : hits) {
            if (h.contains(mx, my)) {
                h.action().run();
                return true;
            }
        }
        boolean overTile = false;
        for (MapleServerTile tile : tiles) {
            if (tile.isMouseOver(mx, my)) {
                overTile = true;
                break;
            }
        }
        if (!overTile && popupRect != null && !popupRect.contains(mx, my)) {
            selectedIndex = -1;
            syncSelection();
        }
        return false;
    }

    public boolean dismissPopup() {
        if (selectedIndex >= 0) {
            selectedIndex = -1;
            syncSelection();
            return true;
        }
        return false;
    }

    private void connect(MapleServerTile.EntryData e) {
        Minecraft mc = Minecraft.getInstance();
        ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(e.address()),
            ServerStatus.data(e.name(), e.address()), false, null);
    }
}
