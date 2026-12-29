package dev.mapleclient.client;

import dev.mapleclient.client.bridge.MapleSocialClient;
import dev.mapleclient.core.dashboard.DashboardConfig;
import dev.mapleclient.core.dashboard.MapleDashboard;
import dev.mapleclient.client.ui.*;
import dev.mapleclient.client.nativeui.MapleUiNative;
import dev.mapleclient.core.identity.MaplePlatformState;
import dev.mapleclient.core.module.ModRegistry;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.theme.MapleDashboardDesign;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

/** Home combines a primary destination, quick actions and live session information. */
public final class MapleDashboardScreen extends MapleScreen {
    private int x, y, w, h, mainW, sideX, sideW;
    private java.util.List<DashboardConfig.Partner> featured = java.util.List.of();
    private MapleDashboardDesign.Layout design;
    private String heroDescription;
    private MapleUiNative.Session rustUi;

    public MapleDashboardScreen(Screen parent) { super(Component.literal("Maple Home"), parent); }
    @Override protected Tab activeTab() { return Tab.HOME; }

    @Override protected void init() {
        if (rustUi != null) { rustUi.close(); rustUi = null; }
        buildHeader();
        x = contentX; y = contentY; w = contentW; h = contentBottom - contentY;
        boolean world = minecraft.level != null;
        featured = world ? java.util.List.of() : MapleDashboard.get().partners().stream().limit(2).toList();
        design = MapleDashboardDesign.layout(w, h, featured.size());
        mainW = design.mainWidth();
        sideW = design.sideWidth();
        sideX = x + mainW + MapleDashboardDesign.GAP;
        MapleDashboardDesign.Rect heroAction = design.heroAction();
        String description = MapleDashboardDesign.heroDescription(world);
        heroDescription = MapleUi.fitSmall(font, description,
            heroAction.x() - MapleDashboardDesign.HERO_TEXT_X - MapleDashboardDesign.HERO_BUTTON_RIGHT);
        var snapshot = MaplePlatformState.current();
        String runtimeLabel = dev.mapleclient.core.runtime.RuntimeEnvironment.platformDescriptor().dashboardLabel();
        long enabled = ModRegistry.userVisible().stream().filter(m -> m.enabled(config())).count();
        String account = snapshot.signedIn()
            ? (snapshot.username() == null ? "Connected" : dev.mapleclient.client.mod.PvpHooks.hideName(snapshot.username()))
            : "Sign in via Launcher";
        int unread = snapshot.signedIn() ? MapleSocialClient.totalUnreadMessages() : -1;
        java.util.ArrayList<String> partnerRows = new java.util.ArrayList<>();
        for (var partner : featured) {
            partnerRows.add(partner.name());
            partnerRows.add(partner.description());
        }
        rustUi = MapleUiNative.createDashboard(w, h, (float) minecraft.getWindow().getGuiScale(), world,
            MapleDashboardDesign.heroTitle(world), heroDescription, MapleDashboardDesign.primaryAction(world), runtimeLabel,
            account, (int) enabled, ModRegistry.userVisible().size(), unread, partnerRows,
            MapleDashboardDesign.quickActions(dev.mapleclient.core.runtime.RuntimeEnvironment.platformDescriptor()),
            design.nativeGeometry(), MapleDashboardDesign.palette(theme()));
        if (rustUi != null) return;

        addRenderableWidget(MapleButton.primary(x + heroAction.x(), y + heroAction.y(), heroAction.width(), heroAction.height(),
            Component.literal(world ? "Edit HUD" : "Browse servers"), b -> {
                if (world) minecraft.setScreen(new HudEditorScreen(this));
                else minecraft.setScreen(new JoinMultiplayerScreen(this));
            }));
        java.util.List<MapleDashboardDesign.Action> quickActions =
            MapleDashboardDesign.quickActions(dev.mapleclient.core.runtime.RuntimeEnvironment.platformDescriptor());
        for (int i = 0; i < quickActions.size(); i++) {
            MapleDashboardDesign.Action item = quickActions.get(i);
            MapleDashboardDesign.Rect rect = design.cards().get(i);
            MapleActionCard card = new MapleActionCard(x + rect.x(), y + rect.y(), rect.width(), rect.height(),
                item.icon(), item.title(), item.description(), false, b -> {
                switch (item.id()) {
                    case 2 -> minecraft.setScreen(MapleMenus.mods(this));
                    case 3 -> minecraft.setScreen(new WardrobeScreen(this));
                    case 4 -> minecraft.setScreen(new SocialScreen(this));
                    case 5 -> minecraft.setScreen(new HudEditorScreen(this));
                }
            });
            card.active = item.enabled();
            addRenderableWidget(card);
        }
        for (int i = 0; i < Math.min(featured.size(), design.featuredCards().size()); i++) {
            MapleDashboardDesign.Rect rect = design.featuredCards().get(i);
            if (!rect.visible()) continue;
            DashboardConfig.Partner server = featured.get(i);
            addRenderableWidget(new MapleActionCard(x + rect.x(), y + rect.y(), rect.width(), rect.height(),
                Icons.SERVER, server.name(), server.description(), false, b -> join(server)));
        }
    }

