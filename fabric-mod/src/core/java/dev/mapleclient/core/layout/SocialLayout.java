package dev.mapleclient.core.layout;

/**
 * Geometry for the Feather-inspired Social &amp; Conversations interface (Pure Java 8).
 * Desktop split docks Friends &amp; Identity cleanly on the right edge and places the floating
 * Conversations + Active Thread window in the center-left stage.
 */
public final class SocialLayout {
    public final boolean split;
    public final MenuLayout.Rect stage;
    public final MenuLayout.Rect friendsPanel;
    public final MenuLayout.Rect selfCard;
    public final MenuLayout.Rect statusToggle;
    public final MenuLayout.Rect searchBar;
    public final MenuLayout.Rect sectionTabs;
    public final MenuLayout.Rect friendsList;
    public final MenuLayout.Rect chatWindow;
    public final MenuLayout.Rect convsRail;
    public final MenuLayout.Rect chatHeader;
    public final MenuLayout.Rect recentStrip;
    public final MenuLayout.Rect chatFeed;
    public final MenuLayout.Rect chatComposer;
    public final MenuLayout.Rect sendBtn;
    public final MenuLayout.Rect notificationsDrawer;

    public SocialLayout(int width, int height, int headerReserve, boolean hasMessagesLoadOlder) {
        int margin = (width < 360 || height < 210) ? 8 : 12;
        int top = Math.max(margin, headerReserve + 6);
        int stageW = Math.max(180, Math.min(width - margin * 2, 780));
        int stageX = (width - stageW) / 2;
        int stageH = Math.max(120, height - top - margin);
        stage = new MenuLayout.Rect(stageX, top, stageW, stageH);

        split = stageW >= 440 && stageH >= 150;
        int gap = split ? 10 : 0;

        if (split) {
            int rightW = Math.max(192, Math.min(252, Math.round(stageW * 0.32f)));
            int chatW = stageW - rightW - gap;
            chatWindow = new MenuLayout.Rect(stageX, top, chatW, stageH);
            friendsPanel = new MenuLayout.Rect(stageX + chatW + gap, top, rightW, stageH);
        } else {
            chatWindow = new MenuLayout.Rect(stageX, top, stageW, stageH);
            friendsPanel = new MenuLayout.Rect(stageX, top, stageW, stageH);
        }

        // Right-docked Friends & Identity panel internals
        int lp = 8;
        int lx = friendsPanel.x() + lp;
        int lw = friendsPanel.w() - lp * 2;
        int ly = friendsPanel.y() + lp;

        selfCard = new MenuLayout.Rect(lx, ly, lw, 30);
        int statusW = Math.min(64, Math.max(46, lw / 4));
        statusToggle = new MenuLayout.Rect(lx + lw - statusW - 4, ly + 6, statusW, 18);

        int searchY = selfCard.bottom() + 6;
        searchBar = new MenuLayout.Rect(lx, searchY, lw, 20);

        int tabsY = searchBar.bottom() + 6;
        sectionTabs = new MenuLayout.Rect(lx, tabsY, lw, 18);

        int listY = sectionTabs.bottom() + 6;
        int listH = Math.max(24, friendsPanel.bottom() - lp - listY);
        friendsList = new MenuLayout.Rect(lx, listY, lw, listH);

        // Center/left floating Conversations window internals (thread rail on left when roomy)
        int rp = 8;
        int innerX = chatWindow.x() + rp;
        int innerW = chatWindow.w() - rp * 2;
        int ry = chatWindow.y() + rp;
        int innerH = chatWindow.h() - rp * 2;

        boolean hasThreadRail = chatWindow.w() >= 340;
        int railW = hasThreadRail ? Math.min(136, Math.max(108, Math.round(innerW * 0.32f))) : 0;
        int railGap = hasThreadRail ? 8 : 0;
        convsRail = new MenuLayout.Rect(innerX, ry, railW, innerH);

        int rx = innerX + railW + railGap;
        int rw = Math.max(80, innerW - railW - railGap);

        chatHeader = new MenuLayout.Rect(rx, ry, rw, 28);
        recentStrip = hasThreadRail
            ? new MenuLayout.Rect(rx, chatHeader.bottom() + 2, rw, 0)
            : new MenuLayout.Rect(rx, chatHeader.bottom() + 4, rw, 22);

        int stripSpace = hasThreadRail ? 4 : recentStrip.h() + 4;
        int feedTop = chatHeader.bottom() + stripSpace + (hasMessagesLoadOlder ? 18 : 0);
        int compH = 22;
        int sendW = 52;
        int feedH = Math.max(24, chatWindow.bottom() - rp - compH - 6 - feedTop);
        chatFeed = new MenuLayout.Rect(rx, feedTop, rw, feedH);

        int compY = chatWindow.bottom() - rp - compH;
        int inputW = Math.max(48, rw - sendW - 6);
        chatComposer = new MenuLayout.Rect(rx, compY, inputW, compH);
        sendBtn = new MenuLayout.Rect(rx + rw - sendW, compY, sendW, compH);

        int drawerW = Math.min(260, Math.max(180, stageW - 16));
        int drawerH = Math.min(200, Math.max(100, height - top - 12));
        notificationsDrawer = new MenuLayout.Rect(
            Math.max(6, Math.min(width - drawerW - 6, friendsPanel.right() - drawerW)),
            Math.max(6, top + 4),
            drawerW,
            drawerH
        );
    }

    /** Clamps any floating popover/context menu strictly inside the active viewport. */
    public static MenuLayout.Rect clampedPopover(int anchorX, int anchorY, int w, int h, int screenW, int screenH) {
        int clampedW = Math.min(w, Math.max(80, screenW - 12));
        int clampedH = Math.min(h, Math.max(40, screenH - 12));
        int x = Math.max(6, Math.min(screenW - clampedW - 6, anchorX));
        int y = Math.max(6, Math.min(screenH - clampedH - 6, anchorY));
        return new MenuLayout.Rect(x, y, clampedW, clampedH);
    }
}
