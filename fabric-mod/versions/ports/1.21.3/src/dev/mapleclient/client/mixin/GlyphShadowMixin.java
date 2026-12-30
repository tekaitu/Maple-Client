package dev.mapleclient.client.mixin;

import dev.mapleclient.client.glyph.MapleGlyph;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/** The Maple leaf has no shadow. A text says so itself since 1.21.4. */
@Mixin(targets = "net.minecraft.client.gui.Font$StringRenderOutput")
public abstract class GlyphShadowMixin {
    @Shadow @Final private boolean dropShadow;

    @Redirect(method = "accept", at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z"), require = 0)
    private boolean maple$noShadow(List<Object> glyphs, Object glyph, int index, Style style, int character) {
        return dropShadow && MapleGlyph.isMaple(style) || glyphs.add(glyph);
    }
}
