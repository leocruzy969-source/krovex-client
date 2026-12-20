#version 330

// A painted sky drawn flat into a picture (the Gateway title screen): the view is fixed, so the direction is worked out here.

out vec3 skyPos;
out vec4 skyTint;

void main() {
    vec2 q = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2) * 2.0 - 1.0;
    gl_Position = vec4(q, 0.0, 1.0);
    vec3 ahead = vec3(0.8054465, 0.2182296, 0.5510342);
    vec3 side = vec3(-0.5646425, 0.0, 0.8253356);
    vec3 up = vec3(-0.1801126, 0.9758975, -0.1232210);
    skyPos = ahead + side * q.x * 1.4917327 + up * q.y * 0.8390996;
    skyTint = vec4(1.0);
}
