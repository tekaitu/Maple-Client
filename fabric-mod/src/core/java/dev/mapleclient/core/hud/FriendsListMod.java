package dev.mapleclient.core.hud;

import dev.mapleclient.core.config.MapleConfig;
import dev.mapleclient.core.module.ModCategory;
import dev.mapleclient.core.module.ModContext;
import dev.mapleclient.core.module.ModStatus;
import dev.mapleclient.core.render.Canvas;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.settings.Setting;
import dev.mapleclient.core.social.FriendEntry;
import dev.mapleclient.core.social.SocialData;
import dev.mapleclient.core.text.TextStyle;
import dev.mapleclient.core.theme.MapleTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Live Friends HUD widget backed strictly by {@link SocialData#friends()}.
 * Displays a compact header with online friend count and concise online/in-game/away rows.
 */
public final class FriendsListMod extends HudMod {
    private static final int ROW_PLAIN = 11, ROW_SUB = 18, PAD = 6, MIN_WIDTH = 128;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("maxrows", "Friends shown", "How many friends fit on the list before it stops.", 5, 3, 10, 1, "").group("List"),
        Setting.toggle("offline", "Show offline friends", "Also list friends who are not online, below the ones who are.", false).group("List"),
        Setting.toggle("always", "Show when nobody is online", "Keep the list on screen while it is empty.", false).group("List"),
        Setting.toggle("dots", "Status dots", "A coloured dot before each name: online, in a game, away.", true).group("List"),
        Setting.toggle("subtext", "Presence label", "Show compact status text (Online, In Game, Away) under each friend.", true).group("List")));

    private static final List<Setting> HUD_LOOK = Collections.unmodifiableList(Arrays.asList(
        Setting.toggle("background", "Background", "Draw a frosted translucent panel behind the Friends HUD.", true).group("Appearance"),
        HudColors.backgroundSetting(),
        Setting.slider("opacity", "Background opacity", "How solid the background is.", 62, 10, 100, 5, "%").requires("background", "true").group("Appearance"),
        Setting.slider("radius", "Corner radius", "How round the corners of the background are.", 8, 0, 14, 1, "px").requires("background", "true").group("Appearance"),
        Setting.toggle("border", "Border", "Thin outline around the background.", true).requires("background", "true").group("Appearance"),
        Setting.color("bordercolor", "Border colour", "Colour of the outline. The default follows the menu theme.", dev.mapleclient.core.settings.ColorValue.hex(0xFFFFFF)).requires("border", "true").group("Appearance"),
        Setting.slider("scale", "Scale", "Size of this element on screen.", 100, 50, 200, 10, "%").group("Appearance")));

    public String id() { return "friends"; }
    public String name() { return "Friends List"; }
    public String description() { return "Shows which of your friends are online, right on your screen."; }
    public ModCategory category() { return ModCategory.HUD; }
    @Override public int icon() { return Icons.MULTIPLAYER; }
    @Override public ModStatus status() { return ModStatus.AVAILABLE; }
    @Override public String note() { return ""; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return HUD_LOOK; }
    @Override public String defaultAnchor() { return "BOTTOM_RIGHT"; }
    @Override public int defaultX() { return 10; }
    @Override public int defaultY(int screenHeight) { return Math.max(8, screenHeight - height() - 12); }

    /** The rows the widget draws now: online friends first, offline ones only when asked, at most "Friends shown". */
    List<FriendEntry> rows(MapleConfig c) {
        List<FriendEntry> online = new ArrayList<FriendEntry>(), offline = new ArrayList<FriendEntry>();
        for (FriendEntry f : SocialData.friends()) (f.online() ? online : offline).add(f);
        if (on(c, "offline")) online.addAll(offline);
        int max = num(c, "maxrows");
        return online.size() > max ? new ArrayList<FriendEntry>(online.subList(0, max)) : online;
    }

    static int dotColor(FriendEntry.Presence p) {
        switch (p) {
            case ONLINE: return 0xFF5BE37D;
            case IN_GAME: return 0xFF5CB8FF;
            case AWAY: return 0xFFF59E0B;
            case IDLE: return 0xFFFACC15;
            case DND: return 0xFFEF4444;
            default: return 0xFF6E7480;
        }
    }

    static String presenceLabel(FriendEntry f) {
        String d = f.detail() == null ? "" : f.detail().trim();
        switch (f.presence()) {
            case IN_GAME: return d.isEmpty() ? "In Game" : d;
            case ONLINE: return "Online";
            case AWAY: return "Away";
            case IDLE: return "Idle";
            case DND: return "Do Not Disturb";
            default: return "Offline";
        }
    }

    private int countOnline() { int n = 0; for (FriendEntry f : SocialData.friends()) if (f.online()) n++; return n; }

    @Override public boolean hasContent(ModContext m) {
        return m.editing() || !m.inWorld() || on(m.config(), "always") || !rows(m.config()).isEmpty();
    }

    @Override protected int baseWidth(ModContext m) {
        MapleConfig c = m.config();
        int w = m.text().width("Friends   " + countOnline() + " online", TextStyle.HUD) + 14;
        boolean sub = on(c, "subtext");
        for (FriendEntry f : rows(c)) {
            w = Math.max(w, m.text().width(f.name(), TextStyle.HUD) + 20);
            if (sub) {
                String lbl = presenceLabel(f);
                if (lbl.length() > 20) lbl = lbl.substring(0, 19) + "..";
                w = Math.max(w, m.text().width(lbl, TextStyle.HUD) + 20);
            }
        }
        return Math.max(MIN_WIDTH, Math.min(200, w + PAD * 2));
    }

    @Override protected int baseHeight(ModContext m) {
        MapleConfig c = m.config();
        List<FriendEntry> list = rows(c);
        int rowH = (!list.isEmpty() && on(c, "subtext")) ? ROW_SUB : ROW_PLAIN;
        return PAD * 2 + ROW_PLAIN + 5 + Math.max(1, list.size()) * rowH;
    }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        MapleTheme t = MapleTheme.current(c);
        int w = baseWidth(m), h = baseHeight(m);
        surface(canvas, x, y, w, h, 8, c, t);
        boolean shadow = shadowOn(c);
        int cy = y + PAD;
        canvas.icon(Icons.MULTIPLAYER, x + PAD, cy + 1, 9, textColor(c));
        canvas.text("Friends", TextStyle.HUD, x + PAD + 12, cy, textColor(c), shadow);
        String count = countOnline() + " online";
        int cw = m.text().width(count, TextStyle.HUD);
        int dotX = x + w - PAD - cw - 8;
        canvas.fill(dotX, cy + 3, dotX + 4, cy + 7, 0xFF5BE37D);
        canvas.text(count, TextStyle.HUD, x + w - PAD - cw, cy, 0xFF5BE37D, shadow);
        canvas.fill(x + PAD, cy + ROW_PLAIN + 1, x + w - PAD, cy + ROW_PLAIN + 2, 0x1EFFFFFF);
        cy += ROW_PLAIN + 5;
        List<FriendEntry> rows = rows(c);
        if (rows.isEmpty()) {
            canvas.text("No friends online", TextStyle.HUD, x + PAD, cy + 1, 0xFF9EA5B2, shadow);
            return;
        }
        boolean dots = on(c, "dots");
        boolean sub = on(c, "subtext");
        int rowH = sub ? ROW_SUB : ROW_PLAIN;
        for (FriendEntry f : rows) {
            int tx = x + PAD;
            if (dots) {
                int dc = dotColor(f.presence());
                canvas.fill(tx + 1, cy + 3, tx + 6, cy + 8, dc);
                tx += 10;
            }
            canvas.text(f.name(), TextStyle.HUD, tx, cy, f.online() ? textColor(c) : 0xFF8C8C8C, shadow);
            if (sub) {
                String lbl = presenceLabel(f);
                int maxChars = Math.max(8, (w - (tx - x) - PAD) / 5);
                if (lbl.length() > maxChars) lbl = lbl.substring(0, maxChars - 2) + "..";
                canvas.text(lbl, TextStyle.HUD, tx, cy + 8, f.online() ? dotColor(f.presence()) : 0xFF7D8590, shadow);
            }
            cy += rowH;
        }
    }
}
