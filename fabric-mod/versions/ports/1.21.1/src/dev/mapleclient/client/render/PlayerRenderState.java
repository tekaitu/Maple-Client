package dev.mapleclient.client.render;

import dev.mapleclient.client.cosmetics.MapleAvatarRenderStateAccess;
import dev.mapleclient.client.cosmetics.MapleCosmeticManager;
import dev.mapleclient.core.visual.SkinShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * What Maple needs to know about a player while the game draws them. The game has such a state itself since 1.21.2; before, players
 * are drawn one after the other straight from the entity, so one object is filled again for each. Render thread only.
 */
public final class PlayerRenderState implements MapleAvatarRenderStateAccess, RaisedSkin {
    private static final PlayerRenderState NOW = new PlayerRenderState();

    public PlayerSkin skin;
    public boolean isInvisible, isSpectator, appearsGlowing;
    public boolean showHat, showJacket, showLeftPants, showRightPants, showLeftSleeve, showRightSleeve, showCape;
    public double distanceToCameraSq;
    public float ageInTicks, walkAnimationSpeed, capeFlap, capeLean, capeLean2;
    public ItemStack headItem = ItemStack.EMPTY, chestItem = ItemStack.EMPTY, legsItem = ItemStack.EMPTY;

    private UUID player;
    private List<MapleCosmeticManager.RenderableCosmetic> cosmetics = List.of();
    private boolean capeShown;
    private SkinShape shape;
    private int pieces;

    private PlayerRenderState() { }

    /** The player that is being drawn now. */
    public static PlayerRenderState now() { return NOW; }

    public static PlayerRenderState fill(AbstractClientPlayer player, float partial) {
        PlayerRenderState state = NOW;
        Minecraft mc = Minecraft.getInstance();
        state.player = player.getUUID();
        state.skin = player.getSkin();
        state.isInvisible = player.isInvisible();
        state.isSpectator = player.isSpectator();
        state.appearsGlowing = mc.shouldEntityAppearGlowing(player);
        state.showHat = player.isModelPartShown(PlayerModelPart.HAT);
        state.showJacket = player.isModelPartShown(PlayerModelPart.JACKET);
        state.showLeftPants = player.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
        state.showRightPants = player.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
        state.showLeftSleeve = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        state.showRightSleeve = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        state.showCape = player.isModelPartShown(PlayerModelPart.CAPE);
        state.distanceToCameraSq = mc.getEntityRenderDispatcher().distanceToSqr(player);
        state.ageInTicks = player.tickCount + partial;
        state.walkAnimationSpeed = player.isPassenger() ? 0 : Math.min(1, player.walkAnimation.speed(partial));
        state.headItem = player.getItemBySlot(EquipmentSlot.HEAD);
        state.chestItem = player.getItemBySlot(EquipmentSlot.CHEST);
        state.legsItem = player.getItemBySlot(EquipmentSlot.LEGS);
        state.cape(player, partial);
        return state;
    }

    /** As the game's own cape moves. */
    private void cape(AbstractClientPlayer player, float partial) {
        double x = Mth.lerp(partial, player.xCloakO, player.xCloak) - Mth.lerp(partial, player.xo, player.getX());
        double y = Mth.lerp(partial, player.yCloakO, player.yCloak) - Mth.lerp(partial, player.yo, player.getY());
        double z = Mth.lerp(partial, player.zCloakO, player.zCloak) - Mth.lerp(partial, player.zo, player.getZ());
        float body = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        double sin = Mth.sin(body), cos = -Mth.cos(body);
        capeFlap = Mth.clamp((float) y * 10, -6, 32)
            + Mth.sin(Mth.lerp(partial, player.walkDistO, player.walkDist) * 6) * 32 * Mth.lerp(partial, player.oBob, player.bob) + (player.isCrouching() ? 25 : 0);
        capeLean = Mth.clamp((float) (x * sin + z * cos) * 100, 0, 150);
        capeLean2 = Mth.clamp((float) (x * cos - z * sin) * 100, -20, 20);
    }

    @Override public UUID maple$getPlayerUuid() { return player; }
    @Override public void maple$setPlayerUuid(UUID uuid) { player = uuid; }
    @Override public List<MapleCosmeticManager.RenderableCosmetic> maple$getCosmetics() { return cosmetics; }
    @Override public void maple$setCosmetics(List<MapleCosmeticManager.RenderableCosmetic> cosmetics) { this.cosmetics = cosmetics == null ? List.of() : cosmetics; }
    @Override public boolean maple$capeShown() { return capeShown; }
    @Override public void maple$setCapeShown(boolean shown) { capeShown = shown; }
    @Override public SkinShape maple$shape() { return shape; }
    @Override public boolean maple$raised(SkinShape.Part part) { return (pieces & 1 << part.ordinal()) != 0; }
    @Override public void maple$raise(SkinShape shape, int pieces) { this.shape = shape; this.pieces = pieces; }
}
