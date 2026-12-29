package dev.mapleclient.client.ui;

import dev.mapleclient.client.PlatformOpen;
import dev.mapleclient.client.SocialScreen;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.bridge.MapleSocialClient.ConversationItem;
import dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestItem;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.MapleDashboard;
import dev.mapleclient.core.i18n.MapleLanguage;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Anchored Notification Drawer displaying real incoming friend requests and unread DM alerts from
 * {@link MapleSocialClient}, and below them the newest announcements from Maple's website. Dismisses cleanly on click outside or Escape, and shows an honest empty state when caught up.
 */
public final class MapleNotificationTray {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int TOP = 32, ROW = 36, MORE = 18, EMPTY = 62, NEWS = 3;

    private boolean open;
    private int anchorX, anchorY, screenW, screenH;
    private MenuLayout.Rect bounds;
    private final List<Hit> hits = new ArrayList<>();
    private final Consumer<String> onOpenConversation;

    public MapleNotificationTray(Consumer<String> onOpenConversation) {
        this.onOpenConversation = onOpenConversation;
    }

    public boolean isOpen() { return open; }
    public void close() { open = false; hits.clear(); }
    public void toggle(int anchorX, int anchorY, int screenW, int screenH) {
        if (open) close();
        else open(anchorX, anchorY, screenW, screenH);
    }

    public void open(int anchorX, int anchorY, int screenW, int screenH) {
        this.anchorX = anchorX; this.anchorY = anchorY; this.screenW = screenW; this.screenH = screenH;
        this.bounds = null;
        this.open = true;
    }

    /** How many of {@code count} rows fit in {@code room}, when a line about the others is needed as soon as one does not. */
    static int visibleRows(int count, int room) { return count * ROW <= room ? count : Math.max(1, (room - MORE) / ROW); }

