#version 330

// The Lobby picture at a third of the size for the blur: blurry points count more than sharp ones, so that the sharp
// player does not leave a halo. Alpha = signed blur amount like in lobby.fsh.

layout(std140) uniform KrovexLobbyPost {
    vec4 Step;
    vec4 Mix;
    vec4 Map;
};

uniform sampler2D SceneSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = vec2(texCoord.x, texCoord.y * Map.x + Map.y);
    vec4 sum = vec4(0.0);
    float all = 0.0;
    for (int i = 0; i < 4; i++) {
        vec2 o = vec2(float(i & 1), float(i >> 1)) * 2.0 - 1.0;
        vec4 s = texture(SceneSampler, uv + o * Step.xy);
        float b = s.a * 2.0 - 1.0;
        float w = abs(b) + 0.004;
        sum += vec4(s.rgb, b) * w;
        all += w;
    }
    sum /= all;
    fragColor = vec4(sum.rgb, sum.a * 0.5 + 0.5);
}
