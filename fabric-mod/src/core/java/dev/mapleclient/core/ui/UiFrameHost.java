package dev.mapleclient.core.ui;

import dev.mapleclient.core.render.Canvas;

/**
 * What one Minecraft version must supply to show a Maple-UI frame. Rounded surfaces, borders and shadows are not listed here on
 * purpose: {@link UiFrame} draws them through {@link Canvas} with the shared {@code Shapes} code, so they rasterize identically
 * on every version. Only operations that genuinely depend on the host's fonts, textures or shaders belong in this interface.
 */
public interface UiFrameHost {
    int ALIGN_LEFT = 0;
    int ALIGN_CENTER = 1;
    int ALIGN_RIGHT = 2;

    int WEIGHT_REGULAR = 0;
    int WEIGHT_MEDIUM = 1;
    int WEIGHT_BOLD = 2;

    /** Primitive drawing for the current frame, in the frame's logical GUI coordinates. */
    Canvas canvas();

    /** Draws one line of text. {@code x} is the left edge, centre or right edge according to {@code align}. */
    void text(String value, float x, float y, int argb, float fontSize, int weight, int align);

    /** Two-colour linear gradient, left to right when {@code horizontal}, otherwise top to bottom. */
    void gradient(float x, float y, float width, float height, int startArgb, int endArgb, boolean horizontal);

    /** Blurs what is already on screen under the rectangle, whose corners are rounded by {@code corner}. Hosts without the capability do nothing. */
    void backdropBlur(float x, float y, float width, float height, float radius, float corner);

    /** Draws a texture the host registered under {@code handle}. Unknown handles are ignored. */
    void texture(int handle, float x, float y, float width, float height, int tintArgb);

    /** Draws host-owned content, such as a live HUD element, inside the rectangle. */
    void hostWidget(int id, float x, float y, float width, float height, int flags);
}
