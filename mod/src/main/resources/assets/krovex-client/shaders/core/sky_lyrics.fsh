#version 330

// Letters are not a picture but distances: red = distance to the edge, green = how near a letter is, blue = depth inside.
// Output is premultiplied: colour with no alpha adds light, colour with alpha covers the sky.

layout(std140) uniform KrovexSkyLyrics {
    mat4 ViewProj;
    vec4 Accent;
    vec4 Look;
    vec4 Pass;
};

uniform sampler2D LetterSampler;

in vec2 spot;
in vec4 tint;
in vec2 sung;
in vec3 slant;

out vec4 fragColor;

const float EM = 96.0;
const float NEAR = 8.0;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float edge(vec3 field) {
    return (field.r - 0.5) * 2.0 * NEAR;
}

void main() {
    int kind = int(tint.a * 255.0 / 64.0 + 0.5);
    float day = Accent.a;
    vec3 accent = Accent.rgb;
    vec3 pale = mix(accent, vec3(1.0), 0.62);
    float glow = Look.x;
    float alpha = tint.r * Pass.x;

    if (kind == 2) {
        float d = dot(spot, spot);
        float soft = max(1.0 - d, 0.0);
        float a = alpha * (soft * soft * 0.55 + smoothstep(0.75, 1.0, soft) * 0.75);
        if (a < 0.003) discard;
        vec3 c = mix(mix(accent, pale, 0.4), vec3(1.0), tint.g);
        fragColor = vec4(c * a * (0.55 + 0.45 * min(glow, 1.4)), a * mix(0.1, 0.85, day));
        return;
    }
    if (kind == 3) {
        // the wall: a sheet of dark glass with a thin line of light around it, sizes in em
        vec2 size = vec2(tint.g * 40.0, tint.b * 20.0);
        vec2 q = abs(spot) - size + 0.7;
        float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 0.7;
        float w = max(fwidth(d), 0.001);
        float inside = smoothstep(w, -w, d);
        float line = smoothstep(0.035 + w, 0.035 - w * 0.3, abs(d + 0.03));
        float high = clamp(spot.y / size.y * 0.5 + 0.5, 0.0, 1.0);
        float a = inside * mix(0.50, 0.70, day) * alpha;
        vec3 c = accent * mix(0.04, 0.15, high * high) * a;
        c += mix(accent, pale, 0.3 + 0.4 * high) * line * alpha * (0.35 + 0.55 * high);
        float halo = max(1.0 - max(d, 0.0), 0.0) * (1.0 - inside);
        c += accent * halo * halo * halo * 0.22 * glow * alpha * (1.0 - 0.6 * day);
        fragColor = vec4(c, max(a, line * alpha * 0.8));
        return;
    }

    vec2 texel = 1.0 / vec2(textureSize(LetterSampler, 0));
    vec3 field = texture(LetterSampler, spot * texel).rgb;
    float gone = tint.g;
    float grain = gone > 0.0 ? noise(spot * 0.085) * 0.55 + noise(spot * 0.23) * 0.45 : 1.0;
    float left = gone > 0.0 ? smoothstep(gone * 1.25 - 0.22, gone * 1.25 - 0.02, grain) : 1.0;
    float burn = gone > 0.0 ? smoothstep(0.0, 0.12, gone) * smoothstep(0.30, 0.0, grain - gone * 1.25 + 0.1) : 0.0;
    float lit = smoothstep(-0.10, 0.10, sung.x);
    float hot = sung.y;
    float shown = mix(tint.b, 1.0, lit);

    if (kind == 0) {
        // around the letters: a shade that lifts them off a bright sky, and the light they give
        float near = field.g;
        float shade = (near * near * 0.42 + smoothstep(0.62, 1.0, near) * 0.30) * mix(0.42, 1.0, day) * mix(0.66, 1.0, lit);
        shade = max(shade, smoothstep(-7.5, -1.0, edge(field)) * 0.80 * day);
        shade *= alpha * shown * (1.0 - gone) * mix(1.0, 0.6, Pass.y);
        float light = pow(near, 3.4) * (0.62 + 0.9 * hot) + near * near * (0.10 + 0.34 * hot);
        light *= alpha * lit * glow * (1.0 - gone * gone) * mix(1.0, 0.34, day);
        vec3 c = mix(accent, pale, 0.25 * near + 0.35 * hot * near);
        if (shade + light < 0.003) discard;
        fragColor = vec4(accent * mix(0.05, 0.13, day) * shade + c * light, clamp(shade + light * 0.16 * day, 0.0, 1.0));
        return;
    }

    float soft = clamp(length(vec2(dFdx(spot.x), dFdy(spot.y))) * 0.75, 0.35, 6.0);
    float d = edge(field);
    float front = smoothstep(-soft, soft, d);

    // the sides of the letters: follow the look into them until it hits
    vec2 inside = vec2(slant.x, -slant.y) * Look.w * EM;
    float side = 0.0;
    float deep = 1.0;
    if (front < 0.99) {
        for (int i = 1; i <= 9; i++) {
            float s = float(i) / 9.0;
            float a = smoothstep(-soft, soft, edge(texture(LetterSampler, (spot + inside * s) * texel).rgb));
            if (a > side) {
                deep = mix(deep, s, (a - side) / max(a, 0.001));
                side = a;
            }
        }
    }

    // the front: lit from above, with a rounded edge
    float up = clamp(slant.z / 0.72 + 0.5, 0.0, 1.0);
    vec2 bump = vec2(field.b - texture(LetterSampler, (spot + vec2(2.0, 0.0)) * texel).b, texture(LetterSampler, (spot + vec2(0.0, 2.0)) * texel).b - field.b);
    float rim = 1.0 - smoothstep(0.0, 5.0, d);
    float shine = clamp(bump.y * 3.2 - bump.x * 1.0, -1.0, 1.0);
    vec3 dark = accent * mix(0.30, 0.22, day);

    vec3 full = mix(mix(accent, vec3(1.0), 0.34), vec3(1.0), smoothstep(0.05, 0.80, up));
    vec3 plain = vec3(1.0);
    vec3 face = mix(full, plain, Look.y);
    face += shine * mix(0.10, 0.16, day);
    face = mix(face, vec3(1.0), clamp(hot * 0.8, 0.0, 1.0));
    vec3 line = mix(mix(accent, pale, 0.15), mix(accent * 0.55, accent, 0.4), day);
    face = mix(face, line, Look.y * (1.0 - smoothstep(2.2 - soft, 2.2 + soft, d)));

    vec3 wait = mix(mix(accent, vec3(1.0), 0.80) * 0.80, vec3(0.97), day) + shine * 0.05;
    float cover = mix(mix(0.76, 0.76, day) * tint.b, 1.0, lit);
    vec3 c = mix(wait, face, lit);
    vec3 wall = mix(mix(accent * 0.62, dark, deep), accent * mix(1.0, 0.7, deep), 0.35 * hot) * mix(0.6, 1.0, lit);

    float a = front + (1.0 - front) * side;
    c = mix(wall, c, front / max(a, 0.001));
    c = mix(c, mix(pale, vec3(1.0), 0.5) * 1.15, burn);
    a *= alpha * cover * left;
    if (a < 0.003) discard;
    fragColor = vec4(c * a, a);
}
