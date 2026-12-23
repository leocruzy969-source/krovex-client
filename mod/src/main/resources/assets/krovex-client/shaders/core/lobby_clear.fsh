#version 330

// Water, glass and ice of the Lobby, laid over the blocks. Water mirrors the sky picture (already painted for this view)
// and, when there is one, the mirror picture of the blocks and people; small waves bend both.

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

uniform sampler2D BlockSampler;
uniform sampler2D SkySampler;
uniform sampler2D MirrorSampler;

in vec2 texCoord;
in vec4 light;
in vec3 place;
in vec4 clip;

out vec4 fragColor;

vec3 toLinear(vec3 c) { return pow(c, vec3(2.2)); }

float wave(vec2 p, float t) {
    return sin(p.x * 1.9 + p.y * 0.8 + t * 0.9) * 0.5 + sin(p.y * 2.7 - p.x * 1.1 - t * 1.2) * 0.3
         + sin((p.x + p.y) * 5.3 + t * 1.9) * 0.14 + sin((p.x - p.y) * 7.9 - t * 2.3) * 0.08;
}

void main() {
    vec4 tex = texture(BlockSampler, texCoord);
    vec3 amount = light.rgb * light.rgb;
    vec3 lit = SkyLight.rgb * amount.x + SunLight.rgb * amount.y + FireLight.rgb * amount.z * 2.0 + SkyLight.w;
    vec3 base = toLinear(tex.rgb);
    float away = clip.w;
    vec3 col;
    float solid;
    if (light.a > 0.5 / 255.0 && light.a < 1.5 / 255.0) {
        float t = Eye.w;
        vec2 p = (floor(place.xz * 16.0) + 0.5) / 16.0;
        float calm = 1.0 / (1.0 + away * 0.05);
        float h = wave(p, t);
        vec2 slope = vec2(wave(p + vec2(0.09, 0.0), t) - h, wave(p + vec2(0.0, 0.09), t) - h) * calm;
        vec3 view = normalize(place - Eye.xyz);
        vec3 n = normalize(vec3(-slope.x * 0.35, 1.0, -slope.y * 0.35));
        vec3 r = reflect(view, n);
        r.y = max(abs(r.y), 0.004);
        vec4 c = ViewProj * vec4(r, 0.0);
        vec2 m = c.w > 0.05 ? c.xy / c.w * 0.5 + 0.5 : vec2(0.5, 0.98);
        m = clamp(m, vec2(0.004), vec2(0.996));
        vec3 above = toLinear(texture(SkySampler, vec2(m.x, m.y * Water.z + Water.w)).rgb);
        vec2 s = clip.xy / clip.w * 0.5 + 0.5 + vec2(slope.x * 0.10, -abs(slope.y) * 0.22 - 0.002);
        s = clamp(s, vec2(0.004), vec2(0.996));
        vec4 twin = texture(MirrorSampler, vec2(s.x, s.y * Water.z + Water.w));
        above = mix(above, toLinear(twin.rgb), twin.a * Extra.y);
        float edge = pow(1.0 - max(dot(-view, n), 0.0), 4.0);
        float shine = 0.16 + 0.78 * edge;
        vec3 deep = (vec3(0.012, 0.040, 0.052) + base * 0.18) * (lit + 0.15);
        deep += FireLight.rgb * amount.z * 0.10 * max(0.0, 0.4 + h);
        col = mix(deep, above, shine);
        solid = 0.80 + 0.18 * edge;
    } else {
        col = base * lit;
        col += Haze.rgb * 0.05;
        solid = max(tex.a * 0.92, 0.10);
    }
    float haze = 1.0 - exp(-Haze.w * away);
    col = mix(col, Haze.rgb, haze);
    vec3 soft = 0.4 + 0.6 * (1.0 - exp(-(max(col, 0.4) - 0.4) / 0.6));
    col = pow(clamp(mix(col, soft, step(0.4, col)), 0.0, 1.0), vec3(1.0 / 2.2));
    fragColor = vec4(col, solid);
}
