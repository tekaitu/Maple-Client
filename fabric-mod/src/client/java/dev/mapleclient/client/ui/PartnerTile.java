package dev.mapleclient.client.ui;

import dev.mapleclient.core.theme.MapleTheme;
import dev.mapleclient.core.anim.Anim;
import dev.mapleclient.client.dashboard.DashboardConfig;
import dev.mapleclient.client.dashboard.ServerStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Square partner-server tile for the left strip: coloured monogram, live status dot, tooltip with players and ping. */
public final class PartnerTile extends Button {
    private final DashboardConfig.Partner partner;
    private float hover;
    private String tooltipKey = "";
    private String mapleTooltip = "";
    private final Anim.Clock clock = new Anim.Clock();

    public PartnerTile(int x, int y, int size, DashboardConfig.Partner partner, OnPress action) {
        super(x, y, size, size, Component.literal(partner.name()), action, DEFAULT_NARRATION);
        this.partner = partner;
    }

    public DashboardConfig.Partner partner() { return partner; }

    /** Rebuilds the tooltip only when the displayed status changed. */
    public void refreshTooltip() {
        ServerStatus.State state = ServerStatus.state(partner.name(), partner.address());
        int online = ServerStatus.online(partner.name(), partner.address()), max = ServerStatus.max(partner.name(), partner.address());
        long ping = ServerStatus.ping(partner.name(), partner.address());
        String key = state + ":" + online + ":" + max + ":" + ping;
        if (key.equals(tooltipKey)) return;
        tooltipKey = key;
        StringBuilder sb = new StringBuilder(partner.name());
        if (!partner.tagline().isEmpty()) sb.append('\n').append(partner.tagline());
        sb.append('\n').append(switch (state) {
            case ONLINE -> "Online" + (online >= 0 ? "  ·  " + online + " / " + max + " players" : "") + (ping > 0 ? "  ·  " + ping + " ms" : "");
            case OFFLINE -> "Offline or unreachable";
            case CHECKING -> "Checking status…";
        });
        sb.append('\n').append(partner.address());
        mapleTooltip = sb.toString();
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        MapleTheme t = Look.CURRENT;
        hover = Motion.approach(hover, isHoveredOrFocused() ? 1f : 0f, clock.tick(), 16f);
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        float radius = Math.min(6f, h * 0.24f);
        int baseFill = t.light ? Gfx.withAlpha(t.panel, 0xE6) : Gfx.withAlpha(t.panel | 0xFF000000, t.glass ? 0x8A : 0xB8);
        int hoverFill = t.light ? t.popup : Gfx.mix(baseFill, t.accentGlow, 0.35f);
        int accentInk = t.light ? t.accent : t.accentLight;
        Gfx.fillRound(g, x, y, w, h, radius, Gfx.mix(baseFill, hoverFill, hover));
        if (Look.GLASS) MapleUi.glassSheen(g, x, y, w, h, radius, 0x14 + Math.round(hover * 8));
        Gfx.strokeRound(g, x, y, w, h, radius, 0.5f, Gfx.mix(t.border, Gfx.withAlpha(accentInk, 0xCC), hover));
        if (isFocused()) Gfx.strokeRound(g, x - 1, y - 1, w + 2, h + 2, radius + 1, 1f, accentInk);

        String mono = monogram(partner.name());
        MapleUi.centeredFit(g, mc.font, mono, x + w / 2, y + h / 2, w - 4, t.text);

        ServerStatus.State state = ServerStatus.state(partner.name(), partner.address());
        int dot = state == ServerStatus.State.ONLINE ? t.good : state == ServerStatus.State.CHECKING ? t.warning : 0xFF566176;
        int d = Math.max(5, Math.round(h * 0.28f));
        int dx = x + w - d + 1, dy = y + h - d + 1;
        Gfx.fillRound(g, dx - 1, dy - 1, d + 2, d + 2, (d + 2) / 2f, 0xFF000000 | (t.panel & 0xFFFFFF));
        Gfx.fillRound(g, dx, dy, d, d, d / 2f, dot);
        if (isHovered() && !mapleTooltip.isBlank()) {
            MapleTooltip.track(this, mapleTooltip, mouseX, mouseY);
        }
    }

    static String monogram(String name) {
        StringBuilder sb = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (!part.isEmpty() && sb.length() < 2) sb.appendCodePoint(Character.toUpperCase(part.codePointAt(0)));
        }
        return sb.length() == 0 ? "?" : sb.toString();
    }
}
