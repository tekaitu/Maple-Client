package dev.mapleclient.client.mod;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

/**
 * Lets worn armour take the same hurt overlay as the body. Vanilla draws every armour layer with "no overlay", so only the body flashes.
 * While one armour piece is being submitted ({@code begin} .. {@code end}, set by HumanoidArmorLayerMixin) the layer renderer asks this
 * class which overlay to use (EquipmentLayerRendererMixin). Only active while the Hit Color module is on; the overlay texture itself is
 * the one Hit Color already paints, so armour gets the chosen colour too. Render thread only.
 */
public final class ArmorTint {
    private ArmorTint() { }

    private static boolean active;
    private static int overlay;

    public static void begin(HumanoidRenderState state) {
        active = false;
        try {
            if (state == null || !PvpHooks.hitColorOn()) return;
            overlay = LivingEntityRenderer.getOverlayCoords(state, 0f);
            active = true;
        } catch (RuntimeException e) {
            active = false;
        }
    }

    public static void end() { active = false; }

    /** The overlay for the armour layer being drawn: the wearer's hurt overlay while tinting, otherwise what the game asked for. */
    public static int overlay(int vanilla) { return active ? overlay : vanilla; }
}
