package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.LegacyServerRow;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.widget.ServerEntry;
import net.minecraft.client.network.ServerInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A star, a banner and a flag in the rows of Minecraft's server list. The name is the first thing that a row draws, so the banner comes before it. */
@Mixin(ServerEntry.class)
abstract class ServerRowMixin {
    @Shadow @Final private MultiplayerScreen parent;
    @Shadow @Final private ServerInfo serverInfo;

    @Redirect(method = "render", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/font/TextRenderer;draw(Ljava/lang/String;III)I"))
    private int maple$name(TextRenderer font, String name, int nameX, int nameY, int color, int index, int x, int y, int width, int height, int mouseX, int mouseY, boolean hovered) {
        return font.draw(name, LegacyServerRow.draw(parent, font, serverInfo.address, name, nameX, nameY, x, y, width, height, mouseX, mouseY), nameY, color);
    }
}
