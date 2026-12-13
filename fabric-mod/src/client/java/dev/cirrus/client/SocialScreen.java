package dev.cirrus.client;

import dev.cirrus.client.bridge.MapleBridgeClient;
import dev.cirrus.client.render.McCanvas;
import dev.cirrus.client.ui.CirrusButton;
import dev.cirrus.client.ui.CirrusScreen;
import dev.cirrus.client.ui.CirrusUi;
import dev.cirrus.client.ui.Gfx;
import dev.cirrus.client.ui.Look;
import dev.cirrus.client.ui.TopNavBar;
import dev.cirrus.core.input.Keys;
import dev.cirrus.core.module.ModCategory;
import dev.cirrus.core.module.PlannedCatalog;
import dev.cirrus.core.social.FriendEntry;
import dev.cirrus.core.social.SocialData;
import dev.cirrus.core.theme.CirrusTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * In-game Friends, Online Presence, Friend Requests, and 1-to-1 Direct Chat screen backed by
 * {@link MapleBridgeClient} (`/v1/social/*` over the authenticated loopback Launcher IPC bridge).
 *
 * <p>Displays zero invented data when signed out or unverified (fail-closed).
 */
public final class SocialScreen extends CirrusScreen {
    private enum ViewTab { FRIENDS, REQUESTS, CHAT }

