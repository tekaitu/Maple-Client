package dev.mapleclient.core.layout;

/**
 * Geometry of the friends page (pure Java 8): friends on the left and the open chat on the right, or one of them where there is
 * no room for both.
 */
public final class SocialLayout {
    public static final int SECTIONS = 6;

    /** Friends and the open chat side by side. Otherwise one of them fills the page. */
    public final boolean split;
    /** The sections are icons beside the search field, because words would not fit or would leave no room for the list. */
    public final boolean iconTabs;
    /** Rows of the section tabs: two beside a chat, so that every word fits. */
    public final int tabRows;
    public final MenuLayout.Rect stage;
    public final MenuLayout.Rect friendsPanel;
    public final MenuLayout.Rect selfCard;
    public final MenuLayout.Rect searchBar;
    public final MenuLayout.Rect sectionTabs;
    public final MenuLayout.Rect friendsList;
    public final MenuLayout.Rect chatWindow;
    public final MenuLayout.Rect chatHeader;
    public final MenuLayout.Rect recentStrip;
    public final MenuLayout.Rect chatFeed;
    public final MenuLayout.Rect chatComposer;
    public final MenuLayout.Rect sendBtn;

    /** Lays the page out in the area below the top bar. */
    public SocialLayout(int x, int y, int w, int h, boolean loadOlder) {
        stage = new MenuLayout.Rect(x, y, w, h);
        split = w >= 440 && h >= 150;
        int friendsW = split ? Math.max(180, Math.min(224, Math.round(w * 0.32f))) : w;
        friendsPanel = new MenuLayout.Rect(x, y, friendsW, h);
        chatWindow = split ? new MenuLayout.Rect(x + friendsW + 8, y, w - friendsW - 8, h) : friendsPanel;

        int pad = 8, lx = x + pad, lw = friendsW - pad * 2;
        iconTabs = !split && (lw < 380 || h < 190);
        tabRows = split ? 2 : 1;
        selfCard = new MenuLayout.Rect(lx, y + pad, lw, 30);
        int searchY = selfCard.bottom() + 6, tabsW = SECTIONS * 22 - 2;
        searchBar = new MenuLayout.Rect(lx, searchY, iconTabs ? lw - tabsW - 6 : lw, 20);
        sectionTabs = iconTabs ? new MenuLayout.Rect(searchBar.right() + 6, searchY, tabsW, 20)
            : new MenuLayout.Rect(lx, searchBar.bottom() + 6, lw, tabRows * 18 + (tabRows - 1) * 3);
        int listY = sectionTabs.bottom() + 6;
        friendsList = new MenuLayout.Rect(lx, listY, lw, Math.max(24, y + h - pad - listY));

        int cx = chatWindow.x() + pad, cw = chatWindow.w() - pad * 2;
        chatHeader = new MenuLayout.Rect(cx, y + pad, cw, 28);
        // Beside the chat, the list of friends already offers the other chats.
        recentStrip = new MenuLayout.Rect(cx, chatHeader.bottom() + (split ? 2 : 4), cw, split || h < 150 ? 0 : 22);
        int feedTop = Math.max(chatHeader.bottom() + 4, recentStrip.bottom() + (recentStrip.h() > 0 ? 4 : 0)) + (loadOlder ? 18 : 0);
        int composerH = 22, sendW = 52, composerY = y + h - pad - composerH;
        chatFeed = new MenuLayout.Rect(cx, feedTop, cw, Math.max(24, composerY - 6 - feedTop));
        chatComposer = new MenuLayout.Rect(cx, composerY, cw - sendW - 6, composerH);
        sendBtn = new MenuLayout.Rect(cx + cw - sendW, composerY, sendW, composerH);
    }

    /** The place of one section tab. */
    public MenuLayout.Rect tab(int index) {
        int columns = SECTIONS / tabRows, gap = iconTabs ? 2 : 3;
        int w = (sectionTabs.w() - gap * (columns - 1)) / columns, h = iconTabs ? 20 : 18;
        int column = index % columns, tx = sectionTabs.x() + column * (w + gap);
        return new MenuLayout.Rect(tx, sectionTabs.y() + index / columns * (h + 3), column == columns - 1 ? sectionTabs.right() - tx : w, h);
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
