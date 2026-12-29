package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.dashboard.DashboardConfig;
import dev.mapleclient.core.dashboard.MapleDashboard;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.layout.TitleLayout;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.runtime.RuntimeEnvironment;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.Buttons;
import dev.mapleclient.core.ui.NewsTray;
import dev.mapleclient.core.ui.TitleArt;
import dev.mapleclient.core.ui.WelcomePage;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.SettingsScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.options.SkinOptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Maple's title screen on 1.8.9, over Minecraft's own moving background. {@link TitleLayout} and {@link TitleArt} say where everything
 * goes and how it looks, as on newer versions; this class has the pages that 1.8.9 has. It works without Maple's menu engine.
 */
public final class MapleLegacyTitleScreen extends LegacyTitlePage {
    private enum Kind { LARGE, TILE, QUIT, PROFILE }

    private static final class Entry extends Spot {
        final Kind kind;
        final String label;
        final int icon;
        boolean primary, centered;
        /** Shown while the pointer is on it, or null. */
        String tip;

        Entry(Kind kind, Rect place, String label, int icon, Runnable action) {
            super(place, action);
            this.kind = kind;
            this.label = label;
            this.icon = icon;
        }
    }

    /** One for the whole session, so the skin is looked up once. */
    private static LegacyPlayerPreview player;

    private TitleLayout layout;
    private String versions = "";
    private DashboardConfig dashboard;
    private NewsTray news;

    /** What to show instead of a screen that the game is about to open. The first time that is the welcome page. After that, Minecraft's title screen becomes Maple's, or the reverse when the player switched Maple's off. */
    public static Screen replace(Screen next) {
        boolean maple = next instanceof MapleLegacyTitleScreen;
        if (!maple && (next == null || next.getClass() != TitleScreen.class) || MinecraftClient.getInstance().isDemo()) return next;
        MapleConfig config = LegacyModContext.INSTANCE.config();
        if (WelcomePage.wanted(config)) return new MapleLegacyWelcomeScreen();
        boolean wanted = Appearance.titleScreen(config);
        return wanted == maple ? next : wanted ? new MapleLegacyTitleScreen() : new TitleScreen();
    }

    @Override void lay() {
        if (player == null) player = new LegacyPlayerPreview();
        final LegacyCanvas canvas = LegacyCanvas.shared();
        String name = LegacyMods.hideName(client.getSession().getUsername());
        layout = new TitleLayout(width, height, canvas.width(name, TextStyle.BODY), true);
        String version = RuntimeEnvironment.modVersion("maple_core");
        versions = TitleArt.versionLine("?".equals(version) ? RuntimeEnvironment.coreVersion() : version, RuntimeEnvironment.minecraftVersion());

        boolean column = layout.leftPanel == null;
        large(layout.buttons[0], "Singleplayer", Icons.SINGLEPLAYER, true, () -> client.setScreen(new SelectWorldScreen(this))).primary = true;
        large(layout.buttons[1], "Multiplayer", Icons.MULTIPLAYER, true, () -> client.setScreen(new MultiplayerScreen(this)));
        if (!column) {
            large(layout.settings, "Settings", Icons.SETTINGS, true, this::settings);
            large(layout.mods, "Mods", Icons.GRID, true, () -> mods(""));
        }
        large(layout.buttons[2], "Skin Settings", Icons.SKIN, column, () -> client.setScreen(new SkinOptionsScreen(this)));
        large(layout.buttons[3], "Screenshots", Icons.SCREENSHOTS, column, this::screenshots);
        MapleDashboard.refreshOnce();
        dashboard = MapleDashboard.get();
        DashboardConfig.Store store = dashboard.store();
        // Without a store the place is for a page that exists, as on newer versions.
        if (store.enabled()) {
            Entry button = large(layout.buttons[4], store.label(), Icons.STORE, column, () -> LegacyLinks.open(this, store.url()));
            if (!dashboard.storePromos().isEmpty()) button.tip = dashboard.storePromos().get(0).text();
        } else large(layout.buttons[4], "HUD Editor", Icons.HUD, column, () -> client.setScreen(new MapleLegacyHudEditorScreen(this)));

        Entry profile = new Entry(Kind.PROFILE, layout.profile, name, -1, this::home);
        profile.tip = "Maple Home";
        spots.add(profile);
        Rect[] tiles = layout.icons;
        tile(layout.bell, "Announcements", Icons.BELL, this::announcements);
        if (column) tile(tiles[0], "Mods", Icons.GRID, () -> mods(""));
        int next = column ? 1 : 0;
        tile(tiles[next], "Waypoints", Icons.PIN, () -> mods("waypoint_list"));
        tile(tiles[next + 1], "Profiles", Icons.LIST, () -> mods("profiles"));
        tile(tiles[next + 2], "Appearance", Icons.DROPLET, () -> mods("appearance"));
        tile(tiles[next + 3], "Maple Home", Icons.HOME, this::home);
        if (column) tile(tiles[5], "Settings", Icons.SETTINGS, this::settings);
        spots.add(new Entry(Kind.QUIT, layout.quit, "Quit", Icons.CLOSE, client::scheduleStop));
    }

    private Entry large(Rect place, String label, int icon, boolean centered, Runnable action) {
        Entry entry = new Entry(Kind.LARGE, place, label, icon, action);
        entry.centered = centered;
        spots.add(entry);
        return entry;
    }

    private void tile(Rect place, String label, int icon, Runnable action) {
        Entry entry = new Entry(Kind.TILE, place, label, icon, action);
        entry.tip = label;
        spots.add(entry);
    }

