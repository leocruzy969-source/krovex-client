#version 330

// A painted sky drawn flat into a picture for a camera that moves (the Lobby title screen): the axes of the view come with it.

layout(std140) uniform KrovexSkyView {
    vec4 Ahead;
    vec4 Side;
    vec4 Up;
};

out vec3 skyPos;
out vec4 skyTint;

void main() {
    vec2 q = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2) * 2.0 - 1.0;
    gl_Position = vec4(q, 0.0, 1.0);
    skyPos = Ahead.xyz + Side.xyz * q.x + Up.xyz * q.y;
    skyTint = vec4(1.0);
}
