package dev.mapleclient.client;

import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.bridge.MapleSocialClient.BlockItem;
import dev.mapleclient.client.bridge.MapleSocialClient.ConversationItem;
import dev.mapleclient.client.bridge.MapleSocialClient.DmMessageItem;
import dev.mapleclient.client.bridge.MapleSocialClient.FriendItem;
import dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestItem;
import dev.mapleclient.client.bridge.MapleSocialClient.MessagesPage;
import dev.mapleclient.client.bridge.MapleSocialClient.PlayerCard;
import dev.mapleclient.client.bridge.MapleSocialClient.Presence;
import dev.mapleclient.client.bridge.MapleSocialClient.PrivacySettings;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Look;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.TopNavBar;
import dev.mapleclient.core.social.FriendEntry;
import dev.mapleclient.core.social.SocialData;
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
 * Interactive Friends, Presence, 1-to-1 Private DMs, Privacy &amp; Reporting screen.
 * Driven exclusively by {@link MapleSocialClient} over the authenticated Maple Launcher bridge
 * ({@code /v1/social/*}). Never invents offline mock data and fails closed on sign-out.
 */
public final class SocialScreen extends MapleScreen {
    private enum SubTab { FRIENDS, CHATS, REQUESTS, FIND, BLOCKED, PRIVACY }

    private static final String[] REPORT_CATEGORIES = {
        "spam", "harassment", "impersonation", "scam", "inappropriate_content", "other"
    };

    private static final class HitAction {
        final int x, y, w, h;
        final Runnable action;
        HitAction(int x, int y, int w, int h, Runnable action) {
            this.x = x; this.y = y; this.w = w; this.h = h; this.action = action;
        }
        boolean hit(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private SubTab activeSubTab = SubTab.FRIENDS;
    private String selectedConversationId = null;
    private String searchQueryDraft = "";
    private String chatDraft = "";
    private String reportReasonDraft = "";
    private int reportCategoryIndex = 0;
    private boolean reportMode = false;
    private boolean busyAction = false;
    private boolean searching = false;
    private List<PlayerCard> searchResults = List.of();
    private String statusBanner = null;
    private boolean statusIsError = false;

    private EditBox searchBox;
    private EditBox chatBox;
    private EditBox reportReasonBox;

    private int px, py, pw, ph;
    private int leftX, leftY, leftW, leftH;
    private int rightX, rightY, rightW, rightH;
    private int chatFeedY, chatFeedH;
    private boolean splitView;
    private float listScroll = 0f;
    private float chatScrollBottomOffset = 0f;

    private long observedVersion = -1L;
    private long lastRenderedVersion = -1L;
    private boolean pendingRebuild = false;
    private final List<HitAction> hitActions = new ArrayList<>();

    private final Runnable changeListener = () -> pendingRebuild = true;

    public SocialScreen(Screen parent) {
        super(Component.literal("Maple Social"), parent);
    }

    @Override
    protected void init() {
        int m = compact() ? 8 : 12;
        pw = Math.min(width - m * 2, 740);
        px = (width - pw) / 2;
        py = TopNavBar.reserve(height) + m;
        ph = height - py - m;
        TopNavBar.attach(this, TopNavBar.Tab.SOCIAL, parent, this::addRenderableWidget);

        MapleSocialClient.addChangeListener(changeListener);
        observedVersion = MapleSocialClient.dataVersion();
        lastRenderedVersion = observedVersion;
        pendingRebuild = false;

        int pad = compact() ? 8 : 14;
        int x = px + pad;
        int w = pw - pad * 2;
        int y = py + pad;

        if (!MapleSocialClient.isSignedIn()) {
            MapleSocialClient.setSocialScreenState(true, null);
            return;
        }

        // Top controls: Online/Away toggle + Refresh
        boolean isAway = "away".equalsIgnoreCase(MapleSocialClient.selfStatus());
        int rightCtrlX = x + w;
        addRenderableWidget(MapleButton.of(
            rightCtrlX - 56, y - 2, 56, 18,
            Component.literal("Refresh"),
            b -> triggerRefresh()
        ));
        addRenderableWidget(MapleButton.of(
            rightCtrlX - 56 - 76 - 4, y - 2, 76, 18,
            Component.literal(isAway ? "Away" : "Online"),
            b -> MapleSocialClient.setSelfStatusAsync(isAway ? "online" : "away")
        ));

        // Sub-tabs row
        y += 22;
        int reqCount = MapleSocialClient.requests().incoming().size();
        int unreadTotal = MapleSocialClient.totalUnreadMessages();
        int friendCount = MapleSocialClient.friends().size();
        int blockCount = MapleSocialClient.blocks().size();
        String[] tabLabels = {
            "Friends (" + friendCount + ")",
            unreadTotal > 0 ? "Chats (" + unreadTotal + ")" : "Chats",
            reqCount > 0 ? "Requests (" + reqCount + ")" : "Requests",
            "Find",
            blockCount > 0 ? "Blocked (" + blockCount + ")" : "Blocked",
            "Privacy"
        };
        SubTab[] tabVals = SubTab.values();
        int gap = 4;
        int tx = x;
        for (int i = 0; i < tabLabels.length; i++) {
            int tw = Math.min(108, Math.max(40, MapleUi.bodyWidth(font, tabLabels[i]) + 16));
            if (tx + tw > x + w) break;
            SubTab target = tabVals[i];
            MapleButton subBtn = MapleButton.tab(
                tx, y, tw, 18,
                Component.literal(tabLabels[i]), -1, activeSubTab == target,
                b -> {
                    activeSubTab = target;
                    listScroll = 0f;
                    if (target == SubTab.FIND && !splitView) {
                        selectedConversationId = null;
                    }
                    rebuildWidgetsSafe();
                }
            );
            if (target == SubTab.CHATS && unreadTotal > 0) subBtn.withAlertDot(true);
            if (target == SubTab.REQUESTS && reqCount > 0) subBtn.withAlertDot(true);
            addRenderableWidget(subBtn);
            tx += tw + gap;
        }

        int bodyY = y + 24;
        int bodyH = Math.max(60, py + ph - pad - bodyY);
        splitView = w >= 430;

        if (splitView) {
            leftW = Math.max(175, Math.min(270, (int) (w * 0.41f)));
            leftX = x; leftY = bodyY; leftH = bodyH;
            rightX = leftX + leftW + 10;
            rightW = w - leftW - 10;
            rightY = bodyY; rightH = bodyH;
        } else {
            leftX = x; leftY = bodyY; leftW = w; leftH = bodyH;
            rightX = x; rightY = bodyY; rightW = w; rightH = bodyH;
        }

        // Default to open most recent conversation if none picked yet in split view
        if (selectedConversationId == null && splitView && !MapleSocialClient.conversations().isEmpty()) {
            selectedConversationId = MapleSocialClient.conversations().get(0).id();
            MapleSocialClient.loadMessagesAsync(selectedConversationId, null, null, 50);
        }

        boolean showLeft = splitView || selectedConversationId == null;
        boolean showRight = splitView || selectedConversationId != null;
        MapleSocialClient.setSocialScreenState(true, showRight ? selectedConversationId : null);

        searchBox = null;
        chatBox = null;
        reportReasonBox = null;

        if (showLeft && activeSubTab == SubTab.FIND) {
            int btnW = 54;
            int boxW = Math.max(60, leftW - btnW - 10);
            searchBox = new EditBox(font, leftX + 6, leftY + 9, boxW, 12, Component.literal("Search Maple players"));
            searchBox.setBordered(false);
            searchBox.setTextShadow(false);
            searchBox.setMaxLength(36);
            searchBox.setHint(MapleUi.small("Username or UUID (2+ chars)"));
            searchBox.setValue(searchQueryDraft);
            searchBox.setResponder(val -> searchQueryDraft = val);
            addRenderableWidget(searchBox);
            addRenderableWidget(MapleButton.primary(
                leftX + leftW - btnW - 4, leftY + 4, btnW, 20,
                Component.literal(searching ? "..." : "Find"),
                b -> triggerSearch()
            ));
        }

        if (showRight && selectedConversationId != null) {
            ConversationItem conv = findConversation(selectedConversationId);
            if (!splitView) {
                addRenderableWidget(MapleButton.of(
                    rightX + 4, rightY + 4, 46, 18,
                    Component.literal("Back"),
                    b -> {
                        selectedConversationId = null;
                        reportMode = false;
                        rebuildWidgetsSafe();
                    }
                ));
            }
            if (conv != null) {
                int actionRight = rightX + rightW - 4;
                MapleButton reportBtn = MapleButton.of(
                    actionRight - 50, rightY + 4, 50, 18,
                    Component.literal(reportMode ? "Close" : "Report"),
                    b -> {
                        reportMode = !reportMode;
                        rebuildWidgetsSafe();
                    }
                );
                addRenderableWidget(reportBtn);
                addRenderableWidget(MapleButton.of(
                    actionRight - 50 - 48 - 4, rightY + 4, 48, 18,
                    Component.literal("Block"),
                    b -> triggerBlock(conv.peerUuid(), conv.peer() != null ? conv.peer().username() : null)
                ));
            }

            if (reportMode && conv != null) {
                int formY = rightY + 34;
                addRenderableWidget(MapleButton.of(
                    rightX + 8, formY + 18, Math.min(180, rightW - 16), 20,
                    Component.literal("Category: " + REPORT_CATEGORIES[reportCategoryIndex]),
                    b -> {
                        reportCategoryIndex = (reportCategoryIndex + 1) % REPORT_CATEGORIES.length;
                        rebuildWidgetsSafe();
                    }
                ));
                reportReasonBox = new EditBox(font, rightX + 12, formY + 58, Math.max(80, rightW - 24), 12, Component.literal("Report reason"));
                reportReasonBox.setBordered(false);
                reportReasonBox.setTextShadow(false);
                reportReasonBox.setMaxLength(1000);
                reportReasonBox.setHint(MapleUi.small("Describe the issue (4-1000 chars)"));
                reportReasonBox.setValue(reportReasonDraft);
                reportReasonBox.setResponder(v -> reportReasonDraft = v);
                addRenderableWidget(reportReasonBox);

                addRenderableWidget(MapleButton.primary(
                    rightX + 8, formY + 86, 92, 20,
                    Component.literal("Submit Report"),
                    b -> triggerSubmitReport(conv)
                ));
                addRenderableWidget(MapleButton.of(
                    rightX + 106, formY + 86, 68, 20,
                    Component.literal("Cancel"),
                    b -> {
                        reportMode = false;
                        rebuildWidgetsSafe();
                    }
                ));
            } else {
                MessagesPage page = MapleSocialClient.messagesFor(selectedConversationId);
                int topOffset = 28;
                if (page != null && page.hasMore() && page.prevCursor() != null) {
                    addRenderableWidget(MapleButton.of(
                        rightX + 8, rightY + 28, rightW - 16, 16,
                        Component.literal("Load older messages"),
                        b -> MapleSocialClient.loadMessagesAsync(selectedConversationId, page.prevCursor(), null, 50)
                    ));
                    topOffset = 48;
                }
                chatFeedY = rightY + topOffset;
                int composerH = 26;
                chatFeedH = Math.max(36, rightH - topOffset - composerH - 10);

                boolean canSend = conv == null || conv.canSendDirectMessage();
                int sendW = 54;
                int inputW = Math.max(60, rightW - sendW - 16);
                chatBox = new EditBox(font, rightX + 10, rightY + rightH - composerH + 5, inputW, 12, Component.literal("Write a private message"));
                chatBox.setBordered(false);
                chatBox.setTextShadow(false);
                chatBox.setMaxLength(MapleSocialClient.MAX_DM_BODY_LENGTH);
                chatBox.setHint(MapleUi.small(canSend ? "Message (1-1000 chars)..." : "Messaging unavailable"));
                chatBox.setEditable(canSend);
                chatBox.setValue(chatDraft);
                chatBox.setResponder(v -> chatDraft = v);
                addRenderableWidget(chatBox);

                MapleButton sendBtn = MapleButton.primary(
                    rightX + rightW - sendW - 6, rightY + rightH - composerH + 1, sendW, 20,
                    Component.literal("Send"),
                    b -> triggerSendDm()
                );
                sendBtn.active = canSend && !busyAction;
                addRenderableWidget(sendBtn);
            }
        }
    }

    private void rebuildWidgetsSafe() {
        boolean chatFocused = chatBox != null && chatBox.isFocused();
        boolean searchFocused = searchBox != null && searchBox.isFocused();
        boolean reportFocused = reportReasonBox != null && reportReasonBox.isFocused();
        rebuildWidgets();
        if (chatFocused && chatBox != null) setFocused(chatBox);
        else if (searchFocused && searchBox != null) setFocused(searchBox);
        else if (reportFocused && reportReasonBox != null) setFocused(reportReasonBox);
    }

    @Override
    public void tick() {
        super.tick();
        long curVer = MapleSocialClient.dataVersion();
        if (pendingRebuild || curVer != observedVersion) {
            pendingRebuild = false;
            observedVersion = curVer;
            boolean typingInChat = chatBox != null && chatBox.isFocused();
            boolean typingInSearch = searchBox != null && searchBox.isFocused();
            boolean typingInReport = reportReasonBox != null && reportReasonBox.isFocused();
            // Do not clobber focused input controls if counts did not require widget restructuring.
            if (!typingInChat && !typingInSearch && !typingInReport && curVer != lastRenderedVersion) {
                lastRenderedVersion = curVer;
                rebuildWidgetsSafe();
            }
        }
    }

    @Override
    public void removed() {
        MapleSocialClient.removeChangeListener(changeListener);
        MapleSocialClient.setSocialScreenState(false, null);
        super.removed();
    }

    @Override
    public void onClose() {
        MapleSocialClient.removeChangeListener(changeListener);
        MapleSocialClient.setSocialScreenState(false, null);
        super.onClose();
    }

    @Override
    protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        hitActions.clear();
        if (searchBox != null) { searchBox.setTextColor(t.text); searchBox.setTextColorUneditable(t.muted); }
        if (chatBox != null) { chatBox.setTextColor(t.text); chatBox.setTextColorUneditable(t.muted); }
        if (reportReasonBox != null) { reportReasonBox.setTextColor(t.text); reportReasonBox.setTextColorUneditable(t.muted); }

        MapleUi.panel(g, px, py, pw, ph, 14, t);
        int pad = compact() ? 8 : 14;
        int x = px + pad;
        int w = pw - pad * 2;
        int y = py + pad;
        McCanvas canvas = McCanvas.of(g);
        int accentInk = t.light ? t.accent : t.accentLight;

        MapleUi.headingText(g, font, "SOCIAL", x, y, accentInk);
        if (!MapleSocialClient.isSignedIn()) {
            canvas.fill(x, y + 14, x + w, y + 15, t.border);
            y += 22;
            drawSignedOutSurface(g, canvas, x, y, w, py + ph - pad - y, t);
            return;
        }

        // Inline banner (error or status)
        String banner = statusBanner != null ? statusBanner : MapleSocialClient.lastErrorBanner();
        boolean errBanner = statusBanner != null ? statusIsError : MapleSocialClient.lastErrorBanner() != null;
        if (banner != null && !banner.isBlank()) {
            int bw = Math.min(w - 140, Math.max(120, MapleUi.smallWidth(font, banner) + 16));
            int bx = x + MapleUi.headingWidth(font, "SOCIAL") + 10;
            if (bx + bw < x + w - 140) {
                int bannerColor = errBanner ? t.danger : t.good;
                Gfx.fillRound(g, bx, y - 1, bw, 15, 4, Gfx.withAlpha(bannerColor, t.light ? 0x22 : 0x36));
                MapleUi.smallText(g, font, MapleUi.fitSmall(font, banner, bw - 10), bx + 5, y + 3, bannerColor, false);
            }
        }

        boolean showLeft = splitView || selectedConversationId == null;
        boolean showRight = splitView || selectedConversationId != null;

        if (showLeft) {
            drawLeftPane(g, canvas, mx, my, t);
        }
        if (showRight) {
            drawRightPane(g, canvas, mx, my, t);
        }
    }

    private void drawSignedOutSurface(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, MapleTheme t) {
        int cardH = Math.min(h, 68);
        Gfx.fillRound(g, x, y, w, cardH, 8, t.surface);
        Gfx.strokeRound(g, x, y, w, cardH, 8, 0.5f, t.border);
        Gfx.fillRound(g, x + 10, y + 12, 8, 8, 4, t.muted);
        MapleUi.text(g, font, "Sign in with Microsoft in Maple Launcher", x + 26, y + 10, t.text, false);
        int ty = y + 26;
        for (String line : MapleUi.wrapSmall(font,
            "Sign in with your Microsoft / Minecraft account in the Maple Launcher to use Friends, live presence, and 1-to-1 private DMs.",
            w - 22, 3)) {
            if (ty + 11 > y + cardH) break;
            MapleUi.smallText(g, font, line, x + 10, ty, t.muted, false);
            ty += 11;
        }
        List<FriendEntry> external = SocialData.friends();
        if (!external.isEmpty()) {
            int ey = y + cardH + 10;
            for (FriendEntry f : external) {
                if (ey + 26 > y + h) break;
                Gfx.fillRound(g, x, ey, w, 24, 6, t.surface);
                int dot = switch (f.presence()) { case ONLINE, IN_GAME -> t.good; case AWAY -> 0xFFE0B000; case OFFLINE -> t.muted; };
                Gfx.fillRound(g, x + 9, ey + 9, 6, 6, 3, dot);
                MapleUi.text(g, font, f.name(), x + 24, ey + 8, t.text, false);
                if (!f.detail().isEmpty()) MapleUi.rightSmall(g, font, f.detail(), x + w - 8, ey + 9, t.muted);
                ey += 28;
            }
        }
    }

    private void drawLeftPane(GuiGraphics g, McCanvas canvas, int mx, int my, MapleTheme t) {
        Gfx.fillRound(g, leftX, leftY, leftW, leftH, 8, t.surface);
        Gfx.strokeRound(g, leftX, leftY, leftW, leftH, 8, 0.5f, t.border);

        int innerX = leftX + 6;
        int innerW = leftW - 12;
        int curY = leftY + 6;

        switch (activeSubTab) {
            case FRIENDS -> drawFriendsList(g, canvas, innerX, curY, innerW, leftH - 12, mx, my, t);
            case CHATS -> drawChatsList(g, canvas, innerX, curY, innerW, leftH - 12, mx, my, t);
            case REQUESTS -> drawRequestsList(g, canvas, innerX, curY, innerW, leftH - 12, mx, my, t);
            case FIND -> drawFindList(g, canvas, innerX, curY, innerW, leftH - 12, mx, my, t);
            case BLOCKED -> drawBlockedList(g, canvas, innerX, curY, innerW, leftH - 12, mx, my, t);
            case PRIVACY -> drawPrivacyPanel(g, innerX, curY, innerW, leftH - 12, mx, my, t);
        }
    }

    private static boolean isOnlinePresence(Presence p) {
        return p != null && !p.hidden() && !"offline".equalsIgnoreCase(p.status());
    }

    private static String displayPlayerName(PlayerCard p) {
        if (p != null && p.username() != null && !p.username().isBlank()) return p.username();
        return "Maple Player";
    }

    private void drawFriendsList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        List<FriendItem> list = MapleSocialClient.friends();
        if (list.isEmpty()) {
            MapleUi.centered(g, font, "No Maple friends yet", x + w / 2, y + h / 2 - 12, t.text);
            MapleUi.centeredSmall(g, font, "Use the Find tab to add players", x + w / 2, y + h / 2 + 2, t.muted);
            return;
        }
        List<FriendItem> online = new ArrayList<>();
        List<FriendItem> offline = new ArrayList<>();
        for (FriendItem f : list) {
            if (isOnlinePresence(f.presence())) online.add(f);
            else offline.add(f);
        }

        int rowH = 34;
        int headerH = 16;
        int totalH = (online.isEmpty() ? 0 : headerH + online.size() * rowH)
            + (offline.isEmpty() ? 0 : headerH + (online.isEmpty() ? 0 : 4) + offline.size() * rowH);
        float maxScroll = Math.max(0, totalH - h);
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));

        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        if (!online.isEmpty()) {
            if (ry + headerH >= y && ry <= y + h) {
                MapleUi.smallText(g, font, "Online Players (" + online.size() + ")", x + 2, ry + 3, t.good, false);
            }
            ry += headerH;
            for (FriendItem f : online) {
                if (ry + rowH >= y && ry <= y + h) drawFriendRow(g, f, x, ry, w, rowH, y, h, mx, my, t);
                ry += rowH;
            }
            if (!offline.isEmpty()) ry += 4;
        }
        if (!offline.isEmpty()) {
            if (ry + headerH >= y && ry <= y + h) {
                MapleUi.smallText(g, font, "Offline Friends (" + offline.size() + ")", x + 2, ry + 3, t.muted, false);
            }
            ry += headerH;
            for (FriendItem f : offline) {
                if (ry + rowH >= y && ry <= y + h) drawFriendRow(g, f, x, ry, w, rowH, y, h, mx, my, t);
                ry += rowH;
            }
        }
        canvas.popClip();
        if (maxScroll > 0) {
            MapleUi.scrollbar(g, x + w - 3, y, h, listScroll / maxScroll, (float) h / totalH, t);
        }
    }

    private void drawFriendRow(GuiGraphics g, FriendItem f, int x, int ry, int w, int rowH, int clipY, int clipH, int mx, int my, MapleTheme t) {
        PlayerCard p = f.player();
        Presence pres = f.presence();
        String name = displayPlayerName(p);
        ConversationItem conv = p != null ? findConversationByPeer(p.minecraftUuid()) : null;
        boolean active = conv != null && conv.id().equals(selectedConversationId);
        boolean hovered = mx >= x && mx < x + w && my >= Math.max(clipY, ry) && my < Math.min(clipY + clipH, ry + rowH - 4);
        int fill = active ? t.cardHover : (hovered ? Gfx.mix(t.cardFill, t.cardHover, 0.5f) : t.cardFill);
        MapleUi.elevatedCard(g, x, ry, w - 4, rowH - 4, 6, fill, active ? t.accent : t.border, active ? t.accent : 0);

        int dotColor = presenceColor(pres, t);
        Gfx.fillRound(g, x + 8, ry + 12, 6, 6, 3, dotColor);

        int removeW = 18;
        int chatW = 34;
        int btnY = ry + 6;
        int chatX = x + w - 4 - removeW - chatW - 6;
        int removeX = x + w - 4 - removeW - 2;

        int unread = conv != null ? conv.unreadCount() : 0;
        boolean hasLeaf = p != null && p.mapleVerified();
        int nameX = hasLeaf ? x + 33 : x + 19;
        if (hasLeaf) {
            dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(g, p.rank(), x + 17, ry + 3, 12);
        }
        dev.mapleclient.core.identity.MapleBadge badge = p != null ? p.equippedBadge() : null;
        boolean hasBadge = badge != null && !badge.isRankOnly() && badge.label() != null && !badge.label().isEmpty();
        int badgeReserve = hasBadge ? 42 : 0;
        int nameMaxW = Math.max(30, chatX - nameX - (unread > 0 ? 22 : 4) - badgeReserve);
        String fittedName = MapleUi.fitBody(font, name, nameMaxW);
        MapleUi.text(g, font, fittedName, nameX, ry + 5, t.text, false);
        if (hasBadge) {
            int bx = nameX + MapleUi.bodyWidth(font, fittedName) + 4;
            int bw = Math.min(38, Math.max(16, chatX - (unread > 0 ? 22 : 4) - bx));
            if (bw >= 16) {
                int bCol = badge.color().argb();
                Gfx.fillRound(g, bx, ry + 4, bw, 11, 3, Gfx.withAlpha(bCol, 0x2E));
                Gfx.strokeRound(g, bx, ry + 4, bw, 11, 3, 0.5f, Gfx.withAlpha(bCol, 0x88));
                MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, badge.label(), bw - 6), bx + bw / 2, ry + 6, bCol);
            }
        }

        String sub = formatPresenceDetail(pres);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, sub, Math.max(36, chatX - (x + 18) - 4)), x + 18, ry + 18, t.muted, false);

        if (unread > 0) {
            String badgeTxt = unread > 9 ? "9+" : String.valueOf(unread);
            Gfx.fillRound(g, chatX - 20, ry + 8, 16, 14, 7, 0xFFEF4444);
            MapleUi.centeredSmall(g, font, badgeTxt, chatX - 12, ry + 11, 0xFFFFFFFF);
        }

        Gfx.fillRound(g, chatX, btnY, chatW, 18, 4, t.surfaceHover);
        MapleUi.centeredSmall(g, font, "DM", chatX + chatW / 2, btnY + 5, t.text);
        if (p != null) {
            hitActions.add(new HitAction(chatX, btnY, chatW, 18, () -> openChatWith(p.minecraftUuid(), name)));
            hitActions.add(new HitAction(x, ry, chatX - x, rowH - 4, () -> openChatWith(p.minecraftUuid(), name)));
        }

        Gfx.fillRound(g, removeX, btnY, removeW, 18, 4, Gfx.withAlpha(t.danger, t.light ? 0x20 : 0x33));
        MapleUi.centeredSmall(g, font, "x", removeX + removeW / 2, btnY + 5, t.danger);
        if (p != null) {
            hitActions.add(new HitAction(removeX, btnY, removeW, 18,
                () -> MapleSocialClient.removeFriendAsync(p.minecraftUuid())));
        }
    }

    private void drawChatsList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        List<ConversationItem> raw = MapleSocialClient.conversations();
        if (raw.isEmpty()) {
            MapleUi.centered(g, font, "No recent chats yet", x + w / 2, y + h / 2 - 12, t.text);
            MapleUi.centeredSmall(g, font, "Start a private DM from Friends or Find.", x + w / 2, y + h / 2 + 2, t.muted);
            return;
        }
        List<ConversationItem> convs = new ArrayList<>(raw);
        convs.sort((a, b) -> {
            int ua = a.unreadCount() > 0 ? 0 : 1;
            int ub = b.unreadCount() > 0 ? 0 : 1;
            if (ua != ub) return Integer.compare(ua, ub);
            String ta = a.lastMessageAtIso() != null ? a.lastMessageAtIso() : (a.updatedAtIso() != null ? a.updatedAtIso() : "");
            String tb = b.lastMessageAtIso() != null ? b.lastMessageAtIso() : (b.updatedAtIso() != null ? b.updatedAtIso() : "");
            return tb.compareTo(ta);
        });

        int rowH = 38;
        int headerH = 16;
        int totalH = headerH + convs.size() * rowH;
        float maxScroll = Math.max(0, totalH - h);
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));

        int unreadTotal = MapleSocialClient.totalUnreadMessages();
        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        if (ry + headerH >= y && ry <= y + h) {
            String hdr = unreadTotal > 0 ? "Recent Chats · " + unreadTotal + " unread" : "Recent Chats (" + convs.size() + ")";
            MapleUi.smallText(g, font, hdr, x + 2, ry + 3, unreadTotal > 0 ? (t.light ? t.accent : t.accentLight) : t.muted, false);
        }
        ry += headerH;
        for (ConversationItem c : convs) {
            if (ry + rowH >= y && ry <= y + h) {
                boolean active = c.id().equals(selectedConversationId);
                boolean hovered = mx >= x && mx < x + w && my >= Math.max(y, ry) && my < Math.min(y + h, ry + rowH - 4);
                int unread = Math.max(0, c.unreadCount());
                int fill = active ? t.cardHover : (hovered ? Gfx.mix(t.cardFill, t.cardHover, 0.5f) : t.cardFill);
                int border = active ? t.accent : (unread > 0 ? Gfx.withAlpha(0xFFEF4444, 0x80) : t.border);
                MapleUi.elevatedCard(g, x, ry, w - 4, rowH - 4, 6, fill, border, active ? t.accent : (unread > 0 ? 0xFFEF4444 : 0));

                int dotColor = presenceColor(c.peerPresence(), t);
                Gfx.fillRound(g, x + 8, ry + 13, 6, 6, 3, dotColor);

                PlayerCard p = c.peer();
                boolean hasLeaf = p != null && p.mapleVerified();
                int nameX = hasLeaf ? x + 33 : x + 19;
                if (hasLeaf) {
                    dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(g, p.rank(), x + 17, ry + 4, 12);
                }

                String time = formatTimeShort(c.lastMessageAtIso());
                int rightReserve = (unread > 0 ? 22 : 0) + (time.isEmpty() ? 6 : MapleUi.smallWidth(font, time) + 12);
                String name = displayPlayerName(p);
                MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(36, w - rightReserve - (nameX - x) - 8)), nameX, ry + 5, t.text, false);

                if (!time.isEmpty()) {
                    MapleUi.rightSmall(g, font, time, x + w - 10 - (unread > 0 ? 20 : 0), ry + 6, t.muted);
                }
                if (unread > 0) {
                    String badgeTxt = unread > 9 ? "9+" : String.valueOf(unread);
                    Gfx.fillRound(g, x + w - 24, ry + 10, 16, 14, 7, 0xFFEF4444);
                    MapleUi.centeredSmall(g, font, badgeTxt, x + w - 16, ry + 13, 0xFFFFFFFF);
                }

                String preview = c.lastMessagePreview() != null && !c.lastMessagePreview().isBlank()
                    ? c.lastMessagePreview()
                    : formatPresenceDetail(c.peerPresence());
                MapleUi.smallText(g, font, MapleUi.fitSmall(font, preview, Math.max(36, w - 30 - (unread > 0 ? 20 : 0))), x + 18, ry + 19, t.muted, false);

                hitActions.add(new HitAction(x, ry, w - 4, rowH - 4, () -> {
                    selectedConversationId = c.id();
                    reportMode = false;
                    chatScrollBottomOffset = 0f;
                    MapleSocialClient.setSocialScreenState(true, c.id());
                    MapleSocialClient.loadMessagesAsync(c.id(), null, null, 50);
                    rebuildWidgetsSafe();
                }));
            }
            ry += rowH;
        }
        canvas.popClip();
        if (maxScroll > 0) {
            MapleUi.scrollbar(g, x + w - 3, y, h, listScroll / maxScroll, (float) h / totalH, t);
        }
    }

    private void drawRequestsList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        var reqs = MapleSocialClient.requests();
        int totalRows = reqs.incoming().size() + reqs.outgoing().size();
        if (totalRows == 0) {
            MapleUi.centered(g, font, "No pending friend requests", x + w / 2, y + h / 2 - 6, t.text);
            return;
        }
        int rowH = 34;
        int totalH = totalRows * rowH + 32;
        float maxScroll = Math.max(0, totalH - h);
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));
        int accentInk = t.light ? t.accent : t.accentLight;

        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        if (!reqs.incoming().isEmpty()) {
            MapleUi.smallText(g, font, "Incoming (" + reqs.incoming().size() + ")", x + 2, ry + 2, accentInk, false);
            ry += 14;
            for (FriendRequestItem r : reqs.incoming()) {
                if (ry + rowH >= y && ry <= y + h) {
                    String name = displayPlayerName(r.player());
                    MapleUi.card(g, x, ry, w - 4, rowH - 4, 6, t.cardFill, t.border);
                    int accX = x + w - 82;
                    int decX = x + w - 38;
                    MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(36, accX - x - 10)), x + 8, ry + 9, t.text, false);

                    Gfx.fillRound(g, accX, ry + 6, 40, 18, 4, t.accent);
                    MapleUi.centeredSmall(g, font, "Accept", accX + 20, ry + 11, t.onAccent);
                    hitActions.add(new HitAction(accX, ry + 6, 40, 18, () -> MapleSocialClient.acceptFriendRequestAsync(r.id())));

                    Gfx.fillRound(g, decX, ry + 6, 32, 18, 4, t.surfaceHover);
                    MapleUi.centeredSmall(g, font, "No", decX + 16, ry + 11, t.muted);
                    hitActions.add(new HitAction(decX, ry + 6, 32, 18, () -> MapleSocialClient.rejectFriendRequestAsync(r.id())));
                }
                ry += rowH;
            }
        }
        if (!reqs.outgoing().isEmpty()) {
            MapleUi.smallText(g, font, "Outgoing (" + reqs.outgoing().size() + ")", x + 2, ry + 4, t.muted, false);
            ry += 16;
            for (FriendRequestItem r : reqs.outgoing()) {
                if (ry + rowH >= y && ry <= y + h) {
                    String name = displayPlayerName(r.player());
                    MapleUi.card(g, x, ry, w - 4, rowH - 4, 6, t.cardFill, t.border);
                    int canX = x + w - 50;
                    MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(36, canX - x - 10)), x + 8, ry + 9, t.text, false);
                    Gfx.fillRound(g, canX, ry + 6, 44, 18, 4, t.surfaceHover);
                    MapleUi.centeredSmall(g, font, "Cancel", canX + 22, ry + 11, t.muted);
                    hitActions.add(new HitAction(canX, ry + 6, 44, 18, () -> MapleSocialClient.cancelFriendRequestAsync(r.id())));
                }
                ry += rowH;
            }
        }
        canvas.popClip();
        if (maxScroll > 0) {
            MapleUi.scrollbar(g, x + w - 3, y, h, listScroll / maxScroll, (float) h / totalH, t);
        }
    }

    private void drawFindList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        int btnW = 54;
        int boxW = Math.max(60, leftW - btnW - 10);
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, leftX + 2, leftY + 4, boxW + 6, 20, 5, Look.FIELD);
        Gfx.strokeRound(g, leftX + 2, leftY + 4, boxW + 6, 20, 5, 0.5f,
            searchBox != null && searchBox.isFocused() ? accentInk : t.border);

        int ryStart = y + 28;
        int remH = Math.max(12, h - 28);
        if (searchResults.isEmpty()) {
            MapleUi.centeredSmall(g, font,
                searching ? "Searching Maple players..." : "Search verified Maple players to add or DM",
                x + w / 2, ryStart + 18, t.muted);
            return;
        }
        int rowH = 34;
        canvas.pushClip(x, ryStart, w, remH);
        int ry = ryStart - Math.round(listScroll);
        for (PlayerCard p : searchResults) {
            if (ry + rowH >= ryStart && ry <= ryStart + remH) {
                MapleUi.card(g, x, ry, w - 4, rowH - 4, 6, t.cardFill, t.border);
                String name = displayPlayerName(p);
                int blkX = x + w - 42;
                int dmX = blkX - 28;
                int addX = dmX - 32;
                MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(30, addX - x - 8)), x + 8, ry + 9, t.text, false);

                Gfx.fillRound(g, addX, ry + 6, 28, 18, 4, t.accent);
                MapleUi.centeredSmall(g, font, "Add", addX + 14, ry + 11, t.onAccent);
                hitActions.add(new HitAction(addX, ry + 6, 28, 18, () -> triggerSendRequest(p.minecraftUuid(), name)));

                Gfx.fillRound(g, dmX, ry + 6, 24, 18, 4, t.surfaceHover);
                MapleUi.centeredSmall(g, font, "DM", dmX + 12, ry + 11, t.text);
                hitActions.add(new HitAction(dmX, ry + 6, 24, 18, () -> openChatWith(p.minecraftUuid(), name)));

                Gfx.fillRound(g, blkX, ry + 6, 36, 18, 4, Gfx.withAlpha(t.danger, t.light ? 0x20 : 0x33));
                MapleUi.centeredSmall(g, font, "Block", blkX + 18, ry + 11, t.danger);
                hitActions.add(new HitAction(blkX, ry + 6, 36, 18, () -> triggerBlock(p.minecraftUuid(), name)));
            }
            ry += rowH;
        }
        canvas.popClip();
    }

    private void drawBlockedList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        List<BlockItem> list = MapleSocialClient.blocks();
        if (list.isEmpty()) {
            MapleUi.centered(g, font, "No blocked players", x + w / 2, y + h / 2 - 6, t.text);
            return;
        }
        int rowH = 34;
        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        for (BlockItem b : list) {
            if (ry + rowH >= y && ry <= y + h) {
                MapleUi.card(g, x, ry, w - 4, rowH - 4, 6, t.cardFill, t.border);
                String name = displayPlayerName(b.player());
                int unblkX = x + w - 58;
                MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(36, unblkX - x - 10)), x + 8, ry + 9, t.text, false);
                Gfx.fillRound(g, unblkX, ry + 6, 52, 18, 4, t.surfaceHover);
                MapleUi.centeredSmall(g, font, "Unblock", unblkX + 26, ry + 11, t.text);
                hitActions.add(new HitAction(unblkX, ry + 6, 52, 18, () -> MapleSocialClient.unblockPlayerAsync(b.blockedUuid())));
            }
            ry += rowH;
        }
        canvas.popClip();
    }

    private void drawPrivacyPanel(GuiGraphics g, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        PrivacySettings p = MapleSocialClient.privacy();
        int accentInk = t.light ? t.accent : t.accentLight;
        String[][] rows = {
            {"Friend Requests", p.friendRequestsPolicy(), "fr"},
            {"Presence Visibility", p.presencePolicy(), "pr"},
            {"Direct Messages", p.dmPolicy(), "dm"}
        };
        int ry = y + 4;
        for (String[] row : rows) {
            if (ry + 36 > y + h) break;
            MapleUi.card(g, x, ry, w, 34, 6, t.cardFill, t.border);
            MapleUi.text(g, font, row[0], x + 8, ry + 11, t.text, false);
            String nice = switch (row[1]) {
                case "everyone" -> "Everyone";
                case "friends_of_friends" -> "Friends of friends";
                case "friends" -> "Friends only";
                case "nobody" -> "Nobody";
                default -> row[1];
            };
            int pillW = Math.max(78, MapleUi.smallWidth(font, nice) + 16);
            int pillX = x + w - pillW - 8;
            Gfx.fillRound(g, pillX, ry + 8, pillW, 18, 4, t.accentGlow);
            Gfx.strokeRound(g, pillX, ry + 8, pillW, 18, 4, 0.5f, accentInk);
            MapleUi.centeredSmall(g, font, nice, pillX + pillW / 2, ry + 13, accentInk);
            String kind = row[2];
            hitActions.add(new HitAction(pillX, ry + 8, pillW, 18, () -> cyclePrivacy(kind, p)));
            ry += 40;
        }
    }

    private void drawRightPane(GuiGraphics g, McCanvas canvas, int mx, int my, MapleTheme t) {
        Gfx.fillRound(g, rightX, rightY, rightW, rightH, 8, t.surface);
        Gfx.strokeRound(g, rightX, rightY, rightW, rightH, 8, 0.5f, t.border);
        int accentInk = t.light ? t.accent : t.accentLight;

        if (selectedConversationId == null) {
            drawRecentConversationsEmpty(g, t);
            return;
        }
        ConversationItem conv = findConversation(selectedConversationId);
        String peerName = conv != null && conv.peer() != null && conv.peer().username() != null && !conv.peer().username().isBlank()
            ? conv.peer().username()
            : "Private DM";

        int headerX = splitView ? rightX + 10 : rightX + 56;
        int dotColor = conv != null ? presenceColor(conv.peerPresence(), t) : t.muted;
        Gfx.fillRound(g, headerX, rightY + 10, 6, 6, 3, dotColor);
        boolean peerVerified = conv != null && conv.peer() != null && conv.peer().mapleVerified();
        if (peerVerified) {
            dev.mapleclient.client.asset.MapleAssetTextures.drawRankLeaf(g, conv.peer().rank(), headerX + 10, rightY + 6, 12);
        }
        int peerNameX = peerVerified ? headerX + 25 : headerX + 11;
        String fittedPeer = MapleUi.fitBody(font, peerName, Math.max(40, rightW - 180));
        MapleUi.text(g, font, fittedPeer, peerNameX, rightY + 7, t.text, false);
        if (conv != null && conv.peerPresence() != null) {
            String sub = formatPresenceDetail(conv.peerPresence());
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, sub, Math.max(40, rightW - 185)),
                peerNameX + MapleUi.bodyWidth(font, fittedPeer) + 8, rightY + 9, t.muted, false);
        }
        canvas.fill(rightX + 6, rightY + 25, rightX + rightW - 6, rightY + 26, t.border);

        if (reportMode && conv != null) {
            int formY = rightY + 34;
            MapleUi.text(g, font, "Report " + peerName, rightX + 8, formY + 2, t.text, false);
            MapleUi.smallText(g, font, "Reason (4-1000 chars):", rightX + 8, formY + 42, t.muted, false);
            Gfx.fillRound(g, rightX + 8, formY + 52, rightW - 16, 22, 5, Look.FIELD);
            Gfx.strokeRound(g, rightX + 8, formY + 52, rightW - 16, 22, 5, 0.5f,
                reportReasonBox != null && reportReasonBox.isFocused() ? accentInk : t.border);
            return;
        }

        // Messages scroll feed
        MessagesPage page = MapleSocialClient.messagesFor(selectedConversationId);
        List<DmMessageItem> msgs = page != null ? page.messages() : List.of();
        int msgX = rightX + 8;
        int msgW = rightW - 16;

        if (msgs.isEmpty()) {
            MapleUi.centered(g, font, "Start of your private DM with " + peerName,
                msgX + msgW / 2, chatFeedY + chatFeedH / 2 - 6, t.muted);
        } else {
            String selfUuid = MapleSocialClient.selfUuidNormalized();
            int totalH = 0;
            List<List<String>> wrappedLines = new ArrayList<>(msgs.size());
            int maxTextW = Math.max(60, msgW - 36);
            for (DmMessageItem m : msgs) {
                List<String> lines = MapleUi.wrapSmall(font, m.body(), maxTextW, 12);
                if (lines.isEmpty()) lines = List.of("");
                wrappedLines.add(lines);
                totalH += 14 + lines.size() * 11 + 8;
            }
            float maxScroll = Math.max(0, totalH - chatFeedH);
            chatScrollBottomOffset = Math.max(0, Math.min(maxScroll, chatScrollBottomOffset));

            canvas.pushClip(msgX, chatFeedY, msgW, chatFeedH);
            int curY = chatFeedY + Math.max(0, chatFeedH - totalH) - Math.round(maxScroll - chatScrollBottomOffset);
            for (int i = 0; i < msgs.size(); i++) {
                DmMessageItem m = msgs.get(i);
                List<String> lines = wrappedLines.get(i);
                int boxH = 14 + lines.size() * 11 + 4;
                if (curY + boxH >= chatFeedY && curY <= chatFeedY + chatFeedH) {
                    boolean mine = !selfUuid.isEmpty() && selfUuid.equals(m.senderUuid());
                    int boxW = Math.min(msgW - 22, Math.max(92, maxLineWidth(lines) + 28));
                    int bx = mine ? (msgX + msgW - 6 - boxW) : msgX;
                    MapleUi.card(g, bx, curY, boxW, boxH, 6, mine ? t.accentGlow : t.cardFill, mine ? t.accent : t.border);
                    String who = mine ? "You" : peerName;
                    MapleUi.smallText(g, font, who, bx + 6, curY + 3, mine ? accentInk : t.muted, false);
                    String hhmm = formatTimeShort(m.createdAtIso());
                    if (!hhmm.isEmpty()) MapleUi.rightSmall(g, font, hhmm, bx + boxW - 6, curY + 3, t.muted);
                    int ly = curY + 14;
                    for (String line : lines) {
                        MapleUi.smallText(g, font, line, bx + 6, ly, t.text, false);
                        ly += 11;
                    }
                }
                curY += boxH + 4;
            }
            canvas.popClip();
            if (maxScroll > 0) {
                float thumbPos = (maxScroll - chatScrollBottomOffset) / maxScroll;
                MapleUi.scrollbar(g, rightX + rightW - 5, chatFeedY, chatFeedH, thumbPos, (float) chatFeedH / totalH, t);
            }
        }

        // Composer backdrop
        int compY = rightY + rightH - 26;
        if (conv != null && !conv.canSendDirectMessage()) {
            String reason = conv.dmDisabledReason() != null && !conv.dmDisabledReason().isBlank()
                ? conv.dmDisabledReason() : "Direct messages unavailable";
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, reason, rightW - 16), rightX + 8, compY - 12, t.danger, false);
        }
        int sendW = 54;
        int inputW = Math.max(60, rightW - sendW - 16);
        Gfx.fillRound(g, rightX + 6, compY + 1, inputW + 6, 20, 5, Look.FIELD);
        Gfx.strokeRound(g, rightX + 6, compY + 1, inputW + 6, 20, 5, 0.5f,
            chatBox != null && chatBox.isFocused() ? accentInk : t.border);
    }

    private void drawRecentConversationsEmpty(GuiGraphics g, MapleTheme t) {
        MapleUi.centered(g, font, "1-to-1 Private DMs", rightX + rightW / 2, rightY + 34, t.text);
        MapleUi.centeredSmall(g, font, "Pick a friend or recent chat to start messaging.", rightX + rightW / 2, rightY + 50, t.muted);
        List<ConversationItem> convs = MapleSocialClient.conversations();
        int cy = rightY + 74;
        for (ConversationItem c : convs) {
            if (cy + 30 > rightY + rightH - 10) break;
            String name = displayPlayerName(c.peer());
            int unread = Math.max(0, c.unreadCount());
            MapleUi.card(g, rightX + 12, cy, rightW - 24, 28, 6, t.cardFill, unread > 0 ? 0xFFEF4444 : t.border);
            MapleUi.text(g, font, name, rightX + 20, cy + 5, t.text, false);
            if (unread > 0) {
                String badgeTxt = unread > 9 ? "9+" : String.valueOf(unread);
                Gfx.fillRound(g, rightX + rightW - 34, cy + 7, 16, 14, 7, 0xFFEF4444);
                MapleUi.centeredSmall(g, font, badgeTxt, rightX + rightW - 26, cy + 10, 0xFFFFFFFF);
            }
            if (c.lastMessagePreview() != null) {
                MapleUi.smallText(g, font, MapleUi.fitSmall(font, c.lastMessagePreview(), rightW - (unread > 0 ? 78 : 56)), rightX + 20, cy + 16, t.muted, false);
            }
            hitActions.add(new HitAction(rightX + 12, cy, rightW - 24, 28, () -> {
                selectedConversationId = c.id();
                chatScrollBottomOffset = 0f;
                MapleSocialClient.setSocialScreenState(true, c.id());
                MapleSocialClient.loadMessagesAsync(c.id(), null, null, 50);
                rebuildWidgetsSafe();
            }));
            cy += 32;
        }
    }

    @Override
    protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            for (int i = hitActions.size() - 1; i >= 0; i--) {
                HitAction h = hitActions.get(i);
                if (h.hit(event.x(), event.y())) {
                    h.action.run();
                    return true;
                }
            }
        }
        return super.onMouseClicked(event, doubleClick);
    }

    @Override
    protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (x >= rightX && x < rightX + rightW && y >= chatFeedY && y < chatFeedY + chatFeedH) {
            chatScrollBottomOffset = Math.max(0f, chatScrollBottomOffset + (float) (v * 20.0));
            return true;
        }
        if (x >= leftX && x < leftX + leftW && y >= leftY && y < leftY + leftH) {
            listScroll = Math.max(0f, listScroll - (float) (v * 18.0));
            return true;
        }
        return super.onMouseScrolled(x, y, h, v);
    }

    @Override
    protected boolean onKeyPressed(KeyEvent event) {
        if ((event.key() == 257 || event.key() == 335)) {
            if (chatBox != null && chatBox.isFocused()) {
                triggerSendDm();
                return true;
            }
            if (searchBox != null && searchBox.isFocused()) {
                triggerSearch();
                return true;
            }
        }
        return super.onKeyPressed(event);
    }

    // ---- Action Handlers ----------------------------------------------------------------------------------------------

    private void triggerRefresh() {
        setBanner("Syncing social state...", false);
        MapleSocialClient.refreshAllAsync().thenAccept(res -> {
            if (res.ok()) setBanner("Synced.", false);
            else setBanner(res.errorMessage(), true);
        });
    }

    private void triggerSearch() {
        String q = searchQueryDraft.trim();
        if (q.length() < 2) {
            setBanner("Enter at least 2 characters to search.", true);
            return;
        }
        searching = true;
        rebuildWidgetsSafe();
        MapleSocialClient.searchPlayersAsync(q, 20).thenAccept(res -> {
            searching = false;
            if (res.ok()) {
                searchResults = res.data();
                if (searchResults.isEmpty()) setBanner("No verified Maple players matched.", false);
                else setBanner(null, false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        });
    }

    private void triggerSendRequest(String uuid, String username) {
        MapleSocialClient.sendFriendRequestAsync(uuid, username).thenAccept(res -> {
            if (res.ok()) {
                String msg = "accepted_mutual".equals(res.data())
                    ? "Mutual request accepted! Now friends."
                    : "Friend request sent to " + username + ".";
                setBanner(msg, false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        });
    }

    private void openChatWith(String peerUuid, String peerUsername) {
        ConversationItem existing = findConversationByPeer(peerUuid);
        if (existing != null) {
            selectedConversationId = existing.id();
            reportMode = false;
            chatScrollBottomOffset = 0f;
            MapleSocialClient.loadMessagesAsync(existing.id(), null, null, 50);
            rebuildWidgetsSafe();
            return;
        }
        MapleSocialClient.openConversationAsync(peerUuid, peerUsername).thenAccept(res -> {
            if (res.ok()) {
                selectedConversationId = res.data().id();
                reportMode = false;
                chatScrollBottomOffset = 0f;
                MapleSocialClient.loadMessagesAsync(res.data().id(), null, null, 50);
                setBanner(null, false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        });
    }

    private void triggerSendDm() {
        if (selectedConversationId == null || busyAction) return;
        String text = chatDraft;
        if (MapleSocialClient.sanitizeAndValidateDmBody(text) == null) {
            setBanner("Message must be 1 to 1000 characters.", true);
            return;
        }
        busyAction = true;
        String nonce = MapleSocialClient.generateClientNonce();
        String convId = selectedConversationId;
        MapleSocialClient.sendMessageAsync(convId, text, nonce).thenAccept(res -> {
            busyAction = false;
            if (res.ok()) {
                chatDraft = "";
                chatScrollBottomOffset = 0f;
                if (chatBox != null) chatBox.setValue("");
                setBanner(null, false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        });
    }

    private void triggerBlock(String uuid, String name) {
        MapleSocialClient.blockPlayerAsync(uuid, name, null).thenAccept(res -> {
            if (res.ok()) {
                selectedConversationId = null;
                reportMode = false;
                setBanner("Player blocked.", false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        });
    }

    private void triggerSubmitReport(ConversationItem conv) {
        String reason = reportReasonDraft.trim();
        if (reason.length() < 4) {
            setBanner("Report reason must be at least 4 characters.", true);
            return;
        }
        String category = REPORT_CATEGORIES[reportCategoryIndex];
        MapleSocialClient.submitReportAsync(conv.peerUuid(), category, reason, conv.id(), conv.lastMessageId())
            .thenAccept(res -> {
                if (res.ok()) {
                    reportMode = false;
                    reportReasonDraft = "";
                    setBanner("Report submitted for Maple staff review.", false);
                } else {
                    setBanner(res.errorMessage(), true);
                }
                pendingRebuild = true;
            });
    }

    private void cyclePrivacy(String which, PrivacySettings current) {
        String fr = current.friendRequestsPolicy();
        String pr = current.presencePolicy();
        String dm = current.dmPolicy();
        switch (which) {
            case "fr" -> fr = switch (fr) {
                case "everyone" -> "friends_of_friends";
                case "friends_of_friends" -> "nobody";
                default -> "everyone";
            };
            case "pr" -> pr = switch (pr) {
                case "everyone" -> "friends";
                case "friends" -> "nobody";
                default -> "everyone";
            };
            case "dm" -> dm = switch (dm) {
                case "everyone" -> "friends";
                case "friends" -> "nobody";
                default -> "everyone";
            };
            default -> { return; }
        }
        MapleSocialClient.updatePrivacyAsync(fr, pr, dm).thenAccept(res -> {
            if (res.ok()) setBanner("Privacy updated.", false);
            else setBanner(res.errorMessage(), true);
            pendingRebuild = true;
        });
    }

    private void setBanner(String msg, boolean err) {
        statusBanner = msg;
        statusIsError = err;
    }

    private ConversationItem findConversation(String id) {
        if (id == null) return null;
        for (ConversationItem c : MapleSocialClient.conversations()) {
            if (id.equals(c.id())) return c;
        }
        return null;
    }

    private ConversationItem findConversationByPeer(String peerUuid) {
        String norm = MapleSocialClient.normalizeUuid(peerUuid);
        if (norm.isEmpty()) return null;
        for (ConversationItem c : MapleSocialClient.conversations()) {
            if (norm.equals(c.peerUuid())) return c;
        }
        return null;
    }

    private int maxLineWidth(List<String> lines) {
        int max = 0;
        for (String s : lines) {
            max = Math.max(max, MapleUi.smallWidth(font, s));
        }
        return max;
    }

    private static int presenceColor(Presence p, MapleTheme t) {
        if (p == null || p.hidden() || "offline".equalsIgnoreCase(p.status())) return t.muted;
        if ("away".equalsIgnoreCase(p.status())) return t.warning;
        if (p.serverAddress() != null && !p.serverAddress().isBlank()) return 0xFF5CB8FF;
        return t.good;
    }

    private static String formatPresenceDetail(Presence p) {
        if (p == null || p.hidden() || "offline".equalsIgnoreCase(p.status())) return "Offline";
        if ("away".equalsIgnoreCase(p.status())) {
            return p.serverAddress() != null && !p.serverAddress().isBlank()
                ? "Away · " + p.serverAddress() : "Away";
        }
        if (p.serverAddress() != null && !p.serverAddress().isBlank()) return "Playing · " + p.serverAddress();
        if ("mod".equalsIgnoreCase(p.clientSurface())) return "In Minecraft";
        if ("launcher".equalsIgnoreCase(p.clientSurface())) return "In Launcher";
        return "Online";
    }

    private static String formatTimeShort(String iso) {
        if (iso == null || iso.length() < 16) return "";
        int tIdx = iso.indexOf('T');
        if (tIdx >= 0 && tIdx + 6 <= iso.length()) {
            return iso.substring(tIdx + 1, tIdx + 6).toLowerCase(Locale.ROOT);
        }
        return "";
    }
}
