package dev.mapleclient.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mapleclient.client.render.SharpImages;
import dev.mapleclient.core.render.Icons;
import dev.mapleclient.core.server.Country;
import dev.mapleclient.core.server.ServerBanner;
import dev.mapleclient.core.server.ServerRows;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws what Maple adds to a row of Minecraft's server list. Render thread only. */
public final class ServerRowArt {
    /** One texture per server with a banner, kept while the game runs, so that a refresh of the list uploads nothing. */
    private static final Map<String, Shown> BANNERS = new HashMap<>();

    private static final class Shown {
        ServerBanner banner;
        Identifier texture;
    }

    private ServerRowArt() { }

    public static ServerRows.Row row(String address) { return ServerRows.get(Minecraft.getInstance().gameDirectory.toPath()).row(address); }

    /** The banner behind the whole row, if there is one. */
    public static void banner(GuiGraphics g, ServerRows.Row row, String address, int x, int y, int width, int height) {
        int scale = Minecraft.getInstance().getWindow().getGuiScale();
        ServerBanner banner = row.banner(width * scale, height * scale);
        if (banner == null) return;
        Shown shown = BANNERS.computeIfAbsent(address, a -> new Shown());
        if (shown.banner != banner) upload(shown, banner);
        g.blit(RenderPipelines.GUI_TEXTURED, shown.texture, x, y, 0, 0, width, height, width, height);
    }

    private static void upload(Shown shown, ServerBanner banner) {
        var textures = Minecraft.getInstance().getTextureManager();
        if (shown.texture == null) shown.texture = Identifier.fromNamespaceAndPath("maple_core", "generated/server_banner_" + BANNERS.size());
        NativeImage image = new NativeImage(banner.width, banner.height, false);
        for (int y = 0; y < banner.height; y++) for (int x = 0; x < banner.width; x++) image.setPixel(x, y, banner.argb[y * banner.width + x]);
        // Registering under the same name closes the texture of the size before.
        textures.register(shown.texture, new DynamicTexture(() -> "Maple server banner", image));
        shown.banner = banner;
    }

    /** The flag before the name. @return how far the name moves to the right */
    public static int flag(GuiGraphics g, Font font, ServerRows.Row row, int x, int y, int mouseX, int mouseY, boolean hovered) {
        Country country = row.country();
        if (country == null) return 0;
        float width = SharpImages.flag(g, country, x, y, ServerRows.FLAG_HEIGHT);
        if (hovered && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ServerRows.FLAG_HEIGHT)
            g.setTooltipForNextFrame(List.of(Component.literal(country.name).getVisualOrderText(),
                Component.literal(ServerRows.COUNTRY_HINT).withColor(0xFFA8A8A8).getVisualOrderText()), mouseX, mouseY);
        return ServerRows.NAME_SHIFT;
    }

    /** The star after the name of a partner. */
    public static void star(GuiGraphics g, ServerRows.Row row, int nameEnd, int y, int mouseX, int mouseY, boolean hovered) {
        if (!row.partner()) return;
        int x = nameEnd + ServerRows.STAR_GAP, size = ServerRows.STAR_SIZE;
        SharpImages.icon(g, Icons.PARTNER, x, y, size, ServerRows.STAR_COLOR);
        if (hovered && mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size) g.setTooltipForNextFrame(Component.literal(ServerRows.STAR_HINT), mouseX, mouseY);
    }
}
