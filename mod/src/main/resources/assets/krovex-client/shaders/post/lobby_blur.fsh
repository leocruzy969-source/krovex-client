#version 330

// Depth of field of the Lobby: gathers over a disc (even brightness, like a lens). A point only gives colour as far as its
// own blur reaches; points behind the middle one reach no further than the middle one is blurry itself.
// Out: the blurred colour, and in alpha how much blurry foreground lies over this point.

layout(std140) uniform KrovexLobbyPost {
    vec4 Step;
    vec4 Mix;
    vec4 Map;
};

uniform sampler2D HalfSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = vec2(texCoord.x, texCoord.y * Map.x + Map.y);
    vec4 mid = texture(HalfSampler, uv);
    float own = mid.a * 2.0 - 1.0;
    vec3 sum = mid.rgb * 0.02;
    float all = 0.02;
    float near = 0.0;
    float a = 2.4 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    for (int i = 0; i < 36; i++) {
        float r = sqrt((float(i) + 0.5) / 36.0);
        a += 2.3999632;
        vec4 s = texture(HalfSampler, clamp(uv + vec2(cos(a), sin(a)) * r * Step.xy, vec2(0.002), vec2(0.998)));
        float b = s.a * 2.0 - 1.0;
        float reach = abs(b);
        if (b > own) reach = min(reach, abs(own) * 1.4);
        float w = clamp((reach - r) * 7.0 + 0.7, 0.0, 1.0) * smoothstep(0.015, 0.06, reach);
        sum += s.rgb * w;
        all += w;
        near += w * step(b, -0.02);
    }
    fragColor = vec4(sum / all, clamp(near / 36.0 * 2.2, 0.0, 1.0));
}
