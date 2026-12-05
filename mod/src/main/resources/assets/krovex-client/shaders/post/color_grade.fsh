#version 330

uniform sampler2D InSampler;

// Params: x saturation (1 = unchanged), y contrast (1), z warmth (-1 cool .. +1 warm), w shadows (-1 crush .. +1 lift)
// Extra: x brightness (1 = unchanged), y tint strength (0 = none)
// Tint: rgb tint colour
// (no comments inside the block: the VulkanMod shader converter cannot parse them)
layout(std140) uniform GradeConfig {
    vec4 Params;
    vec4 Extra;
    vec4 Tint;
};

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 c = texture(InSampler, texCoord).rgb;
    // Tint.w is always 1 when the settings buffer arrived; if a driver hands us zeros, leave the picture alone
    if (Tint.w < 0.5) { fragColor = vec4(c, 1.0); return; }
    float saturation = Params.x, contrast = Params.y, warmth = Params.z, shadows = Params.w;
    float luma = dot(c, vec3(0.2126, 0.7152, 0.0722));
    float dark = 1.0 - smoothstep(0.0, 0.55, luma);          // 1 in the shadows, 0 in the lights
    c += shadows * 0.18 * dark;
    c = mix(vec3(luma), c, saturation);
    c = (c - 0.5) * contrast + 0.5;
    c *= vec3(1.0 + 0.14 * warmth, 1.0 + 0.03 * warmth, 1.0 - 0.14 * warmth);
    c *= Extra.x;                                              // brightness
    c = max(c, vec3(0.0));                                     // saturation / contrast can push a channel below 0: sqrt() below would give NaN
    // tint (the designs soft-light overlay of hsla(hue, 90%, 55%, strength * .7))
    float strength = clamp(Extra.y, 0.0, 1.0) * 0.7;
    vec3 soft = mix(2.0 * c * Tint.rgb + c * c * (1.0 - 2.0 * Tint.rgb), sqrt(c) * (2.0 * Tint.rgb - 1.0) + 2.0 * c * (1.0 - Tint.rgb), step(0.5, Tint.rgb));
    c = mix(c, soft, strength);
    if (any(isnan(c))) c = texture(InSampler, texCoord).rgb;   // never output NaN (black on some drivers)
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}