    public void render(GuiGraphics g, Font font, int mx, int my, MapleTheme t) {
        if (!open) return;
        hits.clear();
        List<FriendRequestItem> incoming = MapleSocialClient.isSignedIn() ? MapleSocialClient.requests().incoming() : List.of();
        List<ConversationItem> unreadConvs = new ArrayList<>();
        if (MapleSocialClient.isSignedIn()) for (ConversationItem c : MapleSocialClient.conversations()) if (c.unreadCount() > 0) unreadConvs.add(c);
        List<DashboardConfig.News> news = MapleDashboard.get().news();
        news = news.subList(0, Math.min(NEWS, news.size()));
        int count = incoming.size() + unreadConvs.size() + news.size();
        int shown = visibleRows(count, Math.min(220, screenH - anchorY - 6) - TOP - 6), left = shown;
        bounds = SocialLayout.clampedPopover(anchorX - Math.min(256, screenW - 24), anchorY, Math.min(256, screenW - 24),
            TOP + (count == 0 ? EMPTY : shown * ROW + (shown < count ? MORE : 0) + 6), screenW, screenH);
        MaplePanel.popup(g, bounds.x(), bounds.y(), bounds.w(), bounds.h(), 10, t);
        int x = bounds.x() + 10;
        int w = bounds.w() - 20;
        int y = bounds.y() + 8;
        int accentInk = t.light ? t.accent : t.accentLight;

        Glyphs.draw(g, Icons.BELL, x, y + 1, 12, accentInk);
        MapleUi.headingText(g, font, MapleLanguage.tr("social.notifications.title"), x + 17, y + 1, t.text);
        int total = MapleNotificationIndicator.totalAlertCount();
        if (total > 0) {
            MapleBadgePill.drawTag(g, font, MapleLanguage.fmt("social.notifications.newBadge", total), t.accent, bounds.right() - 62, y, 13, 52);
        }
        MaplePanel.divider(g, bounds.x() + 8, y + 18, bounds.w() - 16, t);
        y += 24;

        if (count == 0 && !MapleSocialClient.isSignedIn()) {
            MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.notifications.signInPrompt"), bounds.x() + bounds.w() / 2, y + 26, t.muted);
            return;
        }

        if (count == 0) {
            MapleUi.centered(g, font, MapleLanguage.tr("social.notifications.allCaughtUp"), bounds.x() + bounds.w() / 2, y + 24, t.text);
            MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.notifications.nonePending"), bounds.x() + bounds.w() / 2, y + 39, t.muted);
            return;
        }

        for (FriendRequestItem req : incoming) {
            if (left-- <= 0) break;
            String who = req.player() != null && req.player().username() != null ? req.player().username() : "Player";
            MaplePanel.card(g, x, y, w, 32, 6, t.cardFill, t.border, accentInk);
            MapleUi.text(g, font, MapleUi.fitBody(font, who, Math.max(40, w - 92)), x + 8, y + 5, t.text, false);
            MapleUi.smallText(g, font, "Friend request", x + 8, y + 18, t.muted, false);

            int accX = x + w - 78;
            int decX = x + w - 36;
            boolean overAcc = mx >= accX && mx < accX + 38 && my >= y + 7 && my < y + 25;
            boolean overDec = mx >= decX && mx < decX + 32 && my >= y + 7 && my < y + 25;
            Gfx.fillRound(g, accX, y + 7, 38, 18, 4, overAcc ? t.accentLight : t.accent);
            MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.accept"), accX + 19, y + 12, t.onAccent);
            Gfx.fillRound(g, decX, y + 7, 32, 18, 4, overDec ? t.surfaceHover : t.surface);
            MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.decline"), decX + 16, y + 12, t.muted);
            hits.add(new Hit(accX, y + 7, 38, 18, () -> MapleSocialClient.acceptFriendRequestAsync(req.id())));
            hits.add(new Hit(decX, y + 7, 32, 18, () -> MapleSocialClient.rejectFriendRequestAsync(req.id())));
            y += 36;
        }

        for (ConversationItem conv : unreadConvs) {
            if (left-- <= 0) break;
            String who = conv.peer() != null && conv.peer().username() != null ? conv.peer().username() : "Direct Message";
            boolean hovered = mx >= x && mx < x + w && my >= y && my < y + 32;
            MaplePanel.card(g, x, y, w, 32, 6, hovered ? t.cardHover : t.cardFill, hovered ? accentInk : t.border, 0xFFEF4444);
            MapleUi.text(g, font, MapleUi.fitBody(font, who, Math.max(40, w - 36)), x + 8, y + 5, t.text, false);
            String preview = conv.lastMessagePreview() != null && !conv.lastMessagePreview().isBlank() ? conv.lastMessagePreview() : "Unread message";
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, preview, Math.max(40, w - 36)), x + 8, y + 18, t.muted, false);
            MapleBadgePill.drawUnreadCount(g, font, conv.unreadCount(), x + w - 14, y + 9, t);
            String convId = conv.id();
            hits.add(new Hit(x, y, w, 32, () -> {
                close();
                if (onOpenConversation != null) onOpenConversation.accept(convId);
                else {
                    Minecraft mc = Minecraft.getInstance();
                    Screen cur = mc.screen;
                    mc.setScreen(new SocialScreen(cur).withConversation(convId));
                }
            }));
            y += 36;
        }
        for (DashboardConfig.News item : news) {
            if (left-- <= 0) break;
            boolean linked = !item.url().isEmpty(), hovered = linked && mx >= x && mx < x + w && my >= y && my < y + 32;
            MaplePanel.card(g, x, y, w, 32, 6, hovered ? t.cardHover : t.cardFill, hovered ? accentInk : t.border, accentInk);
            MapleUi.text(g, font, MapleUi.fitBody(font, item.title(), w - 16), x + 8, y + 5, t.text, false);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, item.body(), w - 16), x + 8, y + 18, t.muted, false);
            if (linked) hits.add(new Hit(x, y, w, 32, () -> {
                close();
                PlatformOpen.link(Minecraft.getInstance().screen, item.url());
            }));
            y += 36;
        }
        if (shown < count) {
            boolean hovered = mx >= x && mx < x + w && my >= y && my < y + MORE - 2;
            MapleUi.centeredSmall(g, font, MapleLanguage.fmt("social.notifications.more", count - shown), x + w / 2, y + 4, hovered ? accentInk : t.muted);
            hits.add(new Hit(x, y, w, MORE - 2, () -> {
                close();
                Minecraft mc = Minecraft.getInstance();
                mc.setScreen(new SocialScreen(mc.screen));
            }));
        }
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!open || bounds == null) return false;
        if (button == 0) {
            for (Hit hit : hits) {
                if (hit.contains(mx, my)) {
                    hit.action().run();
                    return true;
                }
            }
        }
        if (!bounds.contains(mx, my)) {
            close();
            return false;
        }
        return true;
    }
}
