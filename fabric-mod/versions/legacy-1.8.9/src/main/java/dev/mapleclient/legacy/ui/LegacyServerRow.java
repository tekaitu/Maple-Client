package dev.mapleclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.server.Country;
import dev.mapleclient.core.server.ServerBanner;
import dev.mapleclient.core.server.ServerRows;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

/** Draws what Maple adds to a row of Minecraft's server list. Render thread only. */
public final class LegacyServerRow {
    /** One texture per server with a banner, kept while the game runs, so that a refresh of the list uploads nothing. */
    private static final Map<String, Shown> BANNERS = new HashMap<String, Shown>();

    private static final class Shown {
        ServerBanner banner;
        Identifier texture;
    }

    private LegacyServerRow() { }

    /** Everything but the name. @return where the name goes */
    public static int draw(MultiplayerScreen screen, TextRenderer font, String address, String name, int nameX, int nameY, int x, int y, int width, int height, int mouseX, int mouseY) {
        ServerRows.Row row = ServerRows.get(MinecraftClient.getInstance().runDirectory.toPath()).row(address);
        Country country = row.country();
        boolean partner = row.partner();
        LegacyCanvas canvas = LegacyCanvas.shared();
        // The game's rows are 4 units narrower than it says, because of the frame around the chosen one.
        banner(row, address, x, y, width - 4, height, canvas.scale());
        if (country == null && !partner) return nameX;
        canvas.begin(0, 0, null);
        if (country != null) {
            int flagWidth = canvas.flag(country, nameX, nameY, ServerRows.FLAG_HEIGHT);
            if (over(mouseX, mouseY, nameX, nameY, flagWidth, ServerRows.FLAG_HEIGHT)) screen.setTooltip(country.name + "\n\u00a77" + ServerRows.COUNTRY_HINT);
            nameX += ServerRows.NAME_SHIFT;
        }
        if (partner) {
            int starX = nameX + font.getStringWidth(name) + ServerRows.STAR_GAP;
            canvas.icon(Icons.PARTNER, starX, nameY, ServerRows.STAR_SIZE, ServerRows.STAR_COLOR);
            if (over(mouseX, mouseY, starX, nameY, ServerRows.STAR_SIZE, ServerRows.STAR_SIZE)) screen.setTooltip(ServerRows.STAR_HINT);
        }
        canvas.end();
        return nameX;
    }

    private static boolean over(int mouseX, int mouseY, int x, int y, int width, int height) { return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height; }

    private static void banner(ServerRows.Row row, String address, int x, int y, int width, int height, int scale) {
        ServerBanner banner = row.banner(width * scale, height * scale);
        if (banner == null) return;
        Shown shown = BANNERS.get(address);
        if (shown == null) BANNERS.put(address, shown = new Shown());
        if (shown.banner != banner) {
            if (shown.texture != null) MinecraftClient.getInstance().getTextureManager().close(shown.texture);
            NativeImageBackedTexture texture = new NativeImageBackedTexture(banner.width, banner.height);
            System.arraycopy(banner.argb, 0, texture.getPixels(), 0, banner.argb.length);
            texture.upload();
            shown.texture = MinecraftClient.getInstance().getTextureManager().registerDynamicTexture("maple_server_banner", texture);
            shown.banner = banner;
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
        MinecraftClient.getInstance().getTextureManager().bindTexture(shown.texture);
        DrawableHelper.drawTexture(x, y, 0, 0, width, height, width, height);
        GlStateManager.disableBlend();
    }
}
