package dev.mapleclient.client.runtime;

import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;

/**
 * Duck interface mixed into {@link ServerSelectionList} by {@code ServerSelectionListMixin}
 * so {@code MapleJoinMultiplayerScreen} can insert and remove partner rows using the public
 * {@link ServerSelectionList.Entry} type without an access widener or referencing protected
 * {@code AbstractSelectionList.Entry}.
 */
public interface MapleServerListAccess {
    int maple$addEntry(ServerSelectionList.Entry entry);

    void maple$removeEntry(ServerSelectionList.Entry entry);
}
