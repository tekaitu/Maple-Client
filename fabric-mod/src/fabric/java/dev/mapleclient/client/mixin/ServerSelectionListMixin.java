package dev.mapleclient.client.mixin;

import dev.mapleclient.client.runtime.MapleServerListAccess;
import dev.mapleclient.client.ui.ServerListLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Exposes inherited {@code addEntry} and {@code removeEntry} on {@link ServerSelectionList} via
 * {@link MapleServerListAccess}. Extending {@link ObjectSelectionList} gives legal Java access to the
 * protected superclass methods while keeping callers typed strictly against the public
 * {@link ServerSelectionList.Entry}. On Maple's server page the list also takes the look of the theme.
 */
@Mixin(ServerSelectionList.class)
public abstract class ServerSelectionListMixin
    extends ObjectSelectionList<ServerSelectionList.Entry>
    implements MapleServerListAccess {

    protected ServerSelectionListMixin(Minecraft minecraft, int width, int height, int y, int itemHeight) {
        super(minecraft, width, height, y, itemHeight);
    }

    @Inject(method = "getRowWidth", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$rowWidth(CallbackInfoReturnable<Integer> cir) { if (ServerListLook.applies()) cir.setReturnValue(ServerListLook.rowWidth(width)); }

    @Override protected int scrollBarX() { return ServerListLook.applies() ? ServerListLook.scrollBarX(getRight()) : super.scrollBarX(); }
    @Override protected void renderListBackground(GuiGraphics g) { if (!ServerListLook.applies()) super.renderListBackground(g); }
    @Override protected void renderListSeparators(GuiGraphics g) { if (!ServerListLook.applies()) super.renderListSeparators(g); }

    @Override protected void renderListItems(GuiGraphics g, int mouseX, int mouseY, float delta) {
        ServerListLook.begin();
        try { super.renderListItems(g, mouseX, mouseY, delta); } finally { ServerListLook.end(); }
    }

    @Override protected void renderScrollbar(GuiGraphics g, int mouseX, int mouseY) {
        if (!ServerListLook.applies()) super.renderScrollbar(g, mouseX, mouseY);
        else if (scrollbarVisible()) ServerListLook.scrollBar(g, scrollBarX(), scrollBarY(), scrollerHeight());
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
