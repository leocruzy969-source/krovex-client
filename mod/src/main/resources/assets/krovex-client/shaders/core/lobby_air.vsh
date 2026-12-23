#version 330

// Everything soft in the Lobby: shadows under people, embers, petals, snow, fireflies, the glow around lamps, short effects.

layout(std140) uniform KrovexLobby {
    mat4 ViewProj;
    vec4 Eye;
    vec4 SkyLight;
    vec4 SunLight;
    vec4 FireLight;
    vec4 Haze;
    vec4 Lens;
    vec4 Water;
    vec4 Extra;
};

in vec3 Position;
in vec2 UV0;
in vec4 Color;

out vec2 texCoord;
out vec4 tint;

void main() {
    gl_Position = ViewProj * vec4(Position, 1.0);
    texCoord = UV0;
    tint = Color;
}
