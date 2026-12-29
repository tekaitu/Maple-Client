package dev.mapleclient.client.cosmetics;

import java.util.List;
import java.util.UUID;

/** Duck interface mixed onto {@code AvatarRenderState} to carry per-frame player cosmetic render data. */
public interface MapleAvatarRenderStateAccess {
    UUID maple$getPlayerUuid();
    void maple$setPlayerUuid(UUID uuid);
    List<MapleCosmeticManager.RenderableCosmetic> maple$getCosmetics();
    void maple$setCosmetics(List<MapleCosmeticManager.RenderableCosmetic> cosmetics);
    /** Whether a cape among the cosmetics is drawn, in place of the game's own. */
    boolean maple$capeShown();
    void maple$setCapeShown(boolean shown);
}
