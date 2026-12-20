#version 330

// Painted skies: the sphere around the player. The fragment shader gets the direction it looks at.

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec4 Color;

out vec3 skyPos;
out vec4 skyTint;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    skyPos = Position;
    skyTint = Color;
}
