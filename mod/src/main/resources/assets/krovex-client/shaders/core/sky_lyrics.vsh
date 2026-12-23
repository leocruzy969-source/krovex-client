#version 330

// The sky lyrics: glow, letters, sparks and the veil behind the karaoke wall. Places are blocks around the camera.

layout(std140) uniform KrovexSkyLyrics {
    mat4 ViewProj;
    vec4 Accent;
    vec4 Look;
    vec4 Pass;
};

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

out vec2 spot;
out vec4 tint;
out vec2 sung;
out vec3 slant;

void main() {
    gl_Position = ViewProj * vec4(Position, 1.0);
    spot = UV0;
    tint = Color;
    sung = vec2(UV2) / 1000.0;
    slant = vec3(Normal.xy * 1.5, Normal.z);
}
