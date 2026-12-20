#version 330

// The Gateway title screen: a stone hall whose light was worked out beforehand, with the live sky in the round opening and
// mirrored in the wet floor. The hall pictures hold lantern light and sky light apart, so the stone takes the colour of any sky.

layout(std140) uniform KrovexGateway {
    vec4 Info;
    vec4 SkyLight;
    vec4 SunLight;
    vec4 SkyMap;
    vec4 PlayerRect;
    vec4 PlayerLight;
};

uniform sampler2D SkySampler;
uniform sampler2D LampSampler;
uniform sampler2D StoneSampler;
uniform sampler2D MaskSampler;
uniform sampler2D PlayerSampler;

in vec2 texCoord;

out vec4 fragColor;

vec3 toLinear(vec3 c) { return pow(c, vec3(2.2)); }

vec3 sky(vec2 p) {
    return toLinear(texture(SkySampler, clamp(p, 0.002, 0.998) * SkyMap.xy + SkyMap.zw).rgb) * Info.z;
}

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

void main() {
    float t = Info.x;
    vec2 p = vec2(texCoord.x, 1.0 - texCoord.y);
    vec4 mask = texture(MaskSampler, p);
    float flicker = 1.0 + 0.025 * sin(t * 7.3) * sin(t * 3.1 + 1.7) + 0.02 * sin(t * 11.9 + 0.6);
    vec3 col = toLinear(texture(LampSampler, p).rgb) * 3.0 * flicker;
    col += toLinear(texture(StoneSampler, p).rgb) * 1.3 * SkyLight.rgb;
    col += mask.b * mask.b * 0.2 * SunLight.rgb;
    col += mask.r * sky(texCoord);

    // the floor: mirror the view in the water, with slow ripples
    float wet = mask.g;
    vec2 q = (texCoord * 2.0 - 1.0) * vec2(1.4917327, 0.8390996);
    vec3 d = vec3(q.x, q.y * 0.9758975 + 0.2182296, 0.9758975 - q.y * 0.2182296);
    vec2 bend = vec2(0.0);
    if (d.y < -0.01) {
        vec2 ground = d.xz * (1.45 / -d.y);
        bend.x = 0.007 * sin(ground.x * 5.0 + ground.y * 2.3 + t * 0.9) + 0.005 * sin(ground.y * 9.0 - ground.x * 3.0 - t * 1.3);
        bend.y = 0.004 * sin(ground.x * 3.1 - ground.y * 4.7 + t * 1.1);
        if (wet > 0.004) {
            vec3 r = vec3(d.x, -d.y, d.z) + vec3(bend.x, bend.y, 0.0) * length(d);
            float f = r.z * 0.9758975 + r.y * 0.2182296;
            vec2 m = vec2(r.x, r.y * 0.9758975 - r.z * 0.2182296) / f / vec2(1.4917327, 0.8390996) * 0.5 + 0.5;
            col += wet * sky(m);
        }
    }

    // the player and their mirror image (upper and lower half of one picture)
    vec2 b = (p - PlayerRect.xy) / PlayerRect.zw;
    if (b.x > 0.0 && b.x < 1.0 && b.y > 0.0 && b.y < 1.0) {
        vec2 mb = vec2(clamp(b.x + bend.x * 3.0, 0.004, 0.996), clamp(b.y, 0.004, 0.996) * 0.5 + 0.5);
        vec4 twin = texture(PlayerSampler, mb);
        float s = twin.a * smoothstep(0.02, 0.10, mask.a) * step(d.y, -0.01);
        col = mix(col, toLinear(twin.rgb) * PlayerLight.rgb * 0.75 + col * 0.12, s * mix(0.35, 0.9, mask.a));
        vec4 body = texture(PlayerSampler, vec2(clamp(b.x, 0.004, 0.996), clamp(b.y, 0.004, 0.996) * 0.5));
        col = mix(col, toLinear(body.rgb) * PlayerLight.rgb, body.a);
    }

    vec3 soft = 0.6 + 0.4 * (1.0 - exp(-(max(col, 0.6) - 0.6) / 0.4));
    col = mix(col, soft, step(0.6, col));
    col = pow(clamp(col, 0.0, 1.0), vec3(1.0 / 2.2)) + (hash(gl_FragCoord.xy) - 0.5) / 255.0;
    fragColor = vec4(col * Info.y, 1.0);
}
