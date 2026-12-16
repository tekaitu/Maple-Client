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
 * The friends list as a HUD widget. ON HOLD: the drawing and the options are built, but friends come from the Maple platform, which is
 * not online yet, so the module cannot be switched on, is not placed on the HUD and shows no friends (see {@link SocialData}).
 * To release it: return AVAILABLE from {@link #status()}, register it with the HUD, and install a {@code SocialData.Friends} source.
 */
public final class FriendsListMod extends HudMod {
    private static final int ROW = 11, PAD = 5, MIN_WIDTH = 96;
    private static final List<Setting> OWN = Collections.unmodifiableList(Arrays.asList(
        Setting.slider("maxrows", "Friends shown", "How many friends fit on the list before it stops.", 5, 3, 10, 1, "").group("List"),
        Setting.toggle("offline", "Show offline friends", "Also list friends who are not online, below the ones who are.", false).group("List"),
        Setting.toggle("dots", "Status dots", "A coloured dot before each name: online, in a game, away.", true).group("List")));

    public String id() { return "friends"; }
    public String name() { return "Friends List"; }
    public String description() { return "Shows which of your friends are online, right on your screen."; }
    public ModCategory category() { return ModCategory.SOCIAL; }
    @Override public int icon() { return Icons.MULTIPLAYER; }
    @Override public ModStatus status() { return ModStatus.ON_HOLD; }
    @Override public String note() { return "The HUD is built and waiting for the Maple platform. Friends and chat live there, so this stays off for now."; }
    @Override protected List<Setting> featureSettings() { return OWN; }
    @Override protected List<Setting> appearance() { return SIMPLE; }
    @Override public int defaultX() { return 8; }
    @Override public int defaultY(int screenHeight) { return 72; }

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

    private int countOnline() { int n = 0; for (FriendEntry f : SocialData.friends()) if (f.online()) n++; return n; }

    @Override protected int baseWidth(ModContext m) {
        int w = m.text().width("Friends - " + countOnline() + " online", TextStyle.HUD);
        for (FriendEntry f : rows(m.config())) w = Math.max(w, m.text().width(f.name(), TextStyle.HUD) + 14);
        return Math.max(MIN_WIDTH, w + PAD * 2);
    }

    @Override protected int baseHeight(ModContext m) { return PAD * 2 + ROW + 3 + Math.max(1, rows(m.config()).size()) * ROW; }

    @Override protected void draw(Canvas canvas, int x, int y, float tick, ModContext m) {
        MapleConfig c = m.config();
        MapleTheme t = MapleTheme.current(c);
        int w = baseWidth(m), h = baseHeight(m);
        surface(canvas, x, y, w, h, 6, c, t);
        boolean shadow = shadowOn(c);
        int cy = y + PAD;
        canvas.text("Friends", TextStyle.HUD, x + PAD, cy, t.accent, shadow);
        String count = countOnline() + " online";
        canvas.text(count, TextStyle.HUD, x + w - PAD - m.text().width(count, TextStyle.HUD), cy + 1, 0xFFB8B8B8, shadow);
        cy += ROW + 3;
        List<FriendEntry> rows = rows(c);
        if (rows.isEmpty()) { canvas.text("No friends online", TextStyle.HUD, x + PAD, cy + 1, 0xFF8C8C8C, shadow); return; }
        boolean dots = on(c, "dots");
        for (FriendEntry f : rows) {
            int tx = x + PAD;
            if (dots) {
                int dc = dotColor(f.presence());
                canvas.fill(tx + 1, cy + 3, tx + 6, cy + 8, dc);
                tx += 10;
            }
            canvas.text(f.name(), TextStyle.HUD, tx, cy, f.online() ? textColor(c) : 0xFF8C8C8C, shadow);
            cy += ROW;
        }
    }
}
