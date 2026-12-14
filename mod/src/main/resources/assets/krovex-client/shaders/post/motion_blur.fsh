#version 330

uniform sampler2D InSampler;
uniform sampler2D HistSampler;

layout(std140) uniform KrovexMotion {
    vec4 Amount;
};

in vec2 texCoord;

out vec4 fragColor;

float krovexHash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

void main() {
    vec3 sharp = texture(InSampler, texCoord).rgb;
    vec2 smear = Amount.yz;
    vec3 now = sharp;
    if (dot(smear, smear) > 0.0) {
        float jitter = krovexHash(gl_FragCoord.xy) - 0.5;
        vec3 sum = vec3(0.0);
        float total = 0.0;
        for (int i = 0; i < 12; i++) {
            float t = (float(i) + 0.5 + jitter) / 12.0 - 0.5;
            float weight = 1.0 - abs(t) * 1.3;
            vec2 uv = clamp(texCoord + smear * t, vec2(0.001), vec2(0.999));
            sum += texture(InSampler, uv).rgb * weight;
            total += weight;
        }
        now = sum / total;
    }
    vec3 old = texture(HistSampler, texCoord).rgb;
    float k = clamp(Amount.x, 0.0, 0.9);
    vec3 c = mix(now, old, k);
    if (any(isnan(c)) || any(isinf(c))) {
        c = sharp;
    }
    fragColor = vec4(c, 1.0);
}
