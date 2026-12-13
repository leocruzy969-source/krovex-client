#version 330

uniform sampler2D InSampler;
uniform sampler2D HistSampler;

layout(std140) uniform KrovexMotion {
    vec4 Amount;
};

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 now = texture(InSampler, texCoord).rgb;
    vec3 old = texture(HistSampler, texCoord).rgb;
    float k = clamp(Amount.x, 0.0, 0.9);
    vec3 c = mix(now, old, k);
    if (any(isnan(c)) || any(isinf(c))) {
        c = now;
    }
    fragColor = vec4(c, 1.0);
}
