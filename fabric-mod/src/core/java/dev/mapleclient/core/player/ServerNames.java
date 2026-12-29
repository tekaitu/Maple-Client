package dev.mapleclient.core.player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Finds the names that a server draws above players itself. Many servers hide Minecraft's own nametag and let an invisible armor stand or
 * a floating text follow the player instead, for more lines or other fonts. Maple must then not add a second name above your head, and
 * the mark of a Maple player belongs on the server's text.
 *
 * <p>The adapter fills in a few times per second who is of interest ({@link #player}) and which floating texts exist ({@link #near},
 * {@link #text}), and asks for the result while drawing. A text belongs to a player when it hovers at the player and contains the
 * player's name as a word. Used from the render thread only.
 */
public final class ServerNames {
    private static final class Player {
        final UUID id;
        final int entity;
        final String name;
        final double x, y, z, reach;
        boolean named;
        double top;

        Player(UUID id, int entity, String name, double x, double y, double z, double reach) {
            this.id = id;
            this.entity = entity;
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.reach = reach;
        }
    }

    /** A nametag follows with a delay, by more the faster the player is: about a third of a second. */
    private static final double REACH = 0.8, DELAY_TICKS = 6;

    private final List<Player> players = new ArrayList<Player>();
    private int[] texts = new int[8];
    private UUID[] owners = new UUID[8];
    private int found;

    /** Starts a new look around. */
    public void begin() {
        players.clear();
        found = 0;
    }

    /** Somebody whose name matters: yourself, or a player with a Maple mark. {@code speed} is in blocks per tick. */
    public void player(UUID id, int entity, String name, double x, double y, double z, double speed) {
        if (name == null || name.isEmpty()) return;
        players.add(new Player(id, entity, name, x, y, z, REACH + Math.min(speed, 1.5) * DELAY_TICKS));
    }

    /** Whether a text at this place could belong to somebody. Cheap, to be asked before the text is put together. */
    public boolean near(double x, double y, double z) { return at(x, y, z, null) != null; }

    /** A floating text of the server; {@code top} is how high its upper edge is. */
    public void text(int entity, String text, double x, double y, double z, double top) {
        Player player = at(x, y, z, text);
        if (player == null) return;
        player.top = player.named ? Math.max(player.top, top - player.y) : top - player.y;
        player.named = true;
        if (found == texts.length) {
            texts = java.util.Arrays.copyOf(texts, found * 2);
            owners = java.util.Arrays.copyOf(owners, found * 2);
        }
        texts[found] = entity;
        owners[found++] = player.id;
    }

    /** Whether the server draws this player's name itself. */
    public boolean named(int playerEntity) {
        for (int i = 0; i < players.size(); i++) if (players.get(i).entity == playerEntity) return players.get(i).named;
        return false;
    }

    /** How far a name whose lower edge is {@code bottom} above the player's feet has to rise to be above the server's. */
    public double lift(int playerEntity, double bottom) {
        for (int i = 0; i < players.size(); i++) if (players.get(i).entity == playerEntity && players.get(i).named) return Math.max(0, players.get(i).top + 0.05 - bottom);
        return 0;
    }

    /** The player whose name this floating text shows, or null. */
    public UUID owner(int textEntity) {
        for (int i = 0; i < found; i++) if (texts[i] == textEntity) return owners[i];
        return null;
    }

    public void clear() {
        players.clear();
        found = 0;
    }

    /** The nearest player the place, and the text if there is one, fits. An armor stand's name hovers up to two blocks above its place. */
    private Player at(double x, double y, double z, String text) {
        Player best = null;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            double dx = x - p.x, dz = z - p.z, distance = dx * dx + dz * dz;
            if (distance > p.reach * p.reach || y < p.y - 1.5 - p.reach || y > p.y + 4 + p.reach || distance >= nearest) continue;
            if (text != null && !names(text, p.name)) continue;
            best = p;
            nearest = distance;
        }
        return best;
    }

    /** Whether the text contains the name as a word. Formatting codes ("\u00a7a") may stand anywhere in it. */
    public static boolean names(String text, String name) { return find(text, name) >= 0; }

    /** Where the name starts in the text, or -1. */
    static int find(String text, String name) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\u00a7' && i + 1 < text.length()) { i++; continue; }
            if (word(before(text, i))) continue;
            int at = i, n = 0;
            while (at < text.length() && n < name.length()) {
                char c = text.charAt(at);
                if (c == '\u00a7' && at + 1 < text.length()) { at += 2; continue; }
                if (c != name.charAt(n)) break;
                at++;
                n++;
            }
            if (n < name.length()) continue;
            while (at + 1 < text.length() && text.charAt(at) == '\u00a7') at += 2;
            if (at >= text.length() || !word(text.charAt(at))) return i;
        }
        return -1;
    }

    /** The last visible character before {@code at}, or a space. */
    private static char before(String text, int at) {
        for (int i = at - 1; i >= 0; i--) {
            if (i > 0 && text.charAt(i - 1) == '\u00a7') { i--; continue; }
            return text.charAt(i);
        }
        return ' ';
    }

    private static boolean word(char c) { return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_'; }
}
