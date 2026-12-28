package dev.mapleclient.core.ui;

import dev.mapleclient.core.layout.MenuLayout.Rect;
import dev.mapleclient.core.layout.ServersLayout;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.render.Shapes;
import dev.mapleclient.core.text.TextFit;
import dev.mapleclient.core.text.TextMetrics;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleDesignTokens;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.List;

/** What Maple draws around the game's own server list, on every Minecraft version. The rows, and what the buttons do, stay the game's. */
public final class ServersPage {
    private ServersPage() { }

    /** The buttons below the list, from the left. */
    public enum Action {
        DIRECT(Icons.GLOBE), ADD(Icons.ADD), REFRESH(Icons.REFRESH), EDIT(Icons.EDIT), DELETE(Icons.DELETE), JOIN(Icons.MULTIPLAYER);

        public final int icon;
        Action(int icon) { this.icon = icon; }
    }

    public enum Status {
        CHECKING("Checking"), ONLINE("Online"), OTHER_VERSION("Another version of Minecraft"), UNREACHABLE("Can't be reached"), NEARBY("On your network");

        final String text;
        Status(String text) { this.text = text; }
    }

    /** What is known about the selected server. */
    public static final class Server {
        final String name;
        private final List<String[]> rows = new ArrayList<String[]>();

        /** @param players and {@code version} may be null or empty, and {@code address} null when the player hides addresses */
        public Server(String name, String address, Status status, String players, long ping, String version) {
            this.name = name;
            row("Address", address);
            row("Status", status.text);
            if (status == Status.ONLINE) {
                row("Players", players);
                row("Ping", ping + " ms");
            }
            if (status == Status.ONLINE || status == Status.OTHER_VERSION) row("Version", version);
        }

        private void row(String label, String value) {
            if (value != null && !value.trim().isEmpty()) rows.add(new String[] {label, value.trim()});
        }

        /** Pairs of a label and a value. */
        public List<String[]> rows() { return rows; }
    }

    /** The surfaces of the page and the details. {@code selected} is null when no server is. */
    public static void draw(Canvas c, TextMetrics m, ServersLayout at, Server selected, MapleTheme t) {
        surface(c, at.list, t);
        if (at.details == null) return;
        surface(c, at.details, t);
        int x = at.details.x() + 10, w = at.details.w() - 20, y = at.details.y() + 12, bottom = at.details.bottom() - 8;
        c.text("SERVER DETAILS", TextStyle.SMALL, x, y, t.muted, false);
        c.fill(x, y + 15, x + w, y + 16, t.divider);
        y += 26;
        if (selected == null) {
            for (String line : TextFit.wrap(m, "Select a server to see its details.", w, 3, TextStyle.SMALL)) {
                c.text(line, TextStyle.SMALL, x, y, t.muted, false);
                y += 11;
            }
            return;
        }
        c.text(TextFit.fit(m, selected.name, w, TextStyle.BODY), TextStyle.BODY, x, y, t.text, false);
        y += 17;
        for (String[] row : selected.rows) {
            if (y + 20 > bottom) return;
            c.text(row[0], TextStyle.SMALL, x, y, t.muted, false);
            c.text(TextFit.fit(m, row[1], w, TextStyle.SMALL), TextStyle.SMALL, x, y + 10, t.text, false);
            y += 25;
        }
    }

    public static void button(Canvas c, TextMetrics m, int x, int y, int w, int h, Action action, String label, Buttons.State state, MapleTheme t) {
        Buttons.Ink ink = Buttons.paint(c, x, y, w, h, MapleDesignTokens.RADIUS_CONTROL,
            action == Action.JOIN ? Buttons.Variant.PRIMARY : Buttons.Variant.SECONDARY, state, t);
        Buttons.label(c, m, x, y, w, h, label, m.width(label, TextStyle.BODY) + 34 <= w ? action.icon : -1, false, ink);
    }

    /** Behind the row that is selected. */
    public static void selection(Canvas c, int x, int y, int w, int h, MapleTheme t) {
        Shapes.fillRound(c, x, y, w, h, 5, t.accentGlow);
        Shapes.strokeRound(c, x, y, w, h, 5, 1f, t.light ? t.accent : t.accentLight);
    }

    private static void surface(Canvas c, Rect r, MapleTheme t) {
        if (r.w() < 1 || r.h() < 1) return;
        Shapes.fillRound(c, r.x(), r.y(), r.w(), r.h(), MapleDesignTokens.RADIUS_PANEL, t.panel);
        Shapes.strokeRound(c, r.x(), r.y(), r.w(), r.h(), MapleDesignTokens.RADIUS_PANEL, 0.5f, t.border);
    }
}
