package dev.mapleclient.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.client.render.GlintColor;
import net.minecraft.client.renderer.RenderType;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Enchantment Glint: every shine, on items, armour, in the world and in menus, is drawn here. */
@Mixin(RenderType.class)
public abstract class RenderTypeMixin {
    @Unique private static final Vector4fc WHITE = new Vector4f(1, 1, 1, 1);

    @Unique private boolean maple$isGlint() {
        Object self = this;
        return self == RenderType.glint() || self == RenderType.glintTranslucent() || self == RenderType.entityGlint() || self == RenderType.armorEntityGlint();
    }

    @Inject(method = "draw", at = @At("HEAD"), cancellable = true, require = 0)
    private void maple$hideGlint(MeshData mesh, CallbackInfo ci) {
        if (maple$isGlint() && PvpHooks.glintHidden()) {
            mesh.close();
            ci.cancel();
        }
    }

    @Inject(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderType;setupRenderState()V", shift = At.Shift.AFTER), require = 0)
    private void maple$tintGlint(MeshData mesh, CallbackInfo ci) {
        if (!maple$isGlint()) return;
        RenderSystem.setShaderTexture(0, GlintColor.picture(RenderSystem.getShaderTexture(0)));
        Vector4fc color = GlintColor.tint(WHITE);
        RenderSystem.setShaderColor(color.x(), color.y(), color.z(), color.w());
    }

    @Inject(method = "draw", at = @At("RETURN"), require = 0)
    private void maple$plainAgain(MeshData mesh, CallbackInfo ci) { if (maple$isGlint()) RenderSystem.setShaderColor(1, 1, 1, 1); }
}
