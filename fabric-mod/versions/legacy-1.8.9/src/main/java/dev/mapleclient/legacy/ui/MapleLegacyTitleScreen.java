package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.config.MapleConfig;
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
import dev.mapleclient.core.ui.TitleArt;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mixin.TitleScreenAccessor;
import dev.mapleclient.legacy.mod.LegacyMods;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.SettingsScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.options.SkinOptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Maple's title screen on 1.8.9, over Minecraft's own moving background. {@link TitleLayout} and {@link TitleArt} say where everything
 * goes and how it looks, as on newer versions; this class has the pages that 1.8.9 has. It works without Maple's menu engine.
 */
public final class MapleLegacyTitleScreen extends TitleScreen {
    private enum Kind { LARGE, TILE, QUIT, PROFILE }

    private static final class Entry {
        final Kind kind;
        final Rect place;
        final String label;
        final int icon;
        final Runnable action;
        boolean primary, centered;
        float hover, press;

        Entry(Kind kind, Rect place, String label, int icon, Runnable action) {
            this.kind = kind;
            this.place = place;
            this.label = label;
            this.icon = icon;
            this.action = action;
        }
    }

    /** One for the whole session, so the skin is looked up once. */
    private static LegacyPlayerPreview player;

    private final List<Entry> entries = new ArrayList<Entry>();
    private final Anim.Clock clock = new Anim.Clock();
    private TitleLayout layout;
    private String versions = "";
    /** The button that Enter presses, or -1 until the player uses the keyboard. */
    private int focused = -1;

    /** What to show instead of a screen that the game is about to open: Minecraft's title screen becomes Maple's, or the reverse when the player switched Maple's off. */
    public static Screen replace(Screen next) {
        boolean maple = next instanceof MapleLegacyTitleScreen;
        if (!maple && (next == null || next.getClass() != TitleScreen.class)) return next;
        boolean wanted = Appearance.titleScreen(LegacyModContext.INSTANCE.config()) && !MinecraftClient.getInstance().isDemo();
        return wanted == maple ? next : wanted ? new MapleLegacyTitleScreen() : new TitleScreen();
    }

    @Override public void init() {
        super.init(); // Minecraft prepares its background here.
        buttons.clear();
        entries.clear();
        focused = -1;
        if (player == null) player = new LegacyPlayerPreview();
        final LegacyCanvas canvas = LegacyCanvas.shared();
        String name = LegacyMods.hideName(client.getSession().getUsername());
        layout = new TitleLayout(width, height, canvas.width(name, TextStyle.BODY));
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
        large(layout.buttons[4], "HUD Editor", Icons.HUD, column, () -> client.setScreen(new MapleLegacyHudEditorScreen(this)));

        entries.add(new Entry(Kind.PROFILE, layout.profile, name, -1, this::home));
        Rect[] tiles = layout.icons;
        tile(layout.bell, "Waypoints", Icons.PIN, () -> mods("waypoint_list"));
        if (column) tile(tiles[0], "Mods", Icons.GRID, () -> mods(""));
        int next = column ? 1 : 0;
        tile(tiles[next], "Profiles", Icons.LIST, () -> mods("profiles"));
        tile(tiles[next + 1], "Appearance", Icons.DROPLET, () -> mods("appearance"));
        tile(tiles[next + 2], "Maple Home", Icons.HOME, this::home);
        if (column) tile(tiles[4], "Settings", Icons.SETTINGS, this::settings);
        entries.add(new Entry(Kind.QUIT, layout.quit, "Quit", Icons.CLOSE, client::scheduleStop));
    }

    private Entry large(Rect place, String label, int icon, boolean centered, Runnable action) {
        Entry entry = new Entry(Kind.LARGE, place, label, icon, action);
        entry.centered = centered;
        entries.add(entry);
        return entry;
    }

    private void tile(Rect place, String label, int icon, Runnable action) { entries.add(new Entry(Kind.TILE, place, label, icon, action)); }

    private void settings() { client.setScreen(new SettingsScreen(this, client.options)); }
    private void mods(String page) { client.setScreen(new MapleLegacyModsScreen(this, page)); }
    private void home() { client.setScreen(new MapleLegacyDashboardScreen(this)); }

