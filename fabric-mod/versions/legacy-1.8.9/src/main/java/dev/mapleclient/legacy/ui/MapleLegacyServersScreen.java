package dev.mapleclient.legacy.ui;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.layout.ServersLayout;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.theme.Appearance;
import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.ui.ServersPage;
import dev.mapleclient.legacy.hud.LegacyModContext;
import dev.mapleclient.legacy.mixin.MultiplayerScreenAccessor;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.EntryListWidget;
import net.minecraft.client.gui.widget.LanServerEntry;
import net.minecraft.client.gui.widget.ServerEntry;
import net.minecraft.client.network.LanServerQueryManager;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.util.Formatting;
import org.lwjgl.input.Keyboard;

/** Minecraft's own server list in Maple's look, as on newer versions. What the rows and the buttons do stays the game's. */
public class MapleLegacyServersScreen extends MultiplayerScreen {
    private static final int PROTOCOL = 47, CANCEL_ID = 0;

    private ServersLayout layout;
    private LegacyServerList list;
    private String hint;

    private MapleLegacyServersScreen(Screen parent) { super(parent); }

    /** The game and Maple both open Minecraft's list, also to refresh it. It becomes Maple's when it was opened from one of Maple's pages, or the title screen is Maple's. */
    static Screen replace(Screen next) {
        if (next == null || next.getClass() != MultiplayerScreen.class) return next;
        Screen parent = ((MultiplayerScreenAccessor) next).maple$parent();
        boolean ours = parent instanceof MapleLegacyScreen || parent instanceof LegacyTitlePage || Appearance.titleScreen(LegacyModContext.INSTANCE.config());
        return ours ? new MapleLegacyServersScreen(parent) : next;
    }

    /** Which of Maple's buttons one of the game's is, or null. */
    static ServersPage.Action action(ButtonWidget button) {
        switch (button.id) {
            case 1: return ServersPage.Action.JOIN;
            case 2: return ServersPage.Action.DELETE;
            case 3: return ServersPage.Action.ADD;
            case 4: return ServersPage.Action.DIRECT;
            case 7: return ServersPage.Action.EDIT;
            case 8: return ServersPage.Action.REFRESH;
            default: return null;
        }
    }

    @Override public void init() {
        super.init();
        layout = new ServersLayout(width, height);
        if (list == null) {
            list = new LegacyServerList(this, client);
            list.setServers(getServerList());
            ((MultiplayerScreenAccessor) this).maple$list(list);
        }
        list.place(layout.list, height);
        // The game presses its buttons by their place in the list of buttons, so they keep it.
        for (ButtonWidget button : buttons) {
            if (button.id == CANCEL_ID) button.visible = false;
            ServersPage.Action action = action(button);
            if (action == null) continue;
            Rect place = layout.button(action.ordinal());
            button.x = place.x();
            button.y = place.y();
            button.setWidth(place.w());
        }
        selectEntry(list.getSelected());
    }

    private Rect header() { return new Rect(layout.stage.x(), 6, layout.stage.w(), layout.stage.y() - 12); }
    private boolean onClose(int x, int y) { return LegacyHeader.close(header()).contains(x, y); }

    @Override public void setTooltip(String text) { hint = text; }

    @Override public void render(int mouseX, int mouseY, float tickDelta) {
        MapleConfig config = LegacyModContext.INSTANCE.config();
        MapleTheme theme = Appearance.theme(config);
        hint = null;
        if (client.world == null) LegacyBackdrop.draw(width, height);
        else renderBackground();
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        LegacyHeader.draw(canvas, header(), onClose(mouseX, mouseY), theme);
        ServersPage.draw(canvas, canvas, layout, selected(), theme);
        canvas.end();
        list.draw(mouseX, mouseY, theme);
        for (ButtonWidget button : buttons) button.render(client, mouseX, mouseY);
        if (hint != null) tooltip(hint.split("\n"), mouseX, mouseY, theme);
    }

    private ServersPage.Server selected() {
        int index = list.getSelected();
        if (index < 0) return null;
        EntryListWidget.Entry entry = list.getEntry(index);
        boolean hidden = client.options.hideServerAddress;
        if (entry instanceof LanServerEntry) {
            LanServerQueryManager.LanServerInfo game = ((LanServerEntry) entry).getServer();
            return new ServersPage.Server(plain(game.getMotd()), hidden ? null : game.getAddressPort(), ServersPage.Status.NEARBY, null, 0, null);
        }
        if (!(entry instanceof ServerEntry)) return null;
        ServerInfo server = ((ServerEntry) entry).getServer();
        // -2 while the game asks the server, -1 when nothing answered.
        ServersPage.Status status = !server.online || server.ping == -2 ? ServersPage.Status.CHECKING : server.ping < 0 ? ServersPage.Status.UNREACHABLE
            : server.protocolVersion != PROTOCOL ? ServersPage.Status.OTHER_VERSION : ServersPage.Status.ONLINE;
        return new ServersPage.Server(plain(server.name), hidden ? null : server.address, status, plain(server.playerCountLabel), server.ping, plain(server.version));
    }

    private static String plain(String text) { return text == null ? null : Formatting.strip(text); }

    /** What the game says about the ping or the players, whose names can have colours of their own. */
    private void tooltip(String[] lines, int mouseX, int mouseY, MapleTheme theme) {
        int w = 0, h = lines.length * 10 + 8;
        for (String line : lines) w = Math.max(w, textRenderer.getStringWidth(line));
        w += 12;
        int x = Math.max(4, Math.min(width - w - 4, mouseX + 10)), y = Math.max(4, Math.min(height - h - 4, mouseY + 10));
        LegacyCanvas canvas = LegacyCanvas.shared();
        canvas.begin(0, 0, null);
        Shapes.fillRound(canvas, x, y, w, h, 5, theme.popup);
        Shapes.strokeRound(canvas, x, y, w, h, 5, 0.5f, theme.elevatedBorder);
        canvas.end();
        LegacyServerList.write(client, theme, () -> {
            for (int i = 0; i < lines.length; i++) textRenderer.draw(lines[i], x + 6, y + 5 + i * 10, theme.text);
        });
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 0 && onClose(mouseX, mouseY)) close();
        else super.mouseClicked(mouseX, mouseY, button);
    }

    @Override protected void keyPressed(char typed, int key) {
        if (key == Keyboard.KEY_ESCAPE) close();
        else super.keyPressed(typed, key);
    }

    private void close() { client.setScreen(((MultiplayerScreenAccessor) this).maple$parent()); }
}
