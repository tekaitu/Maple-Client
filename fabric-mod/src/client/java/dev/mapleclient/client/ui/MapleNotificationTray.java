package dev.mapleclient.client.ui;

import dev.mapleclient.client.SocialScreen;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.bridge.MapleSocialClient.ConversationItem;
import dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestItem;
import dev.mapleclient.client.render.McCanvas;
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
 * {@link MapleSocialClient}. Dismisses cleanly on click outside or Escape, and shows an honest empty state when caught up.
 */
public final class MapleNotificationTray {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private boolean open;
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
        int w = Math.min(256, Math.max(180, screenW - 24));
        int h = Math.min(220, Math.max(110, screenH - 40));
        this.bounds = SocialLayout.clampedPopover(anchorX - w, anchorY, w, h, screenW, screenH);
        this.open = true;
    }

    public void render(GuiGraphics g, Font font, int mx, int my, MapleTheme t) {
        if (!open || bounds == null) return;
        hits.clear();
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

        if (!MapleSocialClient.isSignedIn()) {
            MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.notifications.signInPrompt"), bounds.x() + bounds.w() / 2, y + 26, t.muted);
            return;
        }

        List<FriendRequestItem> incoming = MapleSocialClient.requests().incoming();
        List<ConversationItem> unreadConvs = new ArrayList<>();
        for (ConversationItem c : MapleSocialClient.conversations()) {
            if (c.unreadCount() > 0) unreadConvs.add(c);
        }

        if (incoming.isEmpty() && unreadConvs.isEmpty()) {
            MapleUi.centered(g, font, MapleLanguage.tr("social.notifications.allCaughtUp"), bounds.x() + bounds.w() / 2, y + 24, t.text);
            MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.notifications.nonePending"), bounds.x() + bounds.w() / 2, y + 39, t.muted);
            return;
        }

        McCanvas.of(g).pushClip(bounds.x() + 4, y, bounds.w() - 8, bounds.bottom() - y - 8);
        for (FriendRequestItem req : incoming) {
            if (y + 34 > bounds.bottom() - 6) break;
            String who = req.player() != null && req.player().username() != null ? req.player().username() : "Player";
            MaplePanel.card(g, x, y, w, 32, 6, t.cardFill, t.border, accentInk);
            MapleUi.text(g, font, MapleUi.fitBody(font, who, Math.max(40, w - 92)), x + 8, y + 5, t.text, false);
            MapleUi.smallText(g, font, "Friend request", x + 8, y + 18, t.muted, false);

            int accX = x + w - 78;
            int decX = x + w - 36;
            boolean overAcc = mx >= accX && mx < accX + 38 && my >= y + 7 && my < y + 25;
            boolean overDec = mx >= decX && mx < decX + 32 && my >= y + 7 && my < y + 25;
            Gfx.fillRound(g, accX, y + 7, 38, 18, 4, overAcc ? t.accentLight : t.accent);
            MapleUi.centeredSmall(g, font, "Accept", accX + 19, y + 12, t.onAccent);
            Gfx.fillRound(g, decX, y + 7, 32, 18, 4, overDec ? t.surfaceHover : t.surface);
            MapleUi.centeredSmall(g, font, "Skip", decX + 16, y + 12, t.muted);
            hits.add(new Hit(accX, y + 7, 38, 18, () -> MapleSocialClient.acceptFriendRequestAsync(req.id())));
            hits.add(new Hit(decX, y + 7, 32, 18, () -> MapleSocialClient.rejectFriendRequestAsync(req.id())));
            y += 36;
        }

        for (ConversationItem conv : unreadConvs) {
            if (y + 34 > bounds.bottom() - 6) break;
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
        McCanvas.of(g).popClip();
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