    /** The game opens the folder, as it does for a screenshot's name in the chat. Its way does nothing on many Linux desktops. */
    private void screenshots() {
        File folder = new File(client.runDirectory, "screenshots");
        folder.mkdirs();
        if (Util.getOperatingSystem() == Util.OperatingSystem.LINUX) {
            try {
                new ProcessBuilder("xdg-open", folder.getAbsolutePath()).start();
                return;
            } catch (IOException missing) {
                LogManager.getLogger("Maple").info("There is no xdg-open to show {} with", folder);
            }
        }
        Text link = new LiteralText("");
        link.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, folder.getAbsolutePath()));
        handleTextClick(link);
    }

    @Override public void render(int mouseX, int mouseY, float partialTicks) {
        ((TitleScreenAccessor) (TitleScreen) this).maple$panorama(mouseX, mouseY, partialTicks);
        MapleConfig config = LegacyModContext.INSTANCE.config();
        MapleTheme theme = Appearance.theme(config);
        float time = clock.tick();
        Entry pointed = at(mouseX, mouseY);

        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        int shade = TitleArt.shadeHeight(layout);
        canvas.gradient(0, height - shade, width, shade, 0, TitleArt.SHADE, false);
        TitleArt.bar(canvas, layout, theme);
        float leaf = TitleArt.leaf(layout);
        Rect mark = layout.logoMark;
        canvas.texture(LegacyCanvas.MARK_HANDLE, mark.x() + (mark.w() - leaf) / 2, mark.y() + (mark.h() - leaf) / 2, leaf, leaf, 0xFFFFFFFF);
        TitleArt.headings(canvas, canvas, layout);
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            boolean hot = entry == pointed || i == focused;
            boolean pressed = entry == pointed && Mouse.isButtonDown(0);
            boolean still = !Appearance.animations(config);
            entry.hover = still ? hot ? 1f : 0f : Anim.approach(entry.hover, hot ? 1f : 0f, time, 14f);
            entry.press = still ? pressed ? 1f : 0f : Anim.approach(entry.press, pressed ? 1f : 0f, time, 22f);
            draw(canvas, entry, new Buttons.State(true, i == focused, false, entry.hover, entry.press, 0f), theme);
        }
        TitleArt.version(canvas, canvas, layout, versions);
        canvas.end();

        Rect face = face();
        player.face(face.x(), face.y(), face.w());
        if (layout.preview != null) player.draw(layout.preview, mouseX, mouseY);

        Entry named = pointed != null ? pointed : focused >= 0 ? entries.get(focused) : null;
        if (named != null && (named.kind == Kind.TILE || named.kind == Kind.PROFILE)) {
            canvas.begin(0, 0, null);
            tooltip(canvas, named, theme);
            canvas.end();
        }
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
        String text = entry.kind == Kind.PROFILE ? "Maple Home" : entry.label;
        int w = canvas.width(text, TextStyle.SMALL) + 12, h = 16;
        int x = Math.max(4, Math.min(width - w - 4, entry.place.centerX() - w / 2));
        int y = entry.place.bottom() + 6;
        Shapes.fillRound(canvas, x, y, w, h, 5, theme.popup);
        Shapes.strokeRound(canvas, x, y, w, h, 5, 0.5f, theme.elevatedBorder);
        canvas.text(text, TextStyle.SMALL, x + 6, y + (h - TextFit.LINE) / 2, theme.text, false);
    }

    private Entry at(int x, int y) {
        for (Entry entry : entries) if (entry.place.contains(x, y)) return entry;
        return null;
    }

    private void press(Entry entry) {
        client.getSoundManager().play(PositionedSoundInstance.master(new Identifier("gui.button.press"), 1f));
        entry.action.run();
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        Entry entry = button == 0 ? at(mouseX, mouseY) : null;
        focused = -1;
        if (entry != null) press(entry);
    }

    @Override protected void keyPressed(char typed, int keyCode) {
        int step = keyCode == Keyboard.KEY_UP || keyCode == Keyboard.KEY_TAB && hasShiftDown() ? -1
            : keyCode == Keyboard.KEY_DOWN || keyCode == Keyboard.KEY_TAB ? 1 : 0;
        if (step != 0) focused = focused < 0 ? step > 0 ? 0 : entries.size() - 1 : (focused + step + entries.size()) % entries.size();
        else if (focused >= 0 && (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER || keyCode == Keyboard.KEY_SPACE)) press(entries.get(focused));
    }
}
