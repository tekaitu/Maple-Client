package dev.mapleclient.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.mapleclient.client.ui.ServerRowArt;
import dev.mapleclient.core.runtime.HookId;
import dev.mapleclient.core.runtime.HookRegistry;
import dev.mapleclient.core.server.ServerRows;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A star, a banner and a flag in the rows of Minecraft's server list. The name is the first thing that a row draws, so the banner comes before it. */
@Mixin(ServerSelectionList.OnlineServerEntry.class)
abstract class ServerRowMixin {
    @Shadow @Final private ServerData serverData;

    @WrapOperation(method = "renderContent", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"))
    private void maple$name(GuiGraphics g, Font font, String name, int x, int y, int color, Operation<Void> draw, GuiGraphics same, int mouseX, int mouseY, boolean hovered, float delta) {
        HookRegistry.recordRan(HookId.SERVER_LIST_ACCESS);
        var entry = (ServerSelectionList.OnlineServerEntry) (Object) this;
        ServerRows.Row row = ServerRowArt.row(serverData.ip);
        ServerRowArt.banner(g, row, serverData.ip, entry.getContentX(), entry.getContentY(), entry.getContentWidth(), entry.getContentHeight());
        x += ServerRowArt.flag(g, font, row, x, y, mouseX, mouseY, hovered);
        draw.call(g, font, name, x, y, color);
        ServerRowArt.star(g, row, x + font.width(name), y, mouseX, mouseY, hovered);
    }
}
