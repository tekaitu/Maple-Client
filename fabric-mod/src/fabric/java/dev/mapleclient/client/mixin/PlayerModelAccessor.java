package dev.mapleclient.client.mixin;

import net.minecraft.client.model.player.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerModel.class)
public interface PlayerModelAccessor {
    /** Whether the arms are 3 pixels wide. */
    @Accessor("slim")
    boolean maple$slim();
}