    @Override protected void drawSurfaces(GuiGraphics g, int mx, int my, float delta, MapleTheme t) {
        if (rustUi != null) {
            rustUi.resizeIfNeeded(w, h, (float) minecraft.getWindow().getGuiScale());
            rustUi.frame();
            g.pose().pushMatrix();
            g.pose().translate(contentX, contentY);
            rustUi.draw(g, font, rustUi.render(mx - contentX, my - contentY));
            g.pose().popMatrix();
            return;
        }
        MapleDashboardDesign.Rect hero = design.hero();
        MaplePage.surface(g, x, y, hero.width(), hero.height(), t);
        MapleDashboardDesign.Rect accent = design.heroAccent();
        Gfx.fillRound(g, x + accent.x(), y + accent.y(), accent.width(), accent.height(), 1.5f, t.accent);
        int titleY = y + (hero.height() - 26) / 2;
        MapleDashboardDesign.Rect heroAction = design.heroAction();
        MapleUi.headingText(g, font, MapleDashboardDesign.heroTitle(minecraft.level != null), x + 13, titleY, t.text);
        MapleUi.smallText(g, font, heroDescription,
            x + 13, titleY + 13, t.muted, false);
        MapleDashboardDesign.Rect quick = design.quickHeading();
        MaplePage.section(g, font, x + quick.x(), y + quick.y(), "Quick access", t.onBackdrop);
        MapleDashboardDesign.Rect featuredHeading = design.featuredHeading();
        if (featuredHeading.visible()) MaplePage.section(g, font, x + featuredHeading.x(), y + featuredHeading.y(), "Featured servers", t.onBackdrop);
        MapleDashboardDesign.Rect session = design.session();
        if (!session.visible()) return;
        MaplePage.surface(g, x + session.x(), y + session.y(), session.width(), session.height(), t);
        MapleDashboardDesign.Rect sessionHeading = design.sessionHeading();
        MaplePage.section(g, font, x + sessionHeading.x(), y + sessionHeading.y(), "Session", t);
        MapleDashboardDesign.Rect sessionDivider = design.sessionDivider();
        MaplePanel.divider(g, x + sessionDivider.x(), y + sessionDivider.y(), sessionDivider.width(), t);
        var snap = MaplePlatformState.current();
        long enabled = ModRegistry.userVisible().stream().filter(m -> m.enabled(config())).count();
        sessionRow(g, 0, "Minecraft", dev.mapleclient.core.runtime.RuntimeEnvironment.platformDescriptor().dashboardLabel(), t);
        sessionRow(g, 1, "Modules", enabled + " of " + ModRegistry.userVisible().size() + " enabled", t);
        sessionRow(g, 2, "Maple account", snap.signedIn() ? (snap.username() == null ? "Connected" : dev.mapleclient.client.mod.PvpHooks.hideName(snap.username())) : "Sign in via Launcher", t);
        if (snap.signedIn() && design.sessionRows().get(3).visible())
            sessionRow(g, 3, "Conversations", MapleSocialClient.totalUnreadMessages() + " unread", t);
    }

    private void sessionRow(GuiGraphics g, int index, String label, String value, MapleTheme t) {
        MapleDashboardDesign.Rect rect = design.sessionRows().get(index);
        if (!rect.visible()) return;
        int rowY = y + rect.y();
        MapleUi.smallText(g, font, label, x + rect.x(), rowY, t.muted, false);
        MapleUi.text(g, font, MapleUi.fitBody(font, value, rect.width()), x + rect.x(), rowY + 13, t.text, false);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        if (minecraft.level != null) super.renderBackground(g, mx, my, delta);
        else MapleUi.dashboardBackdrop(g, width, height, theme());
    }

