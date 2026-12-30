#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>

uniform sampler2D NowSampler;
uniform sampler2D LastSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 now = texture(NowSampler, texCoord);
    vec3 left = texture(LastSampler, texCoord).rgb - now.rgb;
    // The picture has 8 bits per colour. Without a smallest step, rounding would leave the end of every trail on the screen.
    vec3 kept = min(abs(left) * ColorModulator.a, max(abs(left) - 1.0 / 255.0, 0.0));
    fragColor = vec4(now.rgb + sign(left) * kept, now.a);
}
