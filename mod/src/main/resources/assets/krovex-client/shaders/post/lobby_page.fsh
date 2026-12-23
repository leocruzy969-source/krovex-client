#version 330

// A strong even blur behind a full page of the Lobby: first a small copy (Mix.x = 0), then across, then down (Step.xy).

layout(std140) uniform KrovexLobbyPost {
    vec4 Step;
    vec4 Mix;
    vec4 Map;
};

uniform sampler2D FromSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = vec2(texCoord.x, texCoord.y * Map.x + Map.y);
    vec3 sum = vec3(0.0);
    float all = 0.0;
    if (Mix.x < 0.5) {
        for (int i = 0; i < 16; i++) {
            vec2 o = vec2(float(i & 3), float(i >> 2)) - 1.5;
            sum += texture(FromSampler, uv + o * Step.xy).rgb;
        }
        all = 16.0;
    } else {
        for (int i = -7; i <= 7; i++) {
            float w = exp(-float(i * i) * 0.045);
            sum += texture(FromSampler, clamp(uv + Step.xy * float(i), vec2(0.002), vec2(0.998))).rgb * w;
            all += w;
        }
    }
    fragColor = vec4(sum / all, 1.0);
}