    /** Minecraft's own way to a server, with its own page while connecting and, after a refusal, a button to the server list. Resource packs are asked about, as for a new server. */
    private void join(DashboardConfig.Partner server) {
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(this), minecraft, ServerAddress.parseString(server.address()),
            new ServerData(server.name(), server.address(), ServerData.Type.OTHER), false, null);
    }

    private boolean inRustViewport(double mouseX, double mouseY) {
        return mouseX >= contentX && mouseX < contentX + w && mouseY >= contentY && mouseY < contentBottom;
    }

    private void drainRustActions() {
        if (rustUi == null) return;
        MapleUiNative.Session source = rustUi;
        for (int action; (action = source.pollAction()) >= 0;) {
            switch (action) {
                case 1 -> minecraft.setScreen(minecraft.level == null
                    ? new JoinMultiplayerScreen(this) : new HudEditorScreen(this));
                case 2 -> minecraft.setScreen(MapleMenus.mods(this));
                case 3 -> minecraft.setScreen(new WardrobeScreen(this));
                case 4 -> minecraft.setScreen(new SocialScreen(this));
                case 5 -> minecraft.setScreen(new HudEditorScreen(this));
                case 6, 7 -> { if (action - 6 < featured.size()) join(featured.get(action - 6)); }
                default -> { }
            }
            // A navigation action closes the native session from removed().
            if (rustUi != source) return;
        }
    }

    public boolean usesNativeUi() { return rustUi != null; }

    /** Returns the live primary-action bounds in Minecraft GUI coordinates for game-test input. */
    public int[] primaryActionBounds() {
        if (design == null) return new int[] {0, 0, 0, 0};
        MapleDashboardDesign.Rect rect = design.heroAction();
        return new int[] {contentX + rect.x(), contentY + rect.y(), rect.width(), rect.height()};
    }

    /** Returns the live quick-action card bounds in Minecraft GUI coordinates for game-test input. */
    public int[] quickActionBounds(int index) {
        if (design == null || index < 0 || index >= design.cards().size()) return new int[] {0, 0, 0, 0};
        MapleDashboardDesign.Rect rect = design.cards().get(index);
        return new int[] {contentX + rect.x(), contentY + rect.y(), rect.width(), rect.height()};
    }

    /** Immutable geometry snapshot used by runtime layout parity checks. */
    public MapleDashboardDesign.Layout layoutSnapshot() { return design; }

    @Override protected boolean onMouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (rustUi != null && inRustViewport(event.x(), event.y())) {
            boolean handled = rustUi.mouse(event.x() - contentX, event.y() - contentY, event.button(), true);
            drainRustActions();
            if (handled) return true;
        }
        return super.onMouseClicked(event, doubleClick);
    }

    @Override protected boolean onMouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        if (rustUi != null) {
            boolean handled = rustUi.mouse(event.x() - contentX, event.y() - contentY, event.button(), false);
            drainRustActions();
            if (handled) return true;
        }
        return super.onMouseReleased(event);
    }

    @Override protected boolean onMouseDragged(net.minecraft.client.input.MouseButtonEvent event, double deltaX, double deltaY) {
        if (rustUi != null && inRustViewport(event.x(), event.y())) {
            rustUi.pointerMoved(event.x() - contentX, event.y() - contentY);
            return true;
        }
        return super.onMouseDragged(event, deltaX, deltaY);
    }

    @Override protected boolean onMouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (rustUi != null && inRustViewport(mouseX, mouseY)
            && rustUi.scroll(mouseX - contentX, mouseY - contentY, horizontal, vertical)) return true;
        return super.onMouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override protected boolean onKeyPressed(net.minecraft.client.input.KeyEvent event) {
        if (rustUi != null && rustUi.key(event, true)) {
            drainRustActions();
            return true;
        }
        return super.onKeyPressed(event);
    }

    @Override protected boolean onKeyReleased(net.minecraft.client.input.KeyEvent event) {
        if (rustUi != null && rustUi.key(event, false)) return true;
        return super.onKeyReleased(event);
    }

    @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return rustUi != null && rustUi.compositionCommit(event.codepointAsString()) || super.charTyped(event);
    }

    @Override protected void updateNarrationState(net.minecraft.client.gui.narration.NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (rustUi != null && !rustUi.narration().isBlank()) {
            output.add(net.minecraft.client.gui.narration.NarratedElementType.HINT,
                Component.literal(rustUi.narration()));
        }
    }

    @Override public void removed() {
        if (rustUi != null) { rustUi.close(); rustUi = null; }
        super.removed();
    }
}