    private void announcements() {
        news = new NewsTray(layout.bell.right(), layout.bell.bottom() + 6, width, height, dashboard.news(), LegacyCanvas.shared());
        List<Spot> cards = new ArrayList<Spot>();
        for (int i = 0; i < news.news.size(); i++) {
            String page = news.news.get(i).url();
            cards.add(new Spot(news.cards.get(i), page.isEmpty() ? null : () -> LegacyLinks.open(this, page)));
        }
        open(cards);
    }

    /** The website has answered: its store button belongs on the page. */
    @Override public void tick() {
        if (over == null && dashboard != MapleDashboard.get()) layAgain();
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (over != null && !news.panel.contains(mouseX, mouseY)) open(null);
        else super.mouseClicked(mouseX, mouseY, button);
    }

    private void settings() { client.setScreen(new SettingsScreen(this, client.options)); }
    private void mods(String page) { client.setScreen(new MapleLegacyModsScreen(this, page)); }
    private void home() { client.setScreen(new MapleLegacyDashboardScreen(this)); }

    /** The game opens the folder, as it does for a screenshot's name in the chat. Its way does nothing on many Linux desktops. */
    private void screenshots() {
        File folder = new File(client.runDirectory, "screenshots");
        folder.mkdirs();
        if (LegacyLinks.linux(folder.getAbsolutePath())) return;
        Text link = new LiteralText("");
        link.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, folder.getAbsolutePath()));
        handleTextClick(link);
    }

    @Override public void render(int mouseX, int mouseY, float partialTicks) {
        background(mouseX, mouseY, partialTicks);
        MapleTheme theme = Appearance.theme(LegacyModContext.INSTANCE.config());

        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        int shade = TitleArt.shadeHeight(layout);
        canvas.gradient(0, height - shade, width, shade, 0, TitleArt.SHADE, false);
        TitleArt.bar(canvas, layout, theme);
        float leaf = TitleArt.leaf(layout);
        Rect mark = layout.logoMark;
        canvas.texture(LegacyCanvas.MARK_HANDLE, mark.x() + (mark.w() - leaf) / 2, mark.y() + (mark.h() - leaf) / 2, leaf, leaf, 0xFFFFFFFF);
        TitleArt.headings(canvas, canvas, layout);
        Buttons.State[] states = states(mouseX, mouseY);
        for (int i = 0; i < states.length; i++) draw(canvas, (Entry) spots.get(i), states[i], theme);
        TitleArt.version(canvas, canvas, layout, versions);
        canvas.end();

        Rect face = face();
        player.face(face.x(), face.y(), face.w());
        if (layout.preview != null) player.draw(layout.preview, mouseX, mouseY);

        Entry named = over == null ? (Entry) current(mouseX, mouseY) : null;
        if (over == null && (named == null || named.tip == null)) return;
        canvas.begin(0, 0, null);
        if (over != null) news.draw(canvas, canvas, statesOver(mouseX, mouseY), theme);
        else tooltip(canvas, named, theme);
        canvas.end();
    }

    private void draw(LegacyCanvas canvas, Entry entry, Buttons.State state, MapleTheme theme) {
        Rect r = entry.place;
        switch (entry.kind) {
            case LARGE:
                TitleArt.button(canvas, canvas, r.x(), r.y(), r.w(), r.h(), entry.label, entry.icon, entry.primary, entry.centered, state, theme);
                break;
            case TILE:
                Buttons.tile(canvas, r.x(), r.y(), r.w(), entry.icon, state, theme);
                break;
            case QUIT:
                Buttons.label(canvas, canvas, r.x(), r.y(), r.w(), r.h(), entry.label, entry.icon, false,
                    Buttons.paint(canvas, r.x(), r.y(), r.w(), r.h(), r.h() * 0.24f, Buttons.Variant.DANGER, state, theme));
                break;
            default:
                Buttons.Ink ink = Buttons.paint(canvas, r.x(), r.y(), r.w(), r.h(), Math.min(6.5f, r.h() * 0.3f), Buttons.Variant.SECONDARY, state, theme);
                int left = face().right() + 6;
                float scale = TitleArt.textScale(r.h());
                canvas.pushTransform(left, r.y() + (r.h() - TextFit.LINE * scale) / 2, scale);
                canvas.text(TextFit.fit(canvas, entry.label, (int) ((r.right() - left - 6) / scale), TextStyle.BODY), TextStyle.BODY, 0, 0, ink.text(), false);
                canvas.popTransform();
        }
    }

    /** Where the player's face is in the button with their name. */
    private Rect face() {
        Rect r = layout.profile;
        int size = Math.max(8, Math.min(24, r.h() - 8)), inset = (r.h() - size) / 2;
        return new Rect(r.x() + inset, r.y() + inset, size, size);
    }

    private void tooltip(LegacyCanvas canvas, Entry entry, MapleTheme theme) {
        String text = TextFit.fit(canvas, entry.tip, width - 20, TextStyle.SMALL);
        int w = canvas.width(text, TextStyle.SMALL) + 12, h = 16;
        int x = Math.max(4, Math.min(width - w - 4, entry.place.centerX() - w / 2));
        int y = entry.place.bottom() + 6;
        Shapes.fillRound(canvas, x, y, w, h, 5, theme.popup);
        Shapes.strokeRound(canvas, x, y, w, h, 5, 0.5f, theme.elevatedBorder);
        canvas.text(text, TextStyle.SMALL, x + 6, y + (h - TextFit.LINE) / 2, theme.text, false);
    }
}
