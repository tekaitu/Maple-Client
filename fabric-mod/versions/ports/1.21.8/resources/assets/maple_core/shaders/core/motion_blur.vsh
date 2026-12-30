#version 150

// Up to 1.21.8 Minecraft has no full-screen triangle, so this one covers the screen with the game's own unit rectangle.
in vec3 Position;

out vec2 texCoord;

void main() {
    gl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);
    texCoord = Position.xy;
}
