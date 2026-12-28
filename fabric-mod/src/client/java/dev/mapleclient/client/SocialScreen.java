package dev.mapleclient.client;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.client.bridge.MapleSocialClient.BlockItem;
import dev.mapleclient.client.bridge.MapleSocialClient.ConversationItem;
import dev.mapleclient.client.bridge.MapleSocialClient.DmMessageItem;
import dev.mapleclient.client.bridge.MapleSocialClient.FriendItem;
import dev.mapleclient.client.bridge.MapleSocialClient.FriendLimitMetadata;
import dev.mapleclient.client.bridge.MapleSocialClient.FriendRequestItem;
import dev.mapleclient.client.bridge.MapleSocialClient.MessagesPage;
import dev.mapleclient.client.bridge.MapleSocialClient.PlayerCard;
import dev.mapleclient.client.bridge.MapleSocialClient.Presence;
import dev.mapleclient.client.bridge.MapleSocialClient.PrivacySettings;
import dev.mapleclient.client.render.McCanvas;
import dev.mapleclient.client.ui.Gfx;
import dev.mapleclient.client.ui.Glyphs;
import dev.mapleclient.client.ui.MapleAvatar;
import dev.mapleclient.client.ui.MapleBadgePill;
import dev.mapleclient.client.ui.MapleButton;
import dev.mapleclient.client.ui.MapleChrome;
import dev.mapleclient.client.ui.MapleContextMenu;
import dev.mapleclient.client.ui.MapleNavigationBar;
import dev.mapleclient.client.ui.MaplePanel;
import dev.mapleclient.client.ui.MaplePage;
import dev.mapleclient.client.ui.MaplePlayerRow;
import dev.mapleclient.client.ui.MapleScreen;
import dev.mapleclient.client.ui.MapleTab;
import dev.mapleclient.client.ui.MapleTextField;
import dev.mapleclient.client.ui.MapleTooltip;
import dev.mapleclient.client.ui.MapleUi;
import dev.mapleclient.client.ui.Motion;
import dev.mapleclient.core.i18n.MapleLanguage;
import dev.mapleclient.core.identity.MapleBadge;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.identity.MapleRank;
import dev.mapleclient.core.input.Keys;
import dev.mapleclient.core.layout.MenuLayout;
import dev.mapleclient.core.layout.SocialLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.social.FriendEntry;
import dev.mapleclient.core.social.SocialData;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Two-panel Maple Social &amp; Conversations interface backed by {@link MapleSocialClient}
 * ({@code /v1/social/*}). Renders a dedicated Friends &amp; Identity panel alongside a floating 1-to-1 DM
 * Conversations window, anchored Notification Tray, and right-click context actions.
 */
public final class SocialScreen extends MapleScreen {
    private enum SubTab { FRIENDS, CHATS, REQUESTS, FIND, BLOCKED, PRIVACY }
    private static final int[] SUB_TAB_ICONS = {Icons.PLAYERS, Icons.CHAT, Icons.ADD_FRIEND, Icons.SEARCH, Icons.BLOCKED, Icons.SHIELD};

    private static final String[] REPORT_CATEGORIES = {
        "spam", "harassment", "impersonation", "scam", "inappropriate_content", "other"
    };

    private static final class HitAction {
        final int x, y, w, h;
        final Runnable action;
        final Runnable rightAction;
        HitAction(int x, int y, int w, int h, Runnable action, Runnable rightAction) {
            this.x = x; this.y = y; this.w = w; this.h = h;
            this.action = action; this.rightAction = rightAction;
        }
        HitAction within(int top, int bottom) {
            int from = Math.max(y, top);
            return new HitAction(x, from, w, Math.max(0, Math.min(y + h, bottom) - from), action, rightAction);
        }
        boolean hit(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private SubTab activeSubTab = SubTab.FRIENDS;
    private String selectedConversationId = null;
    private String searchQueryDraft = "";
    private String filterDraft = "";
    private String chatDraft = "";
    private String reportReasonDraft = "";
    private int reportCategoryIndex = 0;
    private boolean reportMode = false;
    private boolean busyAction = false;
    private boolean searching = false;
    private List<PlayerCard> searchResults = List.of();
    private String statusBanner = null;
    private boolean statusIsError = false;

    private EditBox filterBox;
    private EditBox chatBox;
    private EditBox reportReasonBox;

    private SocialLayout layout;
    private MenuLayout.Rect refreshRect;
    private int feedTopY, feedHeight;
    private final dev.mapleclient.client.ui.WalksyScrollGlide listGlide = new dev.mapleclient.client.ui.WalksyScrollGlide();
    private final dev.mapleclient.client.ui.WalksyScrollGlide chatGlide = new dev.mapleclient.client.ui.WalksyScrollGlide();
    private final dev.mapleclient.core.anim.Anim.Clock scrollClock = new dev.mapleclient.core.anim.Anim.Clock();
    private float listScrollTarget, chatScrollTarget;
    private float listScroll, chatScrollBottomOffset;

    private Supplier<PlayerSkin> localSkin;
    private final MapleContextMenu contextMenu = new MapleContextMenu();

    private long observedVersion = -1L;
    private long lastRenderedVersion = -1L;
    private long conversationSelectionEpoch = 0L;
    private String loadingOlderKey = null;
    private boolean pendingRebuild = false;
    private final List<HitAction> hitActions = new ArrayList<>();
    private boolean statusDropdownOpen = false;
    private MenuLayout.Rect statusDropdownRect = null;
    private final Runnable changeListener = () -> pendingRebuild = true;

    public SocialScreen(Screen parent) {
        super(Component.literal("Maple Social"), parent);
    }

    public SocialScreen withChatsTab() {
        this.activeSubTab = SubTab.CHATS;
        return this;
    }

    public SocialScreen withConversation(String conversationId) {
        this.conversationSelectionEpoch++;
        this.selectedConversationId = (conversationId != null && !conversationId.isBlank()) ? conversationId : null;
        this.reportMode = false;
        this.chatScrollBottomOffset = chatScrollTarget = 0f;
        this.loadingOlderKey = null;
        return this;
    }

    @Override
    protected Tab activeTab() {
        return Tab.FRIENDS;
    }

    /** Opens the notification drawer cleanly (also usable by GameTests). */
    public void openNotificationsForTest() {
        if (chrome() != null) {
            chrome().openNotifications();
        }
    }

    @Override
    protected void init() {
        if (localSkin == null) {
            localSkin = minecraft.getSkinManager().createLookup(minecraft.getGameProfile(), false);
        }
        buildHeader();

        MapleSocialClient.addChangeListener(changeListener);
        observedVersion = MapleSocialClient.dataVersion();
        lastRenderedVersion = observedVersion;
        pendingRebuild = false;

        MessagesPage currentPage = selectedConversationId != null ? MapleSocialClient.messagesFor(selectedConversationId) : null;
        boolean hasLoadOlder = canLoadOlderPage(selectedConversationId, currentPage);
        layout = new SocialLayout(contentX, contentY, contentW, contentBottom - contentY, hasLoadOlder);

        if (!MapleSocialClient.isSignedIn()) {
            MapleSocialClient.setSocialScreenState(true, null);
            return;
        }

        // Auto-select most recent conversation when in wide split mode and none selected yet
        if (selectedConversationId == null && layout.split && !MapleSocialClient.conversations().isEmpty()) {
            final String initialConvId = MapleSocialClient.conversations().get(0).id();
            selectConversation(initialConvId, false);
            final long initialEpoch = conversationSelectionEpoch;
            MapleSocialClient.loadMessagesAsync(initialConvId, null, null, 50)
                .thenAccept(res -> runOnUi(() -> {
                    if (conversationSelectionEpoch == initialEpoch && initialConvId.equals(selectedConversationId) && !res.ok()) {
                        setBanner(res.errorMessage(), true);
                        pendingRebuild = true;
                    }
                }));
            currentPage = MapleSocialClient.messagesFor(initialConvId);
            hasLoadOlder = canLoadOlderPage(initialConvId, currentPage);
            layout = new SocialLayout(contentX, contentY, contentW, contentBottom - contentY, hasLoadOlder);
        }

        boolean showLeft = layout.split || selectedConversationId == null;
        boolean showRight = layout.split || selectedConversationId != null;
        MapleSocialClient.setSocialScreenState(true, showRight ? selectedConversationId : null);

        filterBox = null;
        chatBox = null;
        reportReasonBox = null;

        if (showLeft) {
            int btnSize = 18;
            refreshRect = new MenuLayout.Rect(layout.selfCard.right() - btnSize - 2, layout.selfCard.y() + 6, btnSize, btnSize);

            int barW = activeSubTab == SubTab.FIND ? Math.max(48, layout.searchBar.w() - 54) : layout.searchBar.w() - 24;
            filterBox = MapleTextField.create(
                font,
                layout.searchBar.x() + 20,
                layout.searchBar.y() + 6,
                Math.max(36, barW),
                11,
                activeSubTab == SubTab.FIND ? "Search Maple players" : "Filter list",
                activeSubTab == SubTab.FIND ? MapleLanguage.tr("social.searchPlayersPlaceholder") : MapleLanguage.tr("social.filterListPlaceholder"),
                36
            );
            filterBox.setValue(activeSubTab == SubTab.FIND ? searchQueryDraft : filterDraft);
            filterBox.setResponder(val -> {
                if (activeSubTab == SubTab.FIND) searchQueryDraft = val;
                else { filterDraft = val; listScroll = listScrollTarget = 0f; }
            });
            addRenderableWidget(filterBox);

            if (activeSubTab == SubTab.FIND) {
                addRenderableWidget(MapleButton.primary(
                    layout.searchBar.right() - 46,
                    layout.searchBar.y() + 1,
                    46,
                    layout.searchBar.h() - 2,
                    Component.literal(searching ? "..." : MapleLanguage.tr("social.findBtn")),
                    b -> triggerSearch()
                ));
            }
        } else {
            refreshRect = null;
        }

        if (showRight && selectedConversationId != null) {
            ConversationItem conv = findConversation(selectedConversationId);
            if (!layout.split) {
                addRenderableWidget(MapleButton.of(
                    layout.chatHeader.x(),
                    layout.chatHeader.y() + 4,
                    44,
                    20,
                    Component.literal(MapleLanguage.tr("social.back")),
                    b -> {
                        selectConversation(null, false);
                        rebuildWidgetsSafe();
                    }
                ));
            }
            if (conv != null) {
                int rightCtrl = layout.chatHeader.right();
                addRenderableWidget(MapleButton.of(
                    rightCtrl - 48,
                    layout.chatHeader.y() + 4,
                    48,
                    20,
                    Component.literal(reportMode ? "Close" : "Report"),
                    b -> {
                        reportMode = !reportMode;
                        rebuildWidgetsSafe();
                    }
                ));
                addRenderableWidget(MapleButton.of(
                    rightCtrl - 48 - 46 - 4,
                    layout.chatHeader.y() + 4,
                    46,
                    20,
                    Component.literal("Block"),
                    b -> triggerBlock(conv.peerUuid(), conv.peer() != null ? conv.peer().username() : null)
                ));
            }

            if (reportMode && conv != null) {
                int formX = layout.chatHeader.x();
                int formW = layout.chatHeader.w();
                int formY = layout.chatHeader.bottom() + 12;
                addRenderableWidget(MapleButton.of(
                    formX,
                    formY + 20,
                    Math.min(190, formW),
                    20,
                    Component.literal("Category: " + REPORT_CATEGORIES[reportCategoryIndex]),
                    b -> {
                        reportCategoryIndex = (reportCategoryIndex + 1) % REPORT_CATEGORIES.length;
                        rebuildWidgetsSafe();
                    }
                ));
                reportReasonBox = MapleTextField.create(
                    font,
                    formX + 6,
                    formY + 62,
                    Math.max(80, formW - 12),
                    11,
                    "Report reason",
                    "Describe the issue (4-1000 chars)",
                    1000
                );
                reportReasonBox.setValue(reportReasonDraft);
                reportReasonBox.setResponder(v -> reportReasonDraft = v);
                addRenderableWidget(reportReasonBox);

                addRenderableWidget(MapleButton.primary(
                    formX,
                    formY + 90,
                    92,
                    20,
                    Component.literal("Submit Report"),
                    b -> triggerSubmitReport(conv)
                ));
                addRenderableWidget(MapleButton.of(
                    formX + 98,
                    formY + 90,
                    68,
                    20,
                    Component.literal("Cancel"),
                    b -> {
                        reportMode = false;
                        rebuildWidgetsSafe();
                    }
                ));
            } else {
                feedTopY = layout.chatFeed.y();
                feedHeight = layout.chatFeed.h();
                if (hasLoadOlder
                    && selectedConversationId != null
                    && currentPage != null
                    && selectedConversationId.equals(currentPage.conversationId())
                    && currentPage.prevCursor() != null
                    && !currentPage.prevCursor().isBlank()) {
                    final String conversationId = selectedConversationId;
                    final String previousCursor = currentPage.prevCursor();
                    final boolean loadingOlder = isLoadingOlder(conversationId, previousCursor);
                    MapleButton loadOlderBtn = MapleButton.of(
                        layout.chatFeed.x(),
                        layout.recentStrip.bottom() + 4,
                        layout.chatFeed.w(),
                        15,
                        Component.literal(loadingOlder ? "Loading older messages..." : "Load older messages"),
                        b -> triggerLoadOlderMessages(conversationId, previousCursor)
                    );
                    loadOlderBtn.active = !loadingOlder;
                    addRenderableWidget(loadOlderBtn);
                }

                boolean canSend = conv == null || conv.canSendDirectMessage();
                chatBox = MapleTextField.create(
                    font,
                    layout.chatComposer.x() + 8,
                    layout.chatComposer.y() + 6,
                    Math.max(40, layout.chatComposer.w() - 16),
                    11,
                    "Write a private message",
                    canSend ? "Message " + peerName(conv) + "..." : "Messaging unavailable",
                    MapleSocialClient.MAX_DM_BODY_LENGTH
                );
                chatBox.setEditable(canSend);
                chatBox.setValue(chatDraft);
                chatBox.setResponder(v -> chatDraft = v);
                addRenderableWidget(chatBox);

                MapleButton sendBtn = MapleButton.primary(
                    layout.sendBtn.x(),
                    layout.sendBtn.y(),
                    layout.sendBtn.w(),
                    layout.sendBtn.h(),
                    Component.literal(MapleLanguage.tr("social.send")),
                    b -> triggerSendDm()
                );
                sendBtn.active = canSend && !busyAction;
                addRenderableWidget(sendBtn);
            }
        }
    }

    private void rebuildWidgetsSafe() {
        boolean chatFocused = chatBox != null && chatBox.isFocused();
        boolean filterFocused = filterBox != null && filterBox.isFocused();
        boolean reportFocused = reportReasonBox != null && reportReasonBox.isFocused();
        rebuildWidgets();
        if (chatFocused && chatBox != null) setFocused(chatBox);
        else if (filterFocused && filterBox != null) setFocused(filterBox);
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
            boolean typingInFilter = filterBox != null && filterBox.isFocused();
            boolean typingInReport = reportReasonBox != null && reportReasonBox.isFocused();
            if (!typingInChat && !typingInFilter && !typingInReport && curVer != lastRenderedVersion) {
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
        float scrollDt = scrollClock.tick();
        listScroll = listGlide.step(listScroll, listScrollTarget, Motion.rate(18f), scrollDt);
        chatScrollBottomOffset = chatGlide.step(chatScrollBottomOffset, chatScrollTarget, Motion.rate(18f), scrollDt);
        hitActions.clear();
        if (filterBox != null) { filterBox.setTextColor(t.text); filterBox.setTextColorUneditable(t.muted); }
        if (chatBox != null) { chatBox.setTextColor(t.text); chatBox.setTextColorUneditable(t.muted); }
        if (reportReasonBox != null) { reportReasonBox.setTextColor(t.text); reportReasonBox.setTextColorUneditable(t.muted); }

        McCanvas canvas = McCanvas.of(g);

        if (!MapleSocialClient.isSignedIn()) {
            drawSignedOutView(g, t);
            return;
        }

        boolean showLeft = layout.split || selectedConversationId == null;
        boolean showRight = layout.split || selectedConversationId != null;

        if (showLeft) {
            drawFriendsPanel(g, canvas, mx, my, t);
        }
        if (showRight) {
            drawConversationsPanel(g, canvas, mx, my, t);
        }
    }

    @Override
    protected void drawOverlay(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        if (statusDropdownOpen) {
            drawStatusDropdown(g, mx, my, t);
        } else {
            statusDropdownRect = null;
        }
        if (contextMenu.isOpen()) {
            contextMenu.render(g, font, mx, my, t);
        }
    }

    private void drawSignedOutView(GuiGraphics g, MapleTheme t) {
        MenuLayout.Rect stage = layout.stage;
        boolean compactState = stage.h() < 108;
        int cardW = Math.min(340, stage.w() - 16);
        List<String> body = MapleUi.wrapSmall(font, MapleLanguage.tr("social.signInBody"), cardW - 24, 3);
        int cardH = Math.max(56, Math.min(compactState ? 72 : 84 + body.size() * 11, stage.h() - 8));
        int x = stage.x() + (stage.w() - cardW) / 2, y = stage.y() + (stage.h() - cardH) / 2;
        MaplePage.surface(g, x, y, cardW, cardH, t);
        int accent = t.light ? t.accent : t.accentLight;
        if (compactState) {
            Glyphs.draw(g, Icons.LOCKCHAT, x + 9, y + 9, 14, accent);
            MapleUi.headingText(g, font, "Maple Social", x + 29, y + 7, t.text);
            int ty = y + 29;
            for (String line : MapleUi.wrapSmall(font, "Sign in with Microsoft in Maple Launcher to see friends and messages.", cardW - 18, 3)) {
                if (ty + 9 > y + cardH - 3) break;
                MapleUi.smallText(g, font, line, x + 9, ty, t.muted, false); ty += 10;
            }
            return;
        }
        Gfx.fillRound(g, x + 12, y + 12, 30, 30, 7, t.accentMuted);
        Glyphs.draw(g, Icons.LOCKCHAT, x + 20, y + 20, 14, accent);
        MapleUi.headingText(g, font, "Connect your account", x + 50, y + 14, t.text);
        MapleUi.smallText(g, font, "Maple Social", x + 50, y + 27, t.muted, false);
        MaplePanel.divider(g, x + 12, y + 50, cardW - 24, t);
        int ty = y + 60;
        MapleUi.text(g, font, MapleUi.fitBody(font, MapleLanguage.tr("social.signInTitle"), cardW - 24), x + 12, ty, t.text, false);
        ty += 15;
        for (String line : body) {
            if (ty + 10 > y + cardH - 4) break;
            MapleUi.smallText(g, font, line, x + 12, ty, t.muted, false); ty += 11;
        }
    }
    private void drawFriendsPanel(GuiGraphics g, McCanvas canvas, int mx, int my, MapleTheme t) {
        MenuLayout.Rect p = layout.friendsPanel;
        MaplePanel.floating(g, p.x(), p.y(), p.w(), p.h(), 12, t);
        int accentInk = t.light ? t.accent : t.accentLight;

        // 1. Self identity card
        MenuLayout.Rect sc = layout.selfCard;
        MaplePanel.card(g, sc.x(), sc.y(), sc.w(), sc.h(), 8, t.cardFill, t.elevatedBorder, accentInk);
        String curStatus = MapleSocialClient.normalizeStatus(MapleSocialClient.selfStatus());
        int selfDot = MapleNavigationBar.statusColor(curStatus, t);
        String selfName = dev.mapleclient.client.mod.PvpHooks.ownName();
        PlayerSkin skin = localSkin != null ? localSkin.get() : null;
        MapleAvatar.drawWithStatus(g, skin, selfName, sc.x() + 7, sc.y() + 5, 20, selfDot, t);

        MaplePlatformState.Snapshot snap = MaplePlatformState.current();
        int nameX = sc.x() + 33;
        if (snap.signedIn() && snap.verifiedPlayer()) {
            MapleAssetTextures.drawRankLeaf(g, MaplePlatformState.rankForLocal(), nameX, sc.y() + 5, 11);
            nameX += 14;
        }
        int statusW = 54;
        int ctrlRight = refreshRect != null ? refreshRect.x() : sc.right();
        int statusX = ctrlRight - statusW - 4;
        int statusY = sc.y() + 6;
        MapleUi.text(g, font, MapleUi.fitBody(font, selfName, Math.max(24, statusX - nameX - 4)), nameX, sc.y() + 5, t.text, false);
        String subLabel = MapleUi.fitSmall(font, statusLabel(curStatus), Math.max(24, statusX - (sc.x() + 33) - 4));
        MapleUi.smallText(g, font, subLabel, sc.x() + 33, sc.y() + 17, selfDot, false);

        // Status pill (opens 5-status picker)
        boolean statusHover = !contextMenu.isOpen() && mx >= statusX && mx < statusX + statusW && my >= statusY && my < statusY + 18;
        Gfx.fillRound(g, statusX, statusY, statusW, 18, 5, (statusHover || statusDropdownOpen) ? t.cardHover : t.surface);
        Gfx.strokeRound(g, statusX, statusY, statusW, 18, 5, 0.5f, (statusHover || statusDropdownOpen) ? accentInk : t.border);
        Gfx.fillRound(g, statusX + 5, statusY + 6, 5, 5, 2.5f, selfDot);
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, statusShortLabel(curStatus), statusW - 15), statusX + 13, statusY + 5, t.text, false);
        hitActions.add(new HitAction(statusX, statusY, statusW, 18,
            () -> statusDropdownOpen = !statusDropdownOpen, null));

        // Refresh button inside self card (notifications live in unified MapleChrome header)
        if (refreshRect != null) {
            boolean refHover = !contextMenu.isOpen() && !statusDropdownOpen && refreshRect.contains(mx, my);
            Gfx.fillRound(g, refreshRect.x(), refreshRect.y(), refreshRect.w(), refreshRect.h(), 5, refHover ? t.cardHover : t.surface);
            Gfx.strokeRound(g, refreshRect.x(), refreshRect.y(), refreshRect.w(), refreshRect.h(), 5, 0.5f, refHover ? accentInk : t.border);
            Glyphs.draw(g, Icons.REFRESH, refreshRect.x() + 4, refreshRect.y() + 4, 10, refHover ? accentInk : t.muted);
            if (refHover) MapleTooltip.track("social.sync", MapleLanguage.tr("social.syncTooltip"), mx, my);
            hitActions.add(new HitAction(refreshRect.x(), refreshRect.y(), refreshRect.w(), refreshRect.h(),
                this::triggerRefresh, null));
        }

        // 2. Search / Filter bar
        MenuLayout.Rect sb = layout.searchBar;
        int fieldW = activeSubTab == SubTab.FIND ? Math.max(48, sb.w() - 50) : sb.w();
        MapleTextField.drawChrome(g, sb.x(), sb.y(), fieldW, sb.h(), 6, filterBox != null && filterBox.isFocused(), t);
        Glyphs.draw(g, Icons.SEARCH, sb.x() + 6, sb.y() + 5, 10, filterBox != null && filterBox.isFocused() ? accentInk : t.muted);
        if (activeSubTab != SubTab.FIND && !filterDraft.isBlank()) {
            int cx = sb.right() - 16, cy = sb.y() + 4;
            boolean clrHover = mx >= cx && mx < cx + 12 && my >= cy && my < cy + 12;
            Glyphs.draw(g, Icons.CLOSE, cx + 2, cy + 2, 8, clrHover ? t.text : t.muted);
            hitActions.add(new HitAction(cx, cy, 12, 12, () -> {
                filterDraft = "";
                if (filterBox != null) filterBox.setValue("");
            }, null));
        }

        // 3. Section Tabs strip
        drawTabsStrip(g, mx, my, t);

        // Status banner strip above list if any
        String banner = statusBanner != null ? statusBanner : MapleSocialClient.lastErrorBanner();
        boolean errBanner = statusBanner != null ? statusIsError : MapleSocialClient.lastErrorBanner() != null;
        int listTop = layout.friendsList.y();
        int listH = layout.friendsList.h();
        if (banner != null && !banner.isBlank() && listH > 32) {
            int bCol = errBanner ? t.danger : t.good;
            Gfx.fillRound(g, layout.friendsList.x(), listTop, layout.friendsList.w(), 14, 4, Gfx.withAlpha(bCol, t.light ? 0x22 : 0x36));
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, banner, layout.friendsList.w() - 10),
                layout.friendsList.x() + 5, listTop + 3, bCol, false);
            listTop += 18;
            listH -= 18;
        }

        // 4. List content
        int lx = layout.friendsList.x();
        int lw = layout.friendsList.w();
        int firstRow = hitActions.size();
        switch (activeSubTab) {
            case FRIENDS -> drawFriendsList(g, canvas, lx, listTop, lw, listH, mx, my, t);
            case CHATS -> drawChatsList(g, canvas, lx, listTop, lw, listH, mx, my, t);
            case REQUESTS -> drawRequestsList(g, canvas, lx, listTop, lw, listH, mx, my, t);
            case FIND -> drawFindList(g, canvas, lx, listTop, lw, listH, mx, my, t);
            case BLOCKED -> drawBlockedList(g, canvas, lx, listTop, lw, listH, mx, my, t);
            case PRIVACY -> drawPrivacyPanel(g, canvas, lx, listTop, lw, listH, mx, my, t);
        }
        // Rows that are scrolled out of sight must not take clicks meant for the tabs or the search field above them.
        for (int i = firstRow; i < hitActions.size(); i++) hitActions.set(i, hitActions.get(i).within(listTop, listTop + listH));
    }

    private void drawTabsStrip(GuiGraphics g, int mx, int my, MapleTheme t) {
        int reqCount = MapleSocialClient.requests().incoming().size();
        int unreadTotal = MapleSocialClient.totalUnreadMessages();
        int friendCount = MapleSocialClient.friends().size();
        String[] labels = {
            MapleLanguage.tr("social.tab.friends") + (friendCount > 0 ? " " + friendCount : ""),
            MapleLanguage.tr("social.tab.chats") + (unreadTotal > 0 ? " " + unreadTotal : ""),
            MapleLanguage.tr("social.tab.requests"),
            MapleLanguage.tr("social.tab.find"),
            MapleLanguage.tr("social.tab.blocked"),
            MapleLanguage.tr("social.tab.privacy")
        };
        for (SubTab target : SubTab.values()) {
            MenuLayout.Rect tab = layout.tab(target.ordinal());
            boolean sel = activeSubTab == target, hover = tab.contains(mx, my);
            boolean alert = (target == SubTab.CHATS && unreadTotal > 0) || (target == SubTab.REQUESTS && reqCount > 0);
            String label = labels[target.ordinal()];
            if (layout.iconTabs) {
                MapleTab.drawIcon(g, tab.x(), tab.y(), tab.w(), tab.h(), SUB_TAB_ICONS[target.ordinal()], sel, hover, alert, t);
                if (hover) MapleTooltip.track("social.tab." + target, label, mx, my);
            } else {
                MapleTab.draw(g, font, tab.x(), tab.y(), tab.w(), tab.h(), label, sel, hover, alert, t);
            }
            hitActions.add(new HitAction(tab.x(), tab.y(), tab.w(), tab.h(), () -> {
                activeSubTab = target;
                listScroll = listScrollTarget = 0f;
                if (target == SubTab.FIND && !layout.split) selectConversation(null, false);
                rebuildWidgetsSafe();
            }, null));
        }
    }

    private void drawFriendsList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        FriendLimitMetadata limitMeta = MapleSocialClient.friendLimit();
        if (limitMeta.hasAuthoritativeLimit() && h > 48) {
            int barH = 16;
            int accentInk = t.light ? t.accent : t.accentLight;
            boolean near = limitMeta.isNearLimit();
            Gfx.fillRound(g, x, y, w, barH, 5, t.cardFill);
            Gfx.strokeRound(g, x, y, w, barH, 5, 0.5f, near ? accentInk : t.border);
            String limitLabel = limitMeta.isUnlimited()
                ? MapleLanguage.fmt("social.friendsLimitUnlimited", limitMeta.count())
                : MapleLanguage.fmt("social.friendsLimitFree", limitMeta.count(), limitMeta.limit());
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, limitLabel, w - 12), x + 6, y + 3,
                limitMeta.isUnlimited() ? accentInk : (near ? accentInk : t.text), false);
            if (!limitMeta.isUnlimited() && limitMeta.limit() != null && limitMeta.limit() > 0) {
                float pct = Math.min(1f, Math.max(0f, (float) limitMeta.count() / (float) limitMeta.limit()));
                int barW = Math.max(24, w - 12);
                Gfx.fillRound(g, x + 6, y + barH - 4, barW, 2, 1, t.surfaceHover);
                if (pct > 0f) {
                    int fillW = Math.max(2, Math.round(barW * pct));
                    int barCol = limitMeta.count() >= limitMeta.limit() ? t.danger : accentInk;
                    Gfx.fillRound(g, x + 6, y + barH - 4, fillW, 2, 1, barCol);
                }
                if (near) {
                    String hint = MapleLanguage.tr("social.nearLimitNote");
                    int labelW = MapleUi.smallWidth(font, limitLabel);
                    int avail = w - 18 - labelW;
                    if (avail > 60) {
                        String fittedHint = MapleUi.fitSmall(font, hint, avail);
                        int hw = MapleUi.smallWidth(font, fittedHint);
                        MapleUi.smallText(g, font, fittedHint, x + w - hw - 6, y + 3, t.muted, false);
                    }
                }
            }
            y += barH + 4;
            h -= barH + 4;
        }

        List<FriendItem> all = MapleSocialClient.friends();
        String needle = filterDraft.trim().toLowerCase(Locale.ROOT);
        List<FriendItem> online = new ArrayList<>();
        List<FriendItem> offline = new ArrayList<>();
        for (FriendItem f : all) {
            String name = displayPlayerName(f.player());
            if (!needle.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(needle)) continue;
            if (isOnlinePresence(f.presence())) online.add(f);
            else offline.add(f);
        }

        List<FriendRequestItem> incoming = MapleSocialClient.requests().incoming();
        if (all.isEmpty() && incoming.isEmpty()) {
            int iconSize = Math.min(40, Math.max(24, h / 4));
            MapleAssetTextures.drawEmptySocial(g, x + w / 2 - iconSize / 2, y + h / 2 - iconSize - 2, iconSize, iconSize);
            MapleUi.centered(g, font, MapleUi.fitBody(font, MapleLanguage.tr("social.emptyFriendsTitle"), Math.max(40, w - 16)), x + w / 2, y + h / 2 + 4, t.text);
            int by = y + h / 2 + 18;
            for (String line : MapleUi.wrapSmall(font, MapleLanguage.tr("social.emptyFriendsBody"), Math.max(40, w - 16), 2)) {
                if (by + 10 > y + h) break;
                MapleUi.centeredSmall(g, font, line, x + w / 2, by, t.muted);
                by += 11;
            }
            return;
        }
        if (online.isEmpty() && offline.isEmpty() && !needle.isEmpty()) {
            MapleUi.centeredSmall(g, font, "No friends matching \"" + needle + "\"", x + w / 2, y + h / 2 - 4, t.muted);
            return;
        }

        int rowH = 34;
        int hdrH = 15;
        int totalH = (incoming.isEmpty() ? 0 : hdrH + Math.min(2, incoming.size()) * rowH + 4)
            + (online.isEmpty() ? 0 : hdrH + online.size() * rowH + 4)
            + (offline.isEmpty() ? 0 : hdrH + offline.size() * rowH);
        float maxScroll = Math.max(0, totalH - h);
        listScrollTarget = Math.max(0, Math.min(maxScroll, listScrollTarget));
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));

        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        if (!incoming.isEmpty() && needle.isEmpty()) {
            if (ry + hdrH >= y && ry <= y + h) {
                MapleUi.smallText(g, font, MapleLanguage.fmt("social.pendingRequests", incoming.size()), x + 2, ry + 3, t.light ? t.accent : t.accentLight, false);
            }
            ry += hdrH;
            int shown = 0;
            for (FriendRequestItem req : incoming) {
                if (shown++ >= 2) break;
                if (ry + rowH >= y && ry <= y + h) drawQuickIncomingRow(g, req, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH, y, h, mx, my, t);
                ry += rowH;
            }
            ry += 4;
        }
        if (!online.isEmpty()) {
            if (ry + hdrH >= y && ry <= y + h) {
                MapleUi.smallText(g, font, MapleLanguage.fmt("social.onlineCount", online.size()), x + 2, ry + 3, t.statusOnline, false);
            }
            ry += hdrH;
            for (FriendItem f : online) {
                if (ry + rowH >= y && ry <= y + h) drawFriendRow(g, f, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH, y, h, mx, my, t);
                ry += rowH;
            }
            ry += 4;
        }
        if (!offline.isEmpty()) {
            if (ry + hdrH >= y && ry <= y + h) {
                MapleUi.smallText(g, font, MapleLanguage.fmt("social.offlineCount", offline.size()), x + 2, ry + 3, t.muted, false);
            }
            ry += hdrH;
            for (FriendItem f : offline) {
                if (ry + rowH >= y && ry <= y + h) drawFriendRow(g, f, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH, y, h, mx, my, t);
                ry += rowH;
            }
        }
        canvas.popClip();
        if (maxScroll > 0) {
            MapleUi.scrollbar(g, x + w - 3, y, h, listScroll / maxScroll, (float) h / totalH, t);
        }
    }

    private void drawQuickIncomingRow(GuiGraphics g, FriendRequestItem req, int x, int ry, int w, int rowH, int clipY, int clipH, int mx, int my, MapleTheme t) {
        String name = displayPlayerName(req.player());
        boolean hovered = mx >= x && mx < x + w && my >= Math.max(clipY, ry) && my < Math.min(clipY + clipH, ry + rowH - 3);
        MaplePanel.card(g, x, ry, w, rowH - 3, 6, hovered ? t.cardHover : t.cardFill, t.border, t.accent);
        MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(24, w - 82)), x + 8, ry + 5, t.text, false);
        MapleUi.smallText(g, font, "Wants to be friends", x + 8, ry + 17, t.muted, false);
        int accX = x + w - 72;
        int decX = x + w - 32;
        Gfx.fillRound(g, accX, ry + 6, 36, 18, 4, t.accent);
        MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.accept"), accX + 18, ry + 11, t.onAccent);
        Gfx.fillRound(g, decX, ry + 6, 28, 18, 4, t.surfaceHover);
        MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.decline"), decX + 14, ry + 11, t.muted);
        hitActions.add(new HitAction(accX, ry + 6, 36, 18, () -> triggerAcceptRequest(req.id()), null));
        hitActions.add(new HitAction(decX, ry + 6, 28, 18, () -> MapleSocialClient.rejectFriendRequestAsync(req.id()), null));
    }

    private void drawFriendRow(GuiGraphics g, FriendItem f, int x, int ry, int w, int rowH, int clipY, int clipH, int mx, int my, MapleTheme t) {
        PlayerCard p = f.player();
        Presence pres = f.presence();
        String name = displayPlayerName(p);
        ConversationItem conv = p != null ? findConversationByPeer(p.minecraftUuid()) : null;
        boolean active = conv != null && conv.id().equals(selectedConversationId);
        boolean hovered = mx >= x && mx < x + w && my >= Math.max(clipY, ry) && my < Math.min(clipY + clipH, ry + rowH - 3);
        int unread = conv != null ? conv.unreadCount() : 0;

        MapleBadge badge = p != null ? p.equippedBadge() : null;
        MapleRank rank = p != null && p.rank() != null ? p.rank() : MapleRank.REGULAR;
        boolean verifiedLeaf = p != null && p.mapleVerified();

        int dmW = 28;
        int dmX = x + w - dmW - 5;
        MaplePlayerRow.draw(g, font, x, ry, w, rowH - 3, null, name, presenceColor(pres, t),
            verifiedLeaf, rank, badge, formatPresenceDetail(pres), unread, active, hovered, dmW + 10, t);

        boolean dmHover = hovered && mx >= dmX && mx < dmX + dmW;
        Gfx.fillRound(g, dmX, ry + 6, dmW, 18, 4, dmHover ? t.accent : t.surfaceHover);
        MapleUi.centeredSmall(g, font, "DM", dmX + dmW / 2, ry + 11, dmHover ? t.onAccent : t.text);

        if (p != null) {
            Runnable openDm = () -> openChatWith(p.minecraftUuid(), name);
            Runnable openMenu = () -> openFriendContextMenu(p, conv, mx, my);
            hitActions.add(new HitAction(x, ry, w, rowH - 3, openDm, openMenu));
        }
    }

    private void openFriendContextMenu(PlayerCard p, ConversationItem conv, int mx, int my) {
        String name = displayPlayerName(p);
        List<MapleContextMenu.Item> items = new ArrayList<>();
        items.add(new MapleContextMenu.Item("Open Direct Message", Icons.CHAT, false, () -> openChatWith(p.minecraftUuid(), name)));
        items.add(new MapleContextMenu.Item("Copy Username", Icons.EXTERNAL, false, () -> {
            minecraft.keyboardHandler.setClipboard(name);
            setBanner("Copied " + name + ".", false);
        }));
        items.add(new MapleContextMenu.Item("Remove Friend", Icons.CLOSE, true, () -> MapleSocialClient.removeFriendAsync(p.minecraftUuid())));
        items.add(new MapleContextMenu.Item("Block Player", Icons.DELETE, true, () -> triggerBlock(p.minecraftUuid(), name)));
        if (conv != null) {
            final String convId = conv.id();
            items.add(new MapleContextMenu.Item("Report Player", Icons.INFO, true, () -> {
                selectConversation(convId, true);
                rebuildWidgetsSafe();
            }));
        }
        contextMenu.open(mx, my, items, font, width, height);
    }

    private void drawChatsList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        List<ConversationItem> raw = MapleSocialClient.conversations();
        String needle = filterDraft.trim().toLowerCase(Locale.ROOT);
        List<ConversationItem> convs = new ArrayList<>();
        for (ConversationItem c : raw) {
            String name = displayPlayerName(c.peer());
            if (!needle.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(needle)) continue;
            convs.add(c);
        }
        if (convs.isEmpty()) {
            String emptyTitle = needle.isEmpty() ? MapleLanguage.tr("social.emptyChats") : "No matching chats";
            MapleUi.centered(g, font, MapleUi.fitBody(font, emptyTitle, Math.max(40, w - 16)), x + w / 2, y + h / 2 - 10, t.text);
            int by = y + h / 2 + 4;
            for (String line : MapleUi.wrapSmall(font, MapleLanguage.tr("social.emptyChatsBody"), Math.max(40, w - 16), 2)) {
                if (by + 10 > y + h) break;
                MapleUi.centeredSmall(g, font, line, x + w / 2, by, t.muted);
                by += 11;
            }
            return;
        }
        sortConversations(convs);

        int rowH = 35;
        int totalH = convs.size() * rowH;
        float maxScroll = Math.max(0, totalH - h);
        listScrollTarget = Math.max(0, Math.min(maxScroll, listScrollTarget));
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));

        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        for (ConversationItem c : convs) {
            if (ry + rowH >= y && ry <= y + h) {
                PlayerCard p = c.peer();
                String name = displayPlayerName(p);
                boolean active = c.id().equals(selectedConversationId);
                boolean hovered = mx >= x && mx < x + w && my >= Math.max(y, ry) && my < Math.min(y + h, ry + rowH - 3);
                String preview = c.lastMessagePreview() != null && !c.lastMessagePreview().isBlank()
                    ? c.lastMessagePreview() : formatPresenceDetail(c.peerPresence());
                MaplePlayerRow.draw(g, font, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH - 3, null, name,
                    presenceColor(c.peerPresence(), t), p != null && p.mapleVerified(),
                    p != null ? p.rank() : MapleRank.REGULAR, p != null ? p.equippedBadge() : null,
                    preview, Math.max(0, c.unreadCount()), active, hovered, 8, t);

                hitActions.add(new HitAction(x, ry, w, rowH - 3,
                    () -> openConversationById(c.id()),
                    p != null ? () -> openFriendContextMenu(p, c, mx, my) : null));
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
            MapleUi.centered(g, font, MapleLanguage.tr("social.emptyRequests"), x + w / 2, y + h / 2 - 4, t.text);
            return;
        }
        int rowH = 34;
        int totalH = totalRows * rowH + 34;
        float maxScroll = Math.max(0, totalH - h);
        listScrollTarget = Math.max(0, Math.min(maxScroll, listScrollTarget));
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));
        int accentInk = t.light ? t.accent : t.accentLight;

        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        if (!reqs.incoming().isEmpty()) {
            MapleUi.smallText(g, font, "Incoming (" + reqs.incoming().size() + ")", x + 2, ry + 2, accentInk, false);
            ry += 14;
            for (FriendRequestItem r : reqs.incoming()) {
                if (ry + rowH >= y && ry <= y + h) drawQuickIncomingRow(g, r, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH, y, h, mx, my, t);
                ry += rowH;
            }
        }
        if (!reqs.outgoing().isEmpty()) {
            MapleUi.smallText(g, font, "Outgoing (" + reqs.outgoing().size() + ")", x + 2, ry + 4, t.muted, false);
            ry += 16;
            for (FriendRequestItem r : reqs.outgoing()) {
                if (ry + rowH >= y && ry <= y + h) {
                    String name = displayPlayerName(r.player());
                    MaplePanel.card(g, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH - 3, 6, t.cardFill, t.border, 0);
                    int canX = x + w - 52;
                    MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(36, canX - x - 10)), x + 8, ry + 9, t.text, false);
                    Gfx.fillRound(g, canX, ry + 6, 44, 18, 4, t.surfaceHover);
                    MapleUi.centeredSmall(g, font, "Cancel", canX + 22, ry + 11, t.muted);
                    hitActions.add(new HitAction(canX, ry + 6, 44, 18, () -> MapleSocialClient.cancelFriendRequestAsync(r.id()), null));
                }
                ry += rowH;
            }
        }
        canvas.popClip();
        if (maxScroll > 0) MapleUi.scrollbar(g, x + w - 3, y, h, listScroll / maxScroll, (float) h / totalH, t);
    }

    private void drawFindList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        if (searchResults.isEmpty()) {
            MapleUi.centeredSmall(g, font,
                searching ? "Searching Maple players..." : "Search by Minecraft username",
                x + w / 2, y + 22, t.muted);
            return;
        }
        int rowH = 34;
        int totalH = searchResults.size() * rowH;
        float maxScroll = Math.max(0, totalH - h);
        listScrollTarget = Math.max(0, Math.min(maxScroll, listScrollTarget));
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));
        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        for (PlayerCard p : searchResults) {
            if (ry + rowH >= y && ry <= y + h) {
                MaplePanel.card(g, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH - 3, 6, t.cardFill, t.border, p.mapleVerified() ? t.accent : 0);
                String name = displayPlayerName(p);
                int blkX = x + w - 42;
                int dmX = blkX - 28;
                int addX = dmX - 32;
                int nx = x + 8;
                if (p.mapleVerified()) {
                    MapleAssetTextures.drawRankLeaf(g, p.rank(), nx, ry + 9, 11);
                    nx += 14;
                }
                MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(24, addX - nx - 4)), nx, ry + 9, t.text, false);

                Gfx.fillRound(g, addX, ry + 6, 28, 18, 4, t.accent);
                MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.add"), addX + 14, ry + 11, t.onAccent);
                hitActions.add(new HitAction(addX, ry + 6, 28, 18, () -> triggerSendRequest(p.minecraftUuid(), name), null));

                Gfx.fillRound(g, dmX, ry + 6, 24, 18, 4, t.surfaceHover);
                MapleUi.centeredSmall(g, font, "DM", dmX + 12, ry + 11, t.text);
                hitActions.add(new HitAction(dmX, ry + 6, 24, 18, () -> openChatWith(p.minecraftUuid(), name), null));

                Gfx.fillRound(g, blkX, ry + 6, 36, 18, 4, Gfx.withAlpha(t.danger, t.light ? 0x20 : 0x33));
                MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.block"), blkX + 18, ry + 11, t.danger);
                hitActions.add(new HitAction(blkX, ry + 6, 36, 18, () -> triggerBlock(p.minecraftUuid(), name), null));
            }
            ry += rowH;
        }
        canvas.popClip();
        if (maxScroll > 0) MapleUi.scrollbar(g, x + w - 3, y, h, listScroll / maxScroll, (float) h / totalH, t);
    }

    private void drawBlockedList(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        List<BlockItem> list = MapleSocialClient.blocks();
        if (list.isEmpty()) {
            MapleUi.centered(g, font, MapleLanguage.tr("social.emptyBlocked"), x + w / 2, y + h / 2 - 4, t.text);
            return;
        }
        int rowH = 34;
        int totalH = list.size() * rowH;
        float maxScroll = Math.max(0, totalH - h);
        listScrollTarget = Math.max(0, Math.min(maxScroll, listScrollTarget));
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));
        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        for (BlockItem b : list) {
            if (ry + rowH >= y && ry <= y + h) {
                MaplePanel.card(g, x, ry, w - (maxScroll > 0 ? 5 : 0), rowH - 3, 6, t.cardFill, t.border, 0);
                String name = displayPlayerName(b.player());
                int unblkX = x + w - 58;
                MapleUi.text(g, font, MapleUi.fitBody(font, name, Math.max(36, unblkX - x - 10)), x + 8, ry + 9, t.text, false);
                Gfx.fillRound(g, unblkX, ry + 6, 52, 18, 4, t.surfaceHover);
                MapleUi.centeredSmall(g, font, MapleLanguage.tr("social.unblock"), unblkX + 26, ry + 11, t.text);
                hitActions.add(new HitAction(unblkX, ry + 6, 52, 18, () -> MapleSocialClient.unblockPlayerAsync(b.blockedUuid()), null));
            }
            ry += rowH;
        }
        canvas.popClip();
    }

    private void drawPrivacyPanel(GuiGraphics g, McCanvas canvas, int x, int y, int w, int h, int mx, int my, MapleTheme t) {
        PrivacySettings p = MapleSocialClient.privacy();
        int accentInk = t.light ? t.accent : t.accentLight;
        String[][] rows = {
            {MapleLanguage.tr("social.privacy.friendRequests"), p.friendRequestsPolicy(), "fr"},
            {MapleLanguage.tr("social.privacy.presence"), p.presencePolicy(), "pr"},
            {MapleLanguage.tr("social.privacy.dm"), p.dmPolicy(), "dm"}
        };
        int totalH = rows.length * 38 - 4;
        float maxScroll = Math.max(0, totalH - h);
        listScrollTarget = Math.max(0, Math.min(maxScroll, listScrollTarget));
        listScroll = Math.max(0, Math.min(maxScroll, listScroll));
        int right = x + w, top = y;
        if (maxScroll > 0) w -= 5;
        canvas.pushClip(x, y, w, h);
        int ry = y - Math.round(listScroll);
        for (String[] row : rows) {
            MaplePanel.card(g, x, ry, w, 34, 6, t.cardFill, t.border, 0);
            String nice = switch (row[1]) {
                case "everyone" -> "Everyone";
                case "friends_of_friends" -> "Friends of friends";
                case "friends" -> "Friends only";
                case "nobody" -> "Nobody";
                default -> row[1];
            };
            int pillW = Math.min(Math.max(70, MapleUi.smallWidth(font, nice) + 16), Math.max(60, w / 2));
            int pillX = x + w - pillW - 8;
            MapleUi.text(g, font, MapleUi.fitBody(font, row[0], Math.max(24, pillX - x - 14)), x + 8, ry + 12, t.text, false);
            boolean hovered = mx >= pillX && mx < pillX + pillW && my >= ry + 8 && my < ry + 26;
            Gfx.fillRound(g, pillX, ry + 8, pillW, 18, 5, hovered ? t.cardSelected : t.accentGlow);
            Gfx.strokeRound(g, pillX, ry + 8, pillW, 18, 5, 0.5f, accentInk);
            MapleUi.centeredSmall(g, font, MapleUi.fitSmall(font, nice, Math.max(24, pillW - 8)), pillX + pillW / 2, ry + 13, accentInk);
            String kind = row[2];
            hitActions.add(new HitAction(pillX, ry + 8, pillW, 18, () -> cyclePrivacy(kind, p), null));
            ry += 38;
        }
        canvas.popClip();
        if (maxScroll > 0) MapleUi.scrollbar(g, right - 3, top, h, listScroll / maxScroll, (float) h / totalH, t);
    }

    private void drawConversationsPanel(GuiGraphics g, McCanvas canvas, int mx, int my, MapleTheme t) {
        MenuLayout.Rect win = layout.chatWindow;
        MaplePanel.floating(g, win.x(), win.y(), win.w(), win.h(), 12, t);
        int accentInk = t.light ? t.accent : t.accentLight;

        if (selectedConversationId == null) {
            drawRecentConversationsEmpty(g, win, t);
            return;
        }

        ConversationItem conv = findConversation(selectedConversationId);
        MenuLayout.Rect ch = layout.chatHeader;
        String peerName = peerName(conv);
        int startX = layout.split ? ch.x() : ch.x() + 50;
        int dot = conv != null ? presenceColor(conv.peerPresence(), t) : t.statusOffline;
        MapleAvatar.drawWithStatus(g, null, peerName, startX, ch.y() + 4, 20, dot, t);

        int textStart = startX + 26;
        boolean verified = conv != null && conv.peer() != null && conv.peer().mapleVerified();
        if (verified) {
            MapleAssetTextures.drawRankLeaf(g, conv.peer().rank(), textStart, ch.y() + 4, 11);
            textStart += 14;
        }
        int actionReserve = 104;
        MapleBadge peerBadge = conv != null && conv.peer() != null ? conv.peer().equippedBadge() : null;
        boolean showBadge = peerBadge != null && !peerBadge.isRankOnly() && peerBadge.label() != null && !peerBadge.label().isEmpty();
        int badgeReserve = showBadge ? 48 : 0;
        String fittedPeer = MapleUi.fitBody(font, peerName, Math.max(32, ch.right() - actionReserve - textStart - badgeReserve));
        MapleUi.text(g, font, fittedPeer, textStart, ch.y() + 4, t.text, false);
        if (showBadge) {
            int bx = textStart + MapleUi.bodyWidth(font, fittedPeer) + 4;
            MapleBadgePill.drawTag(g, font, peerBadge.label(), peerBadge.color().argb(), bx, ch.y() + 3, 11,
                Math.max(0, ch.right() - actionReserve - bx));
        }
        MapleUi.smallText(g, font, MapleUi.fitSmall(font, formatPresenceDetail(conv != null ? conv.peerPresence() : null), Math.max(32, ch.right() - actionReserve - (startX + 26))),
            startX + 26, ch.y() + 16, t.muted, false);

        MaplePanel.divider(g, ch.x(), ch.bottom() + 1, ch.w(), t);

        if (reportMode && conv != null) {
            int formX = ch.x();
            int formW = ch.w();
            int formY = ch.bottom() + 12;
            MapleUi.text(g, font, "Report " + peerName, formX, formY + 2, t.text, false);
            MapleUi.smallText(g, font, "Reason (4-1000 chars):", formX, formY + 44, t.muted, false);
            MapleTextField.drawChrome(g, formX, formY + 56, formW, 22, 6,
                reportReasonBox != null && reportReasonBox.isFocused(), t);
            return;
        }

        // Quick switcher strip for recent/active conversations
        drawRecentSwitcherStrip(g, mx, my, t);

        // DM message timeline
        MessagesPage page = MapleSocialClient.messagesFor(selectedConversationId);
        List<DmMessageItem> msgs = page != null ? page.messages() : List.of();
        int msgX = layout.chatFeed.x();
        int msgW = layout.chatFeed.w();

        if (msgs.isEmpty()) {
            MapleUi.centered(g, font, MapleUi.fitBody(font, "Start of your private DM with " + peerName, Math.max(40, msgW - 12)),
                msgX + msgW / 2, feedTopY + feedHeight / 2 - 8, t.text);
            int ey = feedTopY + feedHeight / 2 + 6;
            for (String line : MapleUi.wrapSmall(font, "Write the first message below", Math.max(40, msgW - 12), 2)) {
                if (ey + 10 > feedTopY + feedHeight) break;
                MapleUi.centeredSmall(g, font, line, msgX + msgW / 2, ey, t.muted);
                ey += 11;
            }
        } else {
            String selfUuid = MapleSocialClient.selfUuidNormalized();
            int totalH = 0;
            List<List<String>> wrappedLines = new ArrayList<>(msgs.size());
            int maxTextW = Math.max(60, msgW - 40);
            for (DmMessageItem m : msgs) {
                List<String> lines = MapleUi.wrapSmall(font, m.body(), maxTextW, 12);
                if (lines.isEmpty()) lines = List.of("");
                wrappedLines.add(lines);
                totalH += 15 + lines.size() * 11 + 8;
            }
            float maxScroll = Math.max(0, totalH - feedHeight);
            chatScrollTarget = Math.max(0, Math.min(maxScroll, chatScrollTarget));
            chatScrollBottomOffset = Math.max(0, Math.min(maxScroll, chatScrollBottomOffset));

            canvas.pushClip(msgX, feedTopY, msgW, feedHeight);
            int curY = feedTopY + Math.max(0, feedHeight - totalH) - Math.round(maxScroll - chatScrollBottomOffset);
            for (int i = 0; i < msgs.size(); i++) {
                DmMessageItem m = msgs.get(i);
                List<String> lines = wrappedLines.get(i);
                int boxH = 15 + lines.size() * 11 + 5;
                if (curY + boxH >= feedTopY && curY <= feedTopY + feedHeight) {
                    boolean mine = !selfUuid.isEmpty() && selfUuid.equals(m.senderUuid());
                    int boxW = Math.min(msgW - 20, Math.max(96, maxLineWidth(lines) + 28));
                    int bx = mine ? (msgX + msgW - 6 - boxW) : msgX;
                    int bubbleFill = mine ? t.cardSelected : t.cardFill;
                    int bubbleEdge = mine ? Gfx.withAlpha(t.accent, 0x80) : t.elevatedBorder;
                    MaplePanel.card(g, bx, curY, boxW, boxH, 7, bubbleFill, bubbleEdge, mine ? accentInk : 0);
                    String who = mine ? "You" : peerName;
                    MapleUi.smallText(g, font, who, bx + 8, curY + 4, mine ? accentInk : t.muted, false);
                    String hhmm = formatTimeShort(m.createdAtIso());
                    if (!hhmm.isEmpty()) MapleUi.rightSmall(g, font, hhmm, bx + boxW - 7, curY + 4, t.muted);
                    int ly = curY + 15;
                    for (String line : lines) {
                        MapleUi.smallText(g, font, line, bx + 8, ly, t.text, false);
                        ly += 11;
                    }
                }
                curY += boxH + 4;
            }
            canvas.popClip();
            if (maxScroll > 0) {
                float thumbPos = (maxScroll - chatScrollBottomOffset) / maxScroll;
                MapleUi.scrollbar(g, win.right() - 5, feedTopY, feedHeight, thumbPos, (float) feedHeight / totalH, t);
            }
        }

        // Composer chrome
        if (conv != null && !conv.canSendDirectMessage()) {
            String reason = conv.dmDisabledReason() != null && !conv.dmDisabledReason().isBlank()
                ? conv.dmDisabledReason() : "Direct messages unavailable";
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, reason, win.w() - 16), layout.chatComposer.x(), layout.chatComposer.y() - 12, t.danger, false);
        }
        MapleTextField.drawChrome(g, layout.chatComposer.x(), layout.chatComposer.y(), layout.chatComposer.w(), layout.chatComposer.h(),
            6, chatBox != null && chatBox.isFocused(), t);
    }

    private void drawRecentSwitcherStrip(GuiGraphics g, int mx, int my, MapleTheme t) {
        MenuLayout.Rect strip = layout.recentStrip;
        if (strip == null || strip.h() <= 6) return;
        List<ConversationItem> convs = new ArrayList<>(MapleSocialClient.conversations());
        if (convs.isEmpty()) return;
        sortConversations(convs);
        int x = strip.x();
        int shown = 0;
        for (ConversationItem c : convs) {
            if (shown >= 4) break;
            String name = displayPlayerName(c.peer());
            int chipW = Math.min(110, MapleUi.smallWidth(font, name) + (c.unreadCount() > 0 ? 32 : 18));
            if (x + chipW > strip.right()) break;
            boolean sel = c.id().equals(selectedConversationId);
            boolean hover = mx >= x && mx < x + chipW && my >= strip.y() + 2 && my < strip.bottom() - 2;
            MapleTab.draw(g, font, x, strip.y() + 2, chipW, strip.h() - 4, name, sel, hover, c.unreadCount() > 0, t);
            String id = c.id();
            hitActions.add(new HitAction(x, strip.y() + 2, chipW, strip.h() - 4, () -> openConversationById(id), null));
            x += chipW + 4;
            shown++;
        }
    }

    private void drawRecentConversationsEmpty(GuiGraphics g, MenuLayout.Rect win, MapleTheme t) {
        int cx = win.x() + win.w() / 2;
        int iconSize = Math.min(38, Math.max(24, win.h() / 6));
        int topY = win.y() + 26;
        MapleAssetTextures.drawEmptySocial(g, cx - iconSize / 2, topY, iconSize, iconSize);
        MapleUi.centered(g, font, "1-to-1 Private Conversations", cx, topY + iconSize + 10, t.text);
        MapleUi.centeredSmall(g, font, "Choose a friend on the left or pick a recent thread below.", cx, topY + iconSize + 24, t.muted);

        List<ConversationItem> convs = MapleSocialClient.conversations();
        int cy = topY + iconSize + 44;
        for (ConversationItem c : convs) {
            if (cy + 34 > win.bottom() - 10) break;
            String name = displayPlayerName(c.peer());
            PlayerCard p = c.peer();
            String preview = c.lastMessagePreview() != null ? c.lastMessagePreview() : formatPresenceDetail(c.peerPresence());
            MaplePlayerRow.draw(g, font, win.x() + 14, cy, win.w() - 28, 30, null, name,
                presenceColor(c.peerPresence(), t), p != null && p.mapleVerified(),
                p != null ? p.rank() : MapleRank.REGULAR, p != null ? p.equippedBadge() : null,
                preview, Math.max(0, c.unreadCount()), false, false, 8, t);
            String convId = c.id();
            hitActions.add(new HitAction(win.x() + 14, cy, win.w() - 28, 30, () -> openConversationById(convId), null));
            cy += 34;
        }
    }

    @Override
    protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (contextMenu.isOpen()) {
            return contextMenu.mouseClicked(mx, my, event.button());
        }
        if (statusDropdownOpen) {
            if (event.button() == 0 && statusDropdownRect != null && statusDropdownRect.contains(mx, my)) {
                String[] statuses = {"online", "away", "idle", "dnd", "offline"};
                int rowH = 20;
                int idx = ((int) my - (statusDropdownRect.y() + 4)) / rowH;
                if (idx >= 0 && idx < statuses.length) {
                    MapleSocialClient.setSelfStatusAsync(statuses[idx]);
                }
            }
            statusDropdownOpen = false;
            return true;
        }
        if (event.button() == 1) {
            for (int i = hitActions.size() - 1; i >= 0; i--) {
                HitAction h = hitActions.get(i);
                if (h.hit(mx, my) && h.rightAction != null) {
                    h.rightAction.run();
                    return true;
                }
            }
            return true;
        }
        if (event.button() == 0) {
            if (super.onMouseClicked(event, doubleClick)) return true;
            for (int i = hitActions.size() - 1; i >= 0; i--) {
                HitAction h = hitActions.get(i);
                if (h.hit(mx, my) && h.action != null) {
                    h.action.run();
                    return true;
                }
            }
        }
        return super.onMouseClicked(event, doubleClick);
    }

    @Override
    protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (layout != null && layout.chatWindow.contains(x, y) && y >= feedTopY && y < feedTopY + feedHeight) {
            chatScrollTarget = Math.max(0f, chatScrollTarget + (float) (v * 20.0));
            return true;
        }
        if (layout != null && layout.friendsList.contains(x, y)) {
            listScrollTarget = Math.max(0f, listScrollTarget - (float) (v * 18.0));
            return true;
        }
        return super.onMouseScrolled(x, y, h, v);
    }

    @Override
    protected boolean onKeyPressed(KeyEvent event) {
        int key = event.key();
        if (contextMenu.isOpen() && contextMenu.keyPressed(key)) return true;
        if (key == Keys.ESCAPE) {
            if (contextMenu.isOpen()) { contextMenu.close(); return true; }
            if (statusDropdownOpen) { statusDropdownOpen = false; return true; }
            if (reportMode) { reportMode = false; rebuildWidgetsSafe(); return true; }
            if (chatBox != null && chatBox.isFocused()) { chatBox.setFocused(false); return true; }
            if (filterBox != null && filterBox.isFocused()) { filterBox.setFocused(false); return true; }
            if (!layout.split && selectedConversationId != null) {
                selectConversation(null, false);
                rebuildWidgetsSafe();
                return true;
            }
        }
        if (key == 257 || key == 335) {
            if (chatBox != null && chatBox.isFocused()) { triggerSendDm(); return true; }
            if (filterBox != null && filterBox.isFocused() && activeSubTab == SubTab.FIND) { triggerSearch(); return true; }
        }
        return super.onKeyPressed(event);
    }

    // ---- Action Handlers ----------------------------------------------------------------------------------------------

    private boolean canLoadOlderPage(String conversationId, MessagesPage page) {
        return !reportMode
            && conversationId != null
            && !conversationId.isBlank()
            && page != null
            && conversationId.equals(page.conversationId())
            && page.hasMore()
            && page.prevCursor() != null
            && !page.prevCursor().isBlank();
    }

    private boolean isLoadingOlder(String conversationId, String previousCursor) {
        return conversationId != null
            && previousCursor != null
            && (conversationId + "|" + previousCursor).equals(loadingOlderKey);
    }

    private void runOnUi(Runnable task) {
        Minecraft mc = this.minecraft;
        if (mc != null && !mc.isSameThread()) {
            mc.execute(task);
        } else {
            task.run();
        }
    }

    private void selectConversation(String conversationId, boolean nextReportMode) {
        String normalizedNext = (conversationId != null && !conversationId.isBlank()) ? conversationId : null;
        boolean changed = !java.util.Objects.equals(this.selectedConversationId, normalizedNext);
        if (changed) {
            this.conversationSelectionEpoch++;
            this.chatScrollBottomOffset = chatScrollTarget = 0f;
            this.loadingOlderKey = null;
        }
        this.selectedConversationId = normalizedNext;
        this.reportMode = normalizedNext != null && nextReportMode;
        if (MapleSocialClient.isSignedIn()) {
            MapleSocialClient.setSocialScreenState(true, normalizedNext);
        }
    }

    private void triggerLoadOlderMessages(String conversationId, String previousCursor) {
        if (conversationId == null || conversationId.isBlank()
            || previousCursor == null || previousCursor.isBlank()) {
            return;
        }
        if (!conversationId.equals(selectedConversationId)) {
            return;
        }
        MessagesPage latestPage = MapleSocialClient.messagesFor(conversationId);
        if (latestPage == null
            || !conversationId.equals(latestPage.conversationId())
            || !previousCursor.equals(latestPage.prevCursor())) {
            return;
        }
        final String requestKey = conversationId + "|" + previousCursor;
        if (requestKey.equals(loadingOlderKey)) {
            return;
        }
        final long requestEpoch = conversationSelectionEpoch;
        loadingOlderKey = requestKey;
        rebuildWidgetsSafe();
        MapleSocialClient.loadMessagesAsync(conversationId, previousCursor, null, 50)
            .thenAccept(res -> runOnUi(() -> {
                if (requestKey.equals(loadingOlderKey)) {
                    loadingOlderKey = null;
                }
                if (conversationSelectionEpoch != requestEpoch || !conversationId.equals(selectedConversationId)) {
                    return;
                }
                if (!res.ok()) {
                    setBanner(res.errorMessage(), true);
                } else if (statusIsError) {
                    setBanner(null, false);
                }
                pendingRebuild = true;
            }));
    }

    private void openConversationById(String convId) {
        if (convId == null || convId.isBlank()) return;
        final long requestEpoch = ++conversationSelectionEpoch;
        this.selectedConversationId = convId;
        this.reportMode = false;
        this.chatScrollBottomOffset = chatScrollTarget = 0f;
        this.loadingOlderKey = null;
        MapleSocialClient.setSocialScreenState(true, convId);
        MapleSocialClient.loadMessagesAsync(convId, null, null, 50)
            .thenAccept(res -> runOnUi(() -> {
                if (conversationSelectionEpoch != requestEpoch || !convId.equals(selectedConversationId)) {
                    return;
                }
                if (!res.ok()) {
                    setBanner(res.errorMessage(), true);
                    pendingRebuild = true;
                }
            }));
        rebuildWidgetsSafe();
    }

    private void triggerRefresh() {
        setBanner("Syncing social state...", false);
        MapleSocialClient.refreshAllAsync().thenAccept(res -> runOnUi(() -> {
            if (res.ok()) setBanner("Synced.", false);
            else setBanner(res.errorMessage(), true);
        }));
    }

    private void triggerSearch() {
        String q = searchQueryDraft.trim();
        if (q.length() < 2) {
            setBanner("Enter at least 2 characters to search.", true);
            return;
        }
        searching = true;
        rebuildWidgetsSafe();
        MapleSocialClient.searchPlayersAsync(q, 20).thenAccept(res -> runOnUi(() -> {
            searching = false;
            if (res.ok()) {
                searchResults = res.data();
                if (searchResults.isEmpty()) setBanner("No verified Maple players matched.", false);
                else setBanner(null, false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        }));
    }

    private void triggerSendRequest(String uuid, String username) {
        MapleSocialClient.sendFriendRequestAsync(uuid, username).thenAccept(res -> runOnUi(() -> {
            if (res.ok()) {
                String msg = "accepted_mutual".equals(res.data())
                    ? "Mutual request accepted! Now friends."
                    : "Friend request sent to " + username + ".";
                setBanner(msg, false);
            } else if (res.error() != null && res.error().isFriendLimitReached()) {
                Integer lim = MapleSocialClient.friendLimit().limit();
                setBanner(MapleLanguage.fmt("social.limitReachedUpgrade", lim != null ? lim : 100), true);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        }));
    }

    private void triggerAcceptRequest(String requestId) {
        MapleSocialClient.acceptFriendRequestAsync(requestId).thenAccept(res -> runOnUi(() -> {
            if (res.ok()) {
                setBanner(null, false);
            } else if (res.error() != null && res.error().isFriendLimitReached()) {
                Integer lim = MapleSocialClient.friendLimit().limit();
                setBanner(MapleLanguage.fmt("social.limitReachedUpgrade", lim != null ? lim : 100), true);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        }));
    }

    private void openChatWith(String peerUuid, String peerUsername) {
        ConversationItem existing = findConversationByPeer(peerUuid);
        if (existing != null) {
            openConversationById(existing.id());
            return;
        }
        final long requestEpoch = ++conversationSelectionEpoch;
        MapleSocialClient.openConversationAsync(peerUuid, peerUsername).thenAccept(res -> runOnUi(() -> {
            if (conversationSelectionEpoch != requestEpoch) {
                return;
            }
            if (res.ok()) {
                final String convId = res.data().id();
                selectConversation(convId, false);
                final long loadedEpoch = conversationSelectionEpoch;
                MapleSocialClient.loadMessagesAsync(convId, null, null, 50)
                    .thenAccept(loadRes -> runOnUi(() -> {
                        if (conversationSelectionEpoch == loadedEpoch && convId.equals(selectedConversationId) && !loadRes.ok()) {
                            setBanner(loadRes.errorMessage(), true);
                            pendingRebuild = true;
                        }
                    }));
                setBanner(null, false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        }));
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
        final String convId = selectedConversationId;
        final long requestEpoch = conversationSelectionEpoch;
        MapleSocialClient.sendMessageAsync(convId, text, nonce).thenAccept(res -> runOnUi(() -> {
            busyAction = false;
            boolean stillSameConversation = conversationSelectionEpoch == requestEpoch
                && convId.equals(selectedConversationId);
            if (res.ok()) {
                if (stillSameConversation) {
                    chatDraft = "";
                    chatScrollBottomOffset = chatScrollTarget = 0f;
                    if (chatBox != null) chatBox.setValue("");
                    setBanner(null, false);
                }
            } else if (stillSameConversation) {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        }));
    }

    private void triggerBlock(String uuid, String name) {
        final String normBlocked = MapleSocialClient.normalizeUuid(uuid);
        MapleSocialClient.blockPlayerAsync(uuid, name, null).thenAccept(res -> runOnUi(() -> {
            if (res.ok()) {
                ConversationItem currentConv = findConversation(selectedConversationId);
                if (currentConv != null && normBlocked.equals(currentConv.peerUuid())) {
                    selectConversation(null, false);
                }
                setBanner("Player blocked.", false);
            } else {
                setBanner(res.errorMessage(), true);
            }
            pendingRebuild = true;
        }));
    }

    private void triggerSubmitReport(ConversationItem conv) {
        String reason = reportReasonDraft.trim();
        if (reason.length() < 4) {
            setBanner("Report reason must be at least 4 characters.", true);
            return;
        }
        String category = REPORT_CATEGORIES[reportCategoryIndex];
        final String convId = conv.id();
        final long requestEpoch = conversationSelectionEpoch;
        MapleSocialClient.submitReportAsync(conv.peerUuid(), category, reason, convId, conv.lastMessageId())
            .thenAccept(res -> runOnUi(() -> {
                boolean stillSameConversation = conversationSelectionEpoch == requestEpoch
                    && convId.equals(selectedConversationId);
                if (res.ok()) {
                    if (stillSameConversation) {
                        reportMode = false;
                        reportReasonDraft = "";
                    }
                    setBanner("Report submitted for Maple staff review.", false);
                } else if (stillSameConversation) {
                    setBanner(res.errorMessage(), true);
                }
                pendingRebuild = true;
            }));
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
        MapleSocialClient.updatePrivacyAsync(fr, pr, dm).thenAccept(res -> runOnUi(() -> {
            if (res.ok()) setBanner("Privacy updated.", false);
            else setBanner(res.errorMessage(), true);
            pendingRebuild = true;
        }));
    }

    private void setBanner(String msg, boolean err) {
        statusBanner = msg;
        statusIsError = err;
    }

    private static void sortConversations(List<ConversationItem> convs) {
        convs.sort((a, b) -> {
            int ua = a.unreadCount() > 0 ? 0 : 1;
            int ub = b.unreadCount() > 0 ? 0 : 1;
            if (ua != ub) return Integer.compare(ua, ub);
            String ta = a.lastMessageAtIso() != null ? a.lastMessageAtIso() : (a.updatedAtIso() != null ? a.updatedAtIso() : "");
            String tb = b.lastMessageAtIso() != null ? b.lastMessageAtIso() : (b.updatedAtIso() != null ? b.updatedAtIso() : "");
            return tb.compareTo(ta);
        });
    }

    private static String displayPlayerName(PlayerCard p) {
        if (p != null && p.username() != null && !p.username().isBlank()) return p.username();
        return "Maple Player";
    }

    private static String peerName(ConversationItem conv) {
        return conv != null && conv.peer() != null && conv.peer().username() != null && !conv.peer().username().isBlank()
            ? conv.peer().username() : "Private DM";
    }

    private static boolean isOnlinePresence(Presence p) {
        return p != null && !p.hidden() && !"offline".equalsIgnoreCase(p.status());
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
        for (String s : lines) max = Math.max(max, MapleUi.smallWidth(font, s));
        return max;
    }

    private void drawStatusDropdown(GuiGraphics g, int mx, int my, MapleTheme t) {
        if (layout == null) return;
        MenuLayout.Rect sc = layout.selfCard;
        String[] statuses = {"online", "away", "idle", "dnd", "offline"};
        int w = 114;
        int rowH = 20;
        int h = statuses.length * rowH + 8;
        int ctrlRight = refreshRect != null ? refreshRect.x() : sc.right();
        int anchorX = ctrlRight - w - 4;
        int anchorY = sc.y() + 26;
        MenuLayout.Rect box = SocialLayout.clampedPopover(anchorX, anchorY, w, h, width, height);
        statusDropdownRect = box;
        MaplePanel.popup(g, box.x(), box.y(), box.w(), box.h(), 8, t);
        String cur = MapleSocialClient.normalizeStatus(MapleSocialClient.selfStatus());
        int ry = box.y() + 4;
        for (String st : statuses) {
            boolean selected = cur.equals(st);
            boolean hovered = mx >= box.x() + 4 && mx < box.right() - 4 && my >= ry && my < ry + rowH;
            if (selected || hovered) {
                Gfx.fillRound(g, box.x() + 4, ry + 1, box.w() - 8, rowH - 2, 5, selected ? t.cardSelected : t.cardHover);
            }
            int col = MapleNavigationBar.statusColor(st, t);
            Gfx.fillRound(g, box.x() + 10, ry + 7, 6, 6, 3f, col);
            MapleUi.smallText(g, font, MapleUi.fitSmall(font, statusLabel(st), box.w() - 26),
                box.x() + 22, ry + 6, selected ? (t.light ? t.accent : t.accentLight) : t.text, false);
            ry += rowH;
        }
    }

    private static String statusLabel(String status) {
        return switch (MapleSocialClient.normalizeStatus(status)) {
            case "away" -> MapleLanguage.tr("social.status.away");
            case "idle" -> MapleLanguage.tr("social.status.idle");
            case "dnd" -> MapleLanguage.tr("social.status.dnd");
            case "offline" -> MapleLanguage.tr("social.status.offline");
            default -> MapleLanguage.tr("social.status.online");
        };
    }

    private static String statusShortLabel(String status) {
        return switch (MapleSocialClient.normalizeStatus(status)) {
            case "away" -> MapleLanguage.tr("social.status.away");
            case "idle" -> MapleLanguage.tr("social.status.idle");
            case "dnd" -> "DND";
            case "offline" -> MapleLanguage.tr("social.status.offline");
            default -> MapleLanguage.tr("social.status.online");
        };
    }

    private static int presenceColor(Presence p, MapleTheme t) {
        if (p == null || p.hidden() || "offline".equalsIgnoreCase(p.status())) return t.statusOffline;
        String st = MapleSocialClient.normalizeStatus(p.status());
        if ("away".equals(st)) return t.statusAway;
        if ("idle".equals(st)) return t.statusIdle;
        if ("dnd".equals(st)) return t.statusDnd;
        if (p.serverAddress() != null && !p.serverAddress().isBlank()) return t.statusPlaying;
        return t.statusOnline;
    }

    private static String formatPresenceDetail(Presence p) {
        if (p == null || p.hidden() || "offline".equalsIgnoreCase(p.status())) return MapleLanguage.tr("social.status.offline");
        String st = MapleSocialClient.normalizeStatus(p.status());
        boolean hasSrv = p.serverAddress() != null && !p.serverAddress().isBlank();
        if ("away".equals(st)) {
            return hasSrv ? "Away \u00b7 " + p.serverAddress() : MapleLanguage.tr("social.status.away");
        }
        if ("idle".equals(st)) {
            return hasSrv ? "Idle \u00b7 " + p.serverAddress() : MapleLanguage.tr("social.status.idle");
        }
        if ("dnd".equals(st)) {
            return hasSrv ? "DND \u00b7 " + p.serverAddress() : MapleLanguage.tr("social.status.dnd");
        }
        if (hasSrv) return "Playing \u00b7 " + p.serverAddress();
        if ("mod".equalsIgnoreCase(p.clientSurface())) return MapleLanguage.tr("social.status.inMenu");
        if ("launcher".equalsIgnoreCase(p.clientSurface())) return "In Launcher";
        return MapleLanguage.tr("social.status.online");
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
