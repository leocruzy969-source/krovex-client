#version 330

// The falling weather of the Storm Shader: the places are worked out by the game code, this only puts them on the screen.

layout(std140) uniform KrovexFall {
    mat4 ViewProj;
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
