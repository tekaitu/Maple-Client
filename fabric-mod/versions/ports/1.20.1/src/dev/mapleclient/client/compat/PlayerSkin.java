package dev.mapleclient.client.compat;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture.Type;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Supplier;

/** What an account wears. The game has a class like this since 1.20.2; before, it kept each part on its own. Render thread only. */
public record PlayerSkin(ResourceLocation texture, ResourceLocation capeTexture, Model model) {
    public enum Model { SLIM, WIDE }

    public static PlayerSkin of(AbstractClientPlayer player) {
        return new PlayerSkin(player.getSkinTextureLocation(), player.getCloakTextureLocation(), model(player.getModelName()));
    }

    /** The same, without a new object while nothing has changed; for every frame. */
    public static PlayerSkin of(AbstractClientPlayer player, PlayerSkin last) {
        return last != null && last.texture == player.getSkinTextureLocation() && last.capeTexture == player.getCloakTextureLocation()
            && last.model == model(player.getModelName()) ? last : of(player);
    }

    /** The skin of an account, and the default one until it is there. */
    public static Supplier<PlayerSkin> of(GameProfile account) { return new Lookup(account); }

    private static Model model(String name) { return "slim".equals(name) ? Model.SLIM : Model.WIDE; }

    private static final class Lookup implements Supplier<PlayerSkin> {
        private PlayerSkin skin;
        private ResourceLocation texture, cape;
        private String model;

        Lookup(GameProfile account) {
            var id = UUIDUtil.getOrCreatePlayerUUID(account);
            texture = DefaultPlayerSkin.getDefaultSkin(id);
            model = DefaultPlayerSkin.getSkinModelName(id);
            Minecraft.getInstance().getSkinManager().registerSkins(account, (type, picture, source) -> {
                if (type == Type.SKIN) {
                    texture = picture;
                    model = source.getMetadata("model");
                } else if (type == Type.CAPE) cape = picture;
                skin = null;
            }, true);
        }

        @Override public PlayerSkin get() {
            if (skin == null) skin = new PlayerSkin(texture, cape, model(model));
            return skin;
        }
    }
}
