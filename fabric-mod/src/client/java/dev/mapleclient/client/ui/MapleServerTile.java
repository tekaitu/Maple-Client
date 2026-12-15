package dev.mapleclient.client.ui;

import dev.mapleclient.client.asset.MapleAssetTextures;
import dev.mapleclient.client.dashboard.ServerStatus;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.core.theme.MapleTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/**
 * Unified server tile for the Feather-inspired left vertical Server Rail.
 * Renders cached server favicons from {@code servers.dat} when available, or deterministic colored initials,
 * an active ember left indicator, live ping status dot, and hover state.
 */
public final class MapleServerTile extends Button {
    public record EntryData(String name, String address, String tagline, boolean partner, byte[] iconBytes) { }

    private static final int[] FALLBACK_COLORS = {
        0xFFE25303, 0xFF2563EB, 0xFF0D9488, 0xFF9333EA, 0xFFD97706, 0xFF16A34A
    };

    private final EntryData entry;
    private boolean selected;
    private float hover;
    private String tooltipKey = "";
    private final Anim.Clock clock = new Anim.Clock();

    public MapleServerTile(int x, int y, int size, EntryData entry, OnPress action) {
        super(x, y, size, size, Component.literal(entry.name()), action, DEFAULT_NARRATION);
        this.entry = entry;
    }

    public EntryData entry() { return entry; }
    public void setSelected(boolean selected) { this.selected = selected; }

    public void refreshTooltip() {
        ServerStatus.State state = ServerStatus.state(entry.name(), entry.address());
        int online = ServerStatus.online(entry.name(), entry.address());
        int max = ServerStatus.max(entry.name(), entry.address());
        long ping = ServerStatus.ping(entry.name(), entry.address());
        String key = state + ":" + online + ":" + max + ":" + ping;
        if (key.equals(tooltipKey)) return;
        tooltipKey = key;
        StringBuilder sb = new StringBuilder(entry.name());
        if (entry.partner()) sb.append(" (Partner)");
        if (!entry.tagline().isEmpty()) sb.append('\n').append(entry.tagline());
        sb.append('\n').append(switch (state) {
            case ONLINE -> "Online" + (online >= 0 ? "  ·  " + online + " / " + max + " players" : "") + (ping > 0 ? "  ·  " + ping + " ms" : "");
            case OFFLINE -> "Offline or unreachable";
            case CHECKING -> "Pinging server…";
        });
        sb.append('\n').append(entry.address());
        setTooltip(Tooltip.create(Component.literal(sb.toString())));
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        MapleTheme t = Look.CURRENT;
        hover = Anim.approach(hover, (isHoveredOrFocused() || selected) ? 1f : 0f, clock.tick(), 16f);
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        float radius = Math.min(7f, h * 0.28f);
        int baseFill = t.light ? Gfx.withAlpha(t.panel, 0xEA) : Gfx.withAlpha(t.panel | 0xFF000000, t.glass ? 0x8A : 0xBA);
        int fill = selected ? Gfx.mix(baseFill, t.cardSelected, 0.7f) : Gfx.mix(baseFill, t.accentGlow, hover * 0.38f);
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, x, y, w, h, radius, fill);
        if (Look.GLASS) MapleUi.glassSheen(g, x, y, w, h, radius, 0x14 + Math.round(hover * 8));
        int border = selected ? t.accent : Gfx.mix(t.border, Gfx.withAlpha(accentInk, 0xCC), hover);
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, border);

        if (selected || hover > 0.25f) {
            Gfx.fillRound(g, x - 3, y + 4, 2, h - 8, 1, Gfx.scaleAlpha(accentInk, selected ? 1f : hover));
        }

        byte[] iconBytes = entry.iconBytes();
        if (iconBytes == null) {
            iconBytes = ServerStatus.data(entry.name(), entry.address()).getIconBytes();
        }
        Identifier iconTex = MapleAssetTextures.serverIcon(entry.address(), iconBytes);
        if (iconTex != null) {
            int pad = 2;
            Gfx.region(g, iconTex, x + pad, y + pad, w - pad * 2, h - pad * 2, 0, 0, 64, 64, 64, 64, 0xFFFFFFFF);
        } else {
            int badgeCol = FALLBACK_COLORS[Math.floorMod(entry.address().toLowerCase(Locale.ROOT).hashCode(), FALLBACK_COLORS.length)];
            Gfx.fillRound(g, x + 2, y + 2, w - 4, h - 4, Math.max(3f, radius - 2f), Gfx.withAlpha(badgeCol, 0x36));
            MapleUi.centeredFit(g, mc.font, monogram(entry.name()), x + w / 2, y + h / 2, w - 4, t.text);
        }

        ServerStatus.State state = ServerStatus.state(entry.name(), entry.address());
        int dot = state == ServerStatus.State.ONLINE ? t.statusOnline : state == ServerStatus.State.CHECKING ? t.warning : t.statusOffline;
        int d = Math.max(5, Math.round(h * 0.28f));
        int dx = x + w - d + 1, dy = y + h - d + 1;
        Gfx.fillRound(g, dx - 1, dy - 1, d + 2, d + 2, (d + 2) / 2f, 0xFF000000 | (t.panel & 0xFFFFFF));
        Gfx.fillRound(g, dx, dy, d, d, d / 2f, dot);
    }

    static String monogram(String name) {
        if (name == null || name.isBlank()) return "MC";
        StringBuilder sb = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (!part.isEmpty() && sb.length() < 2) sb.appendCodePoint(Character.toUpperCase(part.codePointAt(0)));
        }
        return sb.length() == 0 ? "?" : sb.toString();
    }
}
