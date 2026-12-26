#version 330

// The Lobby title screen: blocks and people. Eye.w = seconds. The last vertex colour byte tells the surface:
// 0 = glows by itself, 1 = water, 2 = plant (this corner stands still), 3 = plant (this corner sways),
// 4..124 = normal (the way it faces; six of them, see sideOf, are only drawn from that side, so that the two sides of a flat
// leaf do not flicker), 127 = a flame, 128..255 = lit already (how solid a person is who comes or goes).
//
// KrovexLobbyFires is only filled while some fire is not as bright as in the baked light. Every matrix holds four fires: its
// columns are their x, y, z and strength. A corner then gets its share of each by place, distance and the way it faces.
// Arrays would be shorter, but VulkanMod cannot read them in a block.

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

layout(std140) uniform KrovexLobbyFires {
    vec4 Groups;
    vec4 LevelA;
    vec4 LevelB;
    vec4 LevelC;
    vec4 LevelD;
    vec4 LevelE;
    vec4 LevelF;
    mat4 FireA;
    mat4 FireB;
    mat4 FireC;
    mat4 FireD;
    mat4 FireE;
    mat4 FireF;
};

in vec3 Position;
in vec2 UV0;
in vec4 Color;

out vec2 texCoord;
out vec4 light;
out vec3 place;
out vec4 clip;
out float lamp;

// The straight ways of quads that are only drawn from the side they face (LobbyGeometry.facing gives these numbers).
vec4 sideOf(float kind) {
    if (kind == 65.0) return vec4(0.0, 1.0, 0.0, 1.0);
    if (kind == 4.0) return vec4(0.0, -1.0, 0.0, 1.0);
    if (kind == 120.0) return vec4(1.0, 0.0, 0.0, 1.0);
    if (kind == 10.0) return vec4(-1.0, 0.0, 0.0, 1.0);
    if (kind == 80.0) return vec4(0.0, 0.0, 1.0, 1.0);
    if (kind == 70.0) return vec4(0.0, 0.0, -1.0, 1.0);
    return vec4(0.0);
}

vec4 normalOf(float kind) {
    if (kind < 1.5 && kind > 0.5) return vec4(0.0, 1.0, 0.0, 1.0);
    if (kind < 3.5 || kind > 124.5) return vec4(0.0);
    float n = floor(kind - 3.5), a = floor((n + 0.5) / 11.0);
    vec2 f = vec2(a, n - a * 11.0) / 5.0 - 1.0;
    float up = 1.0 - abs(f.x) - abs(f.y);
    if (up < 0.0) f = (1.0 - abs(f.yx)) * vec2(f.x < 0.0 ? -1.0 : 1.0, f.y < 0.0 ? -1.0 : 1.0);
    return vec4(normalize(vec3(f.x, up, f.y)), 1.0);
}

vec4 shares(mat4 fires, vec4 level, vec4 n) {
    vec4 dx = fires[0] - Position.x, dy = fires[1] - Position.y, dz = fires[2] - Position.z;
    vec4 d2 = dx * dx + dy * dy + dz * dz + 0.0001;
    vec4 face = n.w > 0.5 ? max((dx * n.x + dy * n.y + dz * n.z) / sqrt(d2), 0.0) : vec4(0.5);
    vec4 warm = fires[3] * (0.18 + 0.82 * face) * 2.2 / (1.0 + 0.55 * d2);
    vec4 own = step(d2, vec4(2.9)) / (0.01 + d2 * d2);
    return vec4(dot(warm, vec4(1.0)), dot(warm, level - 1.0), dot(own, vec4(1.0)), dot(own, level));
}

void main() {
    vec3 p = Position;
    float kind = floor(Color.a * 255.0 + 0.5);
    if (kind == 3.0) {
        float t = Eye.w;
        p.x += 0.030 * sin(t * 1.3 + p.x * 0.7 + p.z * 0.5) + 0.014 * sin(t * 2.7 + p.z * 1.9 + p.y);
        p.z += 0.024 * sin(t * 1.1 + p.z * 0.8 - p.x * 0.4 + 1.7) + 0.012 * sin(t * 3.1 + p.x * 2.1);
    }
    clip = ViewProj * vec4(p, 1.0);
    vec4 n = sideOf(kind);
    if (n.w > 0.5) {
        vec3 from = Eye.xyz;
        if (Extra.x > 0.5) from.y = 2.0 * Water.x - from.y;
        if (dot(n.xyz, from - p) < 0.0) clip = vec4(2.0, 2.0, 2.0, 1.0);
    } else {
        n = normalOf(kind);
    }
    gl_Position = clip;
    texCoord = UV0;
    light = Color;
    place = p;
    lamp = 1.0;
    if (Groups.x > 0.5 && kind < 127.5) {
        vec4 sum = shares(FireA, LevelA, n);
        if (Groups.x > 1.5) sum += shares(FireB, LevelB, n);
        if (Groups.x > 2.5) sum += shares(FireC, LevelC, n);
        if (Groups.x > 3.5) sum += shares(FireD, LevelD, n);
        if (Groups.x > 4.5) sum += shares(FireE, LevelE, n);
        if (Groups.x > 5.5) sum += shares(FireF, LevelF, n);
        // Groups.y = 1 when there are more fires than were told: a corner that another one lights then keeps its light
        float whole = max(sum.x, 2.0 * Color.b * Color.b * Groups.y);
        light.b *= sqrt(clamp(1.0 + sum.y / max(whole, 0.00001), 0.0, 4.0));
        if (sum.z > 0.0) lamp = sum.w / sum.z;
    }
}
