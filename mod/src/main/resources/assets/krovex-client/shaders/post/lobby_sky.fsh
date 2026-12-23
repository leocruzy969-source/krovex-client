#version 330

// The painted sky behind the blocks of the Lobby. Mix.x = how far it has faded in over the haze colour (Step.rgb),
// Mix.y = the blur amount to store.

layout(std140) uniform KrovexLobbyPost {
    vec4 Step;
    vec4 Mix;
    vec4 Map;
};

uniform sampler2D SkySampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = vec2(texCoord.x, texCoord.y * Map.x + Map.y);
    vec3 col = mix(Step.rgb, texture(SkySampler, uv * Map.zw + (1.0 - Map.zw) * 0.5).rgb, Mix.x);
    fragColor = vec4(col, Mix.y);
}