    private record HitRect(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record RowAction(HitRect rect, Runnable action) { }

    private ViewTab activeView = ViewTab.FRIENDS;
    private int px, py, pw, ph, pad, x, w, bodyY, bodyH;
    private EditBox addFriendBox;
    private EditBox chatInputBox;
    private CirrusButton tabFriendsBtn, tabRequestsBtn, tabChatBtn, refreshBtn, addFriendBtn, sendMsgBtn;

    private String statusMessage = "";
    private boolean statusIsError = false;
    private long statusExpiresMs = 0L;
    private boolean busyAction = false;
    private long lastPollCheckMs = 0L;
    private int listScroll = 0;

    private String selectedConvId = null;
    private List<MapleBridgeClient.SocialMessageView> activeMessages = List.of();
    private String activePrevCursor = null;
    private boolean activeHasMore = false;
    private boolean loadingMessages = false;
    private String pendingSendNonce = null;
    private String confirmRemoveUuid = null;

    private final List<RowAction> frameActions = new ArrayList<>();

    public SocialScreen(Screen parent) {
        super(Component.literal("Maple Social"), parent);
    }

    @Override
    protected Tab activeTab() {
        return Tab.FRIENDS;
    }

    @Override
    protected void init() {
        buildHeader();
        int m = compact() ? 8 : 12;
        pw = Math.min(width - m * 2, 760);
        px = (width - pw) / 2;
        py = contentY;
        ph = Math.max(120, contentBottom - py);
        pad = compact() ? 8 : 12;
        x = px + pad;
        w = pw - pad * 2;
        TopNavBar.attach(this, TopNavBar.Tab.SOCIAL, parent, this::addRenderableWidget);

        int tabY = py + pad + 20;
        int tabH = 20;
        int refreshW = 62;
        int availTabW = Math.max(120, w - refreshW - 6);
        int tabW = Math.max(54, (availTabW - 8) / 3);

        tabFriendsBtn = CirrusButton.of(x, tabY, tabW, tabH, Component.literal("Friends"), b -> switchView(ViewTab.FRIENDS));
        tabRequestsBtn = CirrusButton.of(x + tabW + 4, tabY, tabW, tabH, Component.literal("Requests"), b -> switchView(ViewTab.REQUESTS));
        tabChatBtn = CirrusButton.of(x + (tabW + 4) * 2, tabY, tabW, tabH, Component.literal("Chat"), b -> switchView(ViewTab.CHAT));
        refreshBtn = CirrusButton.of(x + w - refreshW, tabY, refreshW, tabH, Component.literal("Refresh"), b -> triggerRefresh());

        addRenderableWidget(tabFriendsBtn);
        addRenderableWidget(tabRequestsBtn);
        addRenderableWidget(tabChatBtn);
        addRenderableWidget(refreshBtn);

        int inputY = tabY + tabH + 8;
        int addW = 72;
        addFriendBox = new EditBox(font, x + 8, inputY + 5, Math.max(40, w - addW - 22), 10, Component.literal("Add Maple friend"));
        addFriendBox.setBordered(false);
        addFriendBox.setTextShadow(false);
        addFriendBox.setMaxLength(36);
        addFriendBox.setHint(CirrusUi.small("Username or UUID to add friend..."));
        addFriendBox.addFormatter((value, cursor) -> CirrusUi.formatSearch(value));
        addRenderableWidget(addFriendBox);

        addFriendBtn = CirrusButton.primary(x + w - addW, inputY, addW, 20, Component.literal("Add"), b -> submitAddFriend());
        addRenderableWidget(addFriendBtn);

        bodyY = inputY + 28;
        bodyH = Math.max(60, py + ph - pad - bodyY);

        int leftW = Math.max(120, Math.min(200, w / 3));
        int rightX = x + leftW + 10;
        int rightW = Math.max(80, w - leftW - 10);
        int sendW = 54;
        int compY = py + ph - pad - 20;
        chatInputBox = new EditBox(font, rightX + 8, compY + 5, Math.max(30, rightW - sendW - 20), 10, Component.literal("Direct message"));
        chatInputBox.setBordered(false);
        chatInputBox.setTextShadow(false);
        chatInputBox.setMaxLength(1000);
        chatInputBox.setHint(CirrusUi.small("Message friend..."));
        chatInputBox.addFormatter((value, cursor) -> CirrusUi.formatSearch(value));
        addRenderableWidget(chatInputBox);

        sendMsgBtn = CirrusButton.primary(rightX + rightW - sendW, compY, sendW, 20, Component.literal("Send"), b -> submitSendMessage());
        addRenderableWidget(sendMsgBtn);

        syncWidgetVisibility();
        if (MapleBridgeClient.currentSession().signedIn() && MapleBridgeClient.currentSession().verifiedPlayer()) {
            triggerRefresh();
        }
    }

    private void switchView(ViewTab next) {
        activeView = next;
        listScroll = 0;
        confirmRemoveUuid = null;
        syncWidgetVisibility();
        if (next == ViewTab.CHAT && selectedConvId != null) {
            loadConversationMessages(selectedConvId, null);
        }
    }

    private void syncWidgetVisibility() {
        boolean signedIn = MapleBridgeClient.currentSession().signedIn()
            && MapleBridgeClient.currentSession().verifiedPlayer();
        tabFriendsBtn.visible = signedIn;
        tabFriendsBtn.active = signedIn;
        tabRequestsBtn.visible = signedIn;
        tabRequestsBtn.active = signedIn;
        tabChatBtn.visible = signedIn;
        tabChatBtn.active = signedIn;
        refreshBtn.visible = signedIn;
        refreshBtn.active = signedIn && !busyAction;

        boolean showAdd = signedIn && activeView == ViewTab.FRIENDS;
        addFriendBox.visible = showAdd;
        addFriendBox.active = showAdd;
        addFriendBtn.visible = showAdd;
        addFriendBtn.active = showAdd && !busyAction;
        if (!showAdd && addFriendBox.isFocused()) addFriendBox.setFocused(false);

        MapleBridgeClient.SocialConversationView selectedConv = selectedConversation();
        boolean canCompose = signedIn && activeView == ViewTab.CHAT
            && selectedConv != null && selectedConv.canSendDirectMessage();
        chatInputBox.visible = signedIn && activeView == ViewTab.CHAT && selectedConv != null;
        chatInputBox.active = canCompose;
        sendMsgBtn.visible = chatInputBox.visible;
        sendMsgBtn.active = canCompose && !busyAction;
        if (!canCompose && chatInputBox.isFocused()) chatInputBox.setFocused(false);

        MapleBridgeClient.SocialSnapshot snap = MapleBridgeClient.currentSocial();
        tabFriendsBtn.setMessage(Component.literal("Friends (" + snap.friends().size() + ")"));
        int reqCount = snap.incomingRequests().size() + snap.outgoingRequests().size();
        tabRequestsBtn.setMessage(Component.literal(reqCount > 0 ? "Requests (" + reqCount + ")" : "Requests"));
        tabChatBtn.setMessage(Component.literal(snap.unreadMessagesCount() > 0 ? "Chat (" + snap.unreadMessagesCount() + ")" : "Chat"));
    }

    private void setFeedback(String msg, boolean error) {
        statusMessage = msg == null ? "" : msg;
        statusIsError = error;
        statusExpiresMs = System.currentTimeMillis() + 5000L;
    }

    private void triggerRefresh() {
        if (busyAction) return;
        busyAction = true;
        MapleBridgeClient.refreshSocialAsync().whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
            busyAction = false;
            if (err != null) {
                setFeedback("Could not reach Maple social service.", true);
            } else if (!res.ok()) {
                setFeedback(res.errorMessage(), true);
            } else {
                ensureSelectedConversation();
                if (activeView == ViewTab.CHAT && selectedConvId != null) {
                    loadConversationMessages(selectedConvId, null);
                }
            }
            syncWidgetVisibility();
        }));
    }

    private void submitAddFriend() {
        String target = addFriendBox.getValue().trim();
        if (target.isEmpty() || busyAction) return;
        busyAction = true;
        syncWidgetVisibility();
        MapleBridgeClient.sendFriendRequestAsync(target).whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
            busyAction = false;
            if (err != null || res == null) {
                setFeedback("Could not send friend request.", true);
            } else if (!res.ok()) {
                setFeedback(res.errorMessage(), true);
            } else {
                addFriendBox.setValue("");
                setFeedback(res.data(), false);
            }
            syncWidgetVisibility();
        }));
    }

    private void openChatWithPeer(String peerUuid) {
        if (busyAction) return;
        busyAction = true;
        syncWidgetVisibility();
        MapleBridgeClient.openConversationAsync(peerUuid).whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
            busyAction = false;
            if (err != null || res == null) {
                setFeedback("Could not open direct message.", true);
            } else if (!res.ok()) {
                setFeedback(res.errorMessage(), true);
            } else {
                selectedConvId = res.data().id();
                activeView = ViewTab.CHAT;
                loadConversationMessages(selectedConvId, null);
            }
            syncWidgetVisibility();
        }));
    }

    private void loadConversationMessages(String conversationId, String beforeCursor) {
        if (conversationId == null || conversationId.isBlank() || loadingMessages) return;
        loadingMessages = true;
        MapleBridgeClient.fetchMessagesAsync(conversationId, beforeCursor, null)
            .whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
                loadingMessages = false;
                if (res != null && res.ok() && res.data() != null && conversationId.equals(selectedConvId)) {
                    MapleBridgeClient.SocialMessagesPageView page = res.data();
                    if (beforeCursor != null && !beforeCursor.isBlank()) {
                        List<MapleBridgeClient.SocialMessageView> merged = new ArrayList<>(page.messages());
                        for (var m : activeMessages) {
                            if (merged.stream().noneMatch(x -> x.id().equals(m.id()))) {
                                merged.add(m);
                            }
                        }
                        activeMessages = List.copyOf(merged);
                    } else {
                        activeMessages = page.messages();
                    }
                    activeHasMore = page.hasMore();
                    activePrevCursor = page.prevCursor();
                    if (!activeMessages.isEmpty()) {
                        String lastId = activeMessages.get(activeMessages.size() - 1).id();
                        MapleBridgeClient.markConversationReadAsync(conversationId, lastId);
                    }
                } else if (res != null && !res.ok()) {
                    setFeedback(res.errorMessage(), true);
                }
                syncWidgetVisibility();
            }));
    }

    private void submitSendMessage() {
        String convId = selectedConvId;
        String text = chatInputBox.getValue().trim();
        if (convId == null || text.isEmpty() || busyAction) return;
        if (pendingSendNonce == null) {
            pendingSendNonce = "mc-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        String nonce = pendingSendNonce;
        busyAction = true;
        syncWidgetVisibility();
        MapleBridgeClient.sendDirectMessageAsync(convId, text, nonce)
            .whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
                busyAction = false;
                if (err != null || res == null) {
                    setFeedback("Could not send message. Try again.", true);
                } else if (!res.ok()) {
                    setFeedback(res.errorMessage(), true);
                } else {
                    pendingSendNonce = null;
                    chatInputBox.setValue("");
                    MapleBridgeClient.SocialMessageView sent = res.data();
                    if (convId.equals(selectedConvId)
                        && activeMessages.stream().noneMatch(m -> m.id().equals(sent.id()))) {
                        List<MapleBridgeClient.SocialMessageView> next = new ArrayList<>(activeMessages);
                        next.add(sent);
                        activeMessages = List.copyOf(next);
                    }
                }
                syncWidgetVisibility();
            }));
    }

    private void ensureSelectedConversation() {
        List<MapleBridgeClient.SocialConversationView> convs = MapleBridgeClient.currentSocial().conversations();
        if (convs.isEmpty()) {
            selectedConvId = null;
            activeMessages = List.of();
            return;
        }
        if (selectedConvId == null || convs.stream().noneMatch(c -> c.id().equals(selectedConvId))) {
            selectedConvId = convs.get(0).id();
            activeMessages = List.of();
        }
    }

    private MapleBridgeClient.SocialConversationView selectedConversation() {
        if (selectedConvId == null) return null;
        for (var c : MapleBridgeClient.currentSocial().conversations()) {
            if (c.id().equals(selectedConvId)) return c;
        }
        return null;
    }

    @Override
    protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, CirrusTheme t) {
        frameActions.clear();
        long now = System.currentTimeMillis();
        if (now - lastPollCheckMs >= 4500L) {
            lastPollCheckMs = now;
            syncWidgetVisibility();
            if (activeView == ViewTab.CHAT && selectedConvId != null && !loadingMessages) {
                loadConversationMessages(selectedConvId, null);
            }
        }

        CirrusUi.panel(g, px, py, pw, ph, 14, t);
        var canvas = McCanvas.of(g);
        CirrusUi.headingText(g, font, "FRIENDS & CHAT", x, py + pad, t.accentLight);
        if (!statusMessage.isEmpty() && now < statusExpiresMs) {
            CirrusUi.rightSmall(g, font, CirrusUi.fitSmall(font, statusMessage, w - 120), x + w, py + pad + 2,
                statusIsError ? 0xFFF87171 : t.good);
        }
        canvas.fill(x, py + pad + 14, x + w, py + pad + 15, t.border);

        MapleBridgeClient.SessionSnapshot sess = MapleBridgeClient.currentSession();
        if (!sess.signedIn() || !sess.verifiedPlayer()) {
            drawSignedOutView(g, canvas, py + pad + 24, t);
            return;
        }

        if (activeView == ViewTab.FRIENDS) {
            CirrusUi.card(g, x, py + pad + 48, w - 78, 20, 6, Look.FIELD,
                addFriendBox.isFocused() ? Gfx.withAlpha(t.accentLight, 0xCC) : t.border);
            drawFriendsTab(g, mx, my, t);
        } else if (activeView == ViewTab.REQUESTS) {
            drawRequestsTab(g, mx, my, t);
        } else {
            drawChatTab(g, mx, my, t);
        }
    }

    private void drawSignedOutView(GuiGraphics g, McCanvas canvas, int startY, CirrusTheme t) {
        var legacyFriends = SocialData.friends();
        if (!legacyFriends.isEmpty()) {
            int y = startY;
            for (FriendEntry f : legacyFriends) {
                if (y + 26 > py + ph - pad) break;
                Gfx.fillRound(g, x, y, w, 24, 6, t.surface);
                int dot = switch (f.presence()) {
                    case ONLINE, IN_GAME -> t.good;
                    case AWAY -> 0xFFE0B000;
                    case OFFLINE -> t.muted;
                };
                Gfx.fillRound(g, x + 9, y + 9, 6, 6, 3, dot);
                CirrusUi.text(g, font, f.name(), x + 24, y + 8, t.text, false);
                if (!f.detail().isEmpty()) CirrusUi.rightSmall(g, font, f.detail(), x + w - 8, y + 9, t.muted);
                y += 28;
            }
            return;
        }

        int y = startY;
        int cardH = 54;
        Gfx.fillRound(g, x, y, w, cardH, 8, t.surface);
        Gfx.fillRound(g, x + 10, y + 12, 8, 8, 4, t.muted);
        CirrusUi.text(g, font, "Sign in with your Maple account in the Launcher", x + 26, y + 10, t.text, false);
        int ty = y + 26;
        for (String line : CirrusUi.wrapSmall(font,
            "Friends, online status, and 1-to-1 private chat sync through your verified Maple account. No offline or simulated friends are shown.",
            w - 20, 2)) {
            CirrusUi.smallText(g, font, line, x + 10, ty, t.muted, false);
            ty += 11;
        }
        y += cardH + 12;
        CirrusUi.text(g, font, "Available When Signed In", x, y, t.text, false);
        y += 16;
        for (PlannedCatalog.Entry e : PlannedCatalog.ENTRIES) {
            if (e.category() != ModCategory.SOCIAL) continue;
            if (y + 30 > py + ph - pad) break;
            Gfx.fillRound(g, x, y, w, 28, 6, t.surface);
            canvas.icon(e.glyph(), x + 8, y + 8, 12, t.muted);
            CirrusUi.text(g, font, e.name(), x + 28, y + 4, t.text, false);
            CirrusUi.smallText(g, font, e.description(), x + 28, y + 16, t.muted, false);
            y += 32;
        }
    }

    private void drawFriendsTab(GuiGraphics g, int mx, int my, CirrusTheme t) {
        List<MapleBridgeClient.SocialFriendView> friends = MapleBridgeClient.currentSocial().friends();
        int rowH = 34;
        int maxScroll = Math.max(0, friends.size() * rowH - bodyH);
        listScroll = Math.max(0, Math.min(listScroll, maxScroll));
        if (friends.isEmpty()) {
            CirrusUi.centeredSmall(g, font, "No friends yet. Enter a Maple username above to send a friend request.",
                x + w / 2, bodyY + 18, t.muted);
            return;
        }
        int y = bodyY - listScroll;
        for (var f : friends) {
            if (y + rowH > bodyY + bodyH) break;
            if (y + rowH - 4 >= bodyY) {
                Gfx.fillRound(g, x, y, w, rowH - 4, 6, t.surface);
                String st = f.presence() != null ? f.presence().status() : "offline";
                int dot = switch (st) {
                    case "online" -> t.good;
                    case "away" -> 0xFFE0B000;
                    default -> t.muted;
                };
                Gfx.fillRound(g, x + 9, y + 12, 6, 6, 3, dot);
                String role = f.player().roleName() != null ? f.player().roleName() : "";
                String badge = f.player().equippedBadgeName() != null ? f.player().equippedBadgeName() : "";
                String meta = badge.isEmpty() ? role : (role.isEmpty() ? badge : role + " • " + badge);
                CirrusUi.text(g, font, CirrusUi.fitBody(font, f.player().username(), w - 230), x + 22, y + 5, t.text, false);
                if (!meta.isEmpty()) {
                    CirrusUi.smallText(g, font, CirrusUi.fitSmall(font, meta, w - 230), x + 22, y + 17, t.muted, false);
                }

                String presText = presenceLabel(f.presence());
                int btnW = 46;
                int remW = 54;
                HitRect chatBtn = new HitRect(x + w - remW - btnW - 10, y + 6, btnW, 18);
                HitRect remBtn = new HitRect(x + w - remW - 6, y + 6, remW, 18);
                CirrusUi.rightSmall(g, font, CirrusUi.fitSmall(font, presText, 110), chatBtn.x() - 8, y + 11,
                    "online".equals(st) ? t.good : ("away".equals(st) ? 0xFFE0B000 : t.muted));

                drawMiniButton(g, chatBtn, "Chat", mx, my, t, true);
                boolean confirming = f.player().minecraftUuid().equals(confirmRemoveUuid);
                drawMiniButton(g, remBtn, confirming ? "Sure?" : "Remove", mx, my, t, false);
                frameActions.add(new RowAction(chatBtn, () -> openChatWithPeer(f.player().minecraftUuid())));
                frameActions.add(new RowAction(remBtn, () -> {
                    String uuid = f.player().minecraftUuid();
                    if (!uuid.equals(confirmRemoveUuid)) {
                        confirmRemoveUuid = uuid;
                        return;
                    }
                    confirmRemoveUuid = null;
                    MapleBridgeClient.removeFriendAsync(uuid).whenComplete((r, e) -> Minecraft.getInstance().execute(() -> {
                        if (r != null && !r.ok()) setFeedback(r.errorMessage(), true);
                        else setFeedback("Friend removed.", false);
                        syncWidgetVisibility();
                    }));
                }));
            }
            y += rowH;
        }
    }

    private void drawRequestsTab(GuiGraphics g, int mx, int my, CirrusTheme t) {
        var snap = MapleBridgeClient.currentSocial();
        int topY = py + pad + 48;
        int availH = py + ph - pad - topY;
        int y = topY - listScroll;
        if (snap.incomingRequests().isEmpty() && snap.outgoingRequests().isEmpty()) {
            CirrusUi.centeredSmall(g, font, "No pending friend requests right now.", x + w / 2, topY + 20, t.muted);
            return;
        }
        if (!snap.incomingRequests().isEmpty()) {
            if (y >= topY) CirrusUi.smallText(g, font, "INCOMING REQUESTS", x, y, t.accentLight, false);
            y += 14;
            for (var req : snap.incomingRequests()) {
                if (y + 30 > topY + availH) break;
                if (y >= topY) {
                    Gfx.fillRound(g, x, y, w, 28, 6, t.surface);
                    CirrusUi.text(g, font, req.player().username(), x + 10, y + 9, t.text, false);
                    HitRect acc = new HitRect(x + w - 110, y + 5, 50, 18);
                    HitRect rej = new HitRect(x + w - 56, y + 5, 50, 18);
                    drawMiniButton(g, acc, "Accept", mx, my, t, true);
                    drawMiniButton(g, rej, "Decline", mx, my, t, false);
                    frameActions.add(new RowAction(acc, () -> MapleBridgeClient.acceptFriendRequestAsync(req.id())
                        .whenComplete((r, e) -> Minecraft.getInstance().execute(() -> {
                            if (r != null && !r.ok()) setFeedback(r.errorMessage(), true);
                            else setFeedback("Accepted " + req.player().username() + ".", false);
                            syncWidgetVisibility();
                        }))));
                    frameActions.add(new RowAction(rej, () -> MapleBridgeClient.rejectFriendRequestAsync(req.id())
                        .whenComplete((r, e) -> Minecraft.getInstance().execute(() -> {
                            if (r != null && !r.ok()) setFeedback(r.errorMessage(), true);
                            else setFeedback("Declined request.", false);
                            syncWidgetVisibility();
                        }))));
                }
                y += 32;
            }
            y += 8;
        }
        if (!snap.outgoingRequests().isEmpty()) {
            if (y >= topY) CirrusUi.smallText(g, font, "SENT REQUESTS", x, y, t.muted, false);
            y += 14;
            for (var req : snap.outgoingRequests()) {
                if (y + 30 > topY + availH) break;
                if (y >= topY) {
                    Gfx.fillRound(g, x, y, w, 28, 6, t.surface);
                    CirrusUi.text(g, font, req.player().username(), x + 10, y + 9, t.text, false);
                    HitRect cancel = new HitRect(x + w - 58, y + 5, 52, 18);
                    drawMiniButton(g, cancel, "Cancel", mx, my, t, false);
                    frameActions.add(new RowAction(cancel, () -> MapleBridgeClient.cancelFriendRequestAsync(req.id())
                        .whenComplete((r, e) -> Minecraft.getInstance().execute(() -> {
                            if (r != null && !r.ok()) setFeedback(r.errorMessage(), true);
                            else setFeedback("Cancelled request.", false);
                            syncWidgetVisibility();
                        }))));
                }
                y += 32;
            }
        }
    }

    private void drawChatTab(GuiGraphics g, int mx, int my, CirrusTheme t) {
        int topY = py + pad + 48;
        int chatH = py + ph - pad - topY;
        var convs = MapleBridgeClient.currentSocial().conversations();
        if (convs.isEmpty()) {
            CirrusUi.centeredSmall(g, font, "No private chats yet. Select a friend and press Chat to start messaging.",
                x + w / 2, topY + 24, t.muted);
            return;
        }
        ensureSelectedConversation();
        int leftW = Math.max(120, Math.min(200, w / 3));
        int rightX = x + leftW + 10;
        int rightW = Math.max(80, w - leftW - 10);

        Gfx.fillRound(g, x, topY, leftW, chatH, 8, t.surface);
        int cy = topY + 6;
        for (var c : convs) {
            if (cy + 30 > topY + chatH) break;
            boolean sel = c.id().equals(selectedConvId);
            HitRect row = new HitRect(x + 4, cy, leftW - 8, 28);
            Gfx.fillRound(g, row.x(), row.y(), row.w(), row.h(), 5, sel ? t.cardHover : (row.contains(mx, my) ? t.cardFill : 0));
            String st = c.peerPresence() != null ? c.peerPresence().status() : "offline";
            int dot = "online".equals(st) ? t.good : ("away".equals(st) ? 0xFFE0B000 : t.muted);
            Gfx.fillRound(g, row.x() + 6, row.y() + 11, 5, 5, 2, dot);
            CirrusUi.text(g, font, CirrusUi.fitBody(font, c.peer().username(), leftW - 42), row.x() + 15, row.y() + 4, t.text, false);
            if (c.unreadCount() > 0) {
                CirrusUi.rightSmall(g, font, String.valueOf(c.unreadCount()), row.x() + row.w() - 5, row.y() + 5, t.accentLight);
            }
            if (c.lastMessagePreview() != null) {
                CirrusUi.smallText(g, font, CirrusUi.fitSmall(font, c.lastMessagePreview(), row.w() - 20), row.x() + 15, row.y() + 16, t.muted, false);
            }
            frameActions.add(new RowAction(row, () -> {
                selectedConvId = c.id();
                activeMessages = List.of();
                loadConversationMessages(c.id(), null);
                syncWidgetVisibility();
            }));
            cy += 30;
        }

        Gfx.fillRound(g, rightX, topY, rightW, chatH - 26, 8, t.surface);
        var selected = selectedConversation();
        if (selected != null) {
            String peerName = selected.peer().username();
            String pres = presenceLabel(selected.peerPresence());
            CirrusUi.text(g, font, peerName, rightX + 8, topY + 6, t.text, false);
            CirrusUi.rightSmall(g, font, pres, rightX + rightW - 8, topY + 7, t.muted);
            if (activeHasMore && activePrevCursor != null) {
                HitRect olderBtn = new HitRect(rightX + (rightW - 88) / 2, topY + 20, 88, 16);
                drawMiniButton(g, olderBtn, "Load older", mx, my, t, false);
                frameActions.add(new RowAction(olderBtn, () -> loadConversationMessages(selected.id(), activePrevCursor)));
            }

            int msgTop = topY + (activeHasMore ? 40 : 22);
            int msgBottom = topY + chatH - 30;
            String selfUuid = MapleBridgeClient.currentSession().minecraftUuid();
            String selfNorm = selfUuid == null ? "" : selfUuid.replace("-", "").toLowerCase(Locale.ROOT);
            int my = msgBottom - 4;
            for (int i = activeMessages.size() - 1; i >= 0; i--) {
                var msg = activeMessages.get(i);
                List<String> lines = CirrusUi.wrapSmall(font, msg.body(), rightW - 24, 5);
                int blockH = 12 + lines.size() * 10 + 6;
                my -= blockH;
                if (my < msgTop) break;
                boolean mine = msg.senderUuid() != null
                    && msg.senderUuid().replace("-", "").toLowerCase(Locale.ROOT).equals(selfNorm);
                Gfx.fillRound(g, rightX + 6, my, rightW - 12, blockH - 3, 5, mine ? Gfx.mix(t.cardHover, t.accentGlow, 0.25f) : t.cardFill);
                CirrusUi.smallText(g, font, mine ? "You" : peerName, rightX + 12, my + 4, mine ? t.accentLight : t.muted, false);
                int ly = my + 14;
                for (String ln : lines) {
                    CirrusUi.smallText(g, font, ln, rightX + 12, ly, t.text, false);
                    ly += 10;
                }
            }

            if (selected.canSendDirectMessage()) {
                CirrusUi.card(g, rightX, py + ph - pad - 20, rightW - 60, 20, 6, Look.FIELD,
                    chatInputBox.isFocused() ? Gfx.withAlpha(t.accentLight, 0xCC) : t.border);
            } else {
                String disabledMsg = selected.dmDisabledReason() != null
                    ? selected.dmDisabledReason()
                    : "Direct messages are unavailable for this player.";
                CirrusUi.smallText(g, font, CirrusUi.fitSmall(font, disabledMsg, rightW), rightX, py + ph - pad - 14, t.muted, false);
            }
        }
    }

    private void drawMiniButton(GuiGraphics g, HitRect r, String label, int mx, int my, CirrusTheme t, boolean primary) {
        boolean hover = r.contains(mx, my);
        int fill = primary ? (hover ? t.accentLight : t.accent) : (hover ? t.cardHover : t.cardFill);
        Gfx.fillRound(g, r.x(), r.y(), r.w(), r.h(), 4, fill);
        Gfx.strokeRound(g, r.x(), r.y(), r.w(), r.h(), 4, 0.5f, t.border);
        int fg = primary ? dev.cirrus.core.render.Colors.onColor(t.accent) : t.text;
        CirrusUi.centeredSmall(g, font, label, r.x() + r.w() / 2, r.y() + 5, fg);
    }

    private static String presenceLabel(MapleBridgeClient.SocialPresenceView p) {
        if (p == null || p.hidden() || p.status() == null || "offline".equals(p.status())) return "Offline";
        if ("away".equals(p.status())) return "Away";
        if (p.serverAddress() != null && !p.serverAddress().isBlank()) return "Playing: " + p.serverAddress();
        if ("launcher".equals(p.clientSurface())) return "In Launcher";
        if ("mod".equals(p.clientSurface())) return "In Minecraft";
        return "Online";
    }

    @Override
    protected boolean onMouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            for (var hit : frameActions) {
                if (hit.rect().contains(event.x(), event.y())) {
                    hit.action().run();
                    return true;
                }
            }
        }
        return super.onMouseClicked(event, doubleClick);
    }

    @Override
    protected boolean onMouseScrolled(double x, double y, double h, double v) {
        if (activeView == ViewTab.FRIENDS || activeView == ViewTab.REQUESTS) {
            listScroll = Math.max(0, listScroll - (int) (v * 28));
            return true;
        }
        return super.onMouseScrolled(x, y, h, v);
    }

    @Override
    protected boolean onKeyPressed(KeyEvent event) {
        if (Keys.isConfirm(event.key())) {
            if (addFriendBox != null && addFriendBox.isFocused()) {
                submitAddFriend();
                return true;
            }
            if (chatInputBox != null && chatInputBox.isFocused()) {
                submitSendMessage();
                return true;
            }
        }
        return super.onKeyPressed(event);
    }
}
