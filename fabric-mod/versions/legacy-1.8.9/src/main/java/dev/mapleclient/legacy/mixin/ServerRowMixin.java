package dev.mapleclient.legacy.mixin;

import dev.mapleclient.legacy.ui.LegacyServerList;
import net.minecraft.client.gui.screen.multiplayer.LanScanWidget;
import net.minecraft.client.gui.widget.LanServerEntry;
import net.minecraft.client.gui.widget.ServerEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** The game writes the rows of its server list for a black background. On Maple's page they take the colours of the theme. */
@Mixin({ServerEntry.class, LanServerEntry.class, LanScanWidget.class})
abstract class ServerRowMixin {
    @ModifyConstant(method = "render", constant = @Constant(intValue = 0xFFFFFF))
    private int maple$name(int color) { return LegacyServerList.nameColor(color); }

    @ModifyConstant(method = "render", constant = @Constant(intValue = 0x808080))
    private int maple$plain(int color) { return LegacyServerList.plainColor(color); }

    /** The address of a game on the player's own network; the other rows have none. */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 0x303030), require = 0)
    private int maple$address(int color) { return LegacyServerList.plainColor(color); }
}
