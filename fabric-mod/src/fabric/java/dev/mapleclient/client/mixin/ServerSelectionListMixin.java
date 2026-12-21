package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleServerListAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Exposes inherited {@code addEntry} and {@code removeEntry} on {@link ServerSelectionList} via
 * {@link MapleServerListAccess}. Extending {@link ObjectSelectionList} gives legal Java access to the
 * protected superclass methods while keeping callers typed strictly against the public
 * {@link ServerSelectionList.Entry}.
 */
@Mixin(ServerSelectionList.class)
public abstract class ServerSelectionListMixin
    extends ObjectSelectionList<ServerSelectionList.Entry>
    implements MapleServerListAccess {

    protected ServerSelectionListMixin(Minecraft minecraft, int width, int height, int y, int itemHeight) {
        super(minecraft, width, height, y, itemHeight);
    }

    @Override
    public int maple$addEntry(ServerSelectionList.Entry entry) {
        return this.addEntry(entry);
    }

    @Override
    public void maple$removeEntry(ServerSelectionList.Entry entry) {
        this.removeEntry(entry);
    }
}
