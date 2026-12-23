#version 330

// The last step of the Lobby picture: sharp picture (four samples per pixel) + blur, the page blur, darkness, vignette.
// Step.xy = one point of the sharp picture, Step.zw = of the blurred one. Mix.x = page, Mix.y = brightness,
// Mix.z = 1 when there is a blurred picture, Mix.w = brightness of the page blur.

layout(std140) uniform KrovexLobbyPost {
    vec4 Step;
    vec4 Mix;
    vec4 Map;
};

uniform sampler2D SceneSampler;
uniform sampler2D BlurSampler;
uniform sampler2D PageSampler;

in vec2 texCoord;

out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

void main() {
    vec2 uv = vec2(texCoord.x, texCoord.y * Map.x + Map.y);
    vec3 col = vec3(0.0);
    if (Mix.x < 0.999) {
        vec4 s = texture(SceneSampler, uv + Step.xy * vec2(-0.4, -0.4)) + texture(SceneSampler, uv + Step.xy * vec2(0.4, -0.4))
               + texture(SceneSampler, uv + Step.xy * vec2(-0.4, 0.4)) + texture(SceneSampler, uv + Step.xy * vec2(0.4, 0.4));
        s *= 0.25;
        col = s.rgb;
        if (Mix.z > 0.5) {
            vec4 b = texture(BlurSampler, uv + Step.zw * vec2(-0.5, -0.5)) + texture(BlurSampler, uv + Step.zw * vec2(0.5, -0.5))
                   + texture(BlurSampler, uv + Step.zw * vec2(-0.5, 0.5)) + texture(BlurSampler, uv + Step.zw * vec2(0.5, 0.5));
            b *= 0.25;
            float off = abs(s.a * 2.0 - 1.0);
            col = mix(col, b.rgb, max(smoothstep(0.03, 0.22, off), b.a));
        }
    }
    if (Mix.x > 0.001) {
        vec3 page = texture(PageSampler, uv).rgb;
        float grey = dot(page, vec3(0.25, 0.65, 0.10));
        page = mix(vec3(grey), page, 0.85) * Mix.w;
        col = mix(col, page, Mix.x);
    }
    vec2 q = texCoord * 2.0 - 1.0;
    float edge = dot(q * vec2(0.80, 0.72), q * vec2(0.80, 0.72));
    col *= 1.0 - 0.34 * smoothstep(0.25, 1.35, edge);
    col = col * Mix.y + (hash(gl_FragCoord.xy) - 0.5) / 255.0;
    fragColor = vec4(col, 1.0);
}
