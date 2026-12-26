#version 330

// Weapon Skins: paints one weapon picture again with something alive inside its blade or head. The outline, the guard and
// the handle are copied as they are. See visuals/SkinPainter (numbers) and visuals/SkinShapes (PlanSampler).
// Rules: no apostrophes anywhere and no comments inside the uniform block (the VulkanMod converter cannot parse them).
// Clock: seconds, strength, 1 = the target is upside down, style. Colour: the colour, w = samples a pixel (1 or 4).
// Metal: the light colour of the material, w = 1 when the sky picture starts at its bottom. Size: the picture in the
// pixels of the weapon, z = kind, w = 1 when there is a sky picture. Axis: where the blade begins and the way to its tip.
// Span: x = its length.

layout(std140) uniform KrovexSkin {
    vec4 Clock;
    vec4 Colour;
    vec4 Metal;
    vec4 Size;
    vec4 Axis;
    vec4 Span;
};

uniform sampler2D ItemSampler;
uniform sampler2D PlanSampler;
uniform sampler2D SkySampler;

in vec2 texCoord;

out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec2 hash22(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.xx + q.yz) * q.zy);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amp = 0.53;
    for (int i = 0; i < 4; i++) {
        sum += amp * noise(p);
        p = mat2(0.80, 0.60, -0.60, 0.80) * p * 2.03 + 7.1;
        amp *= 0.5;
    }
    return sum;
}

// distance to the nearest crystal point, to the border between two crystals, and a number of the crystal
vec3 cells(vec2 p) {
    vec2 i = floor(p);
    float one = 9.0;
    float two = 9.0;
    float id = 0.0;
    for (int b = -1; b <= 1; b++) {
        for (int a = -1; a <= 1; a++) {
            vec2 c = i + vec2(float(a), float(b));
            float d = length(c + hash22(c) - p);
            if (d < one) {
                two = one;
                one = d;
                id = hash(c + 3.7);
            } else if (d < two) {
                two = d;
            }
        }
    }
    return vec3(one, two - one, id);
}

// small lights that blink softly; many = cells for each blade length
float stars(vec2 p, float many, float share, float t) {
    vec2 g = p * many;
    vec2 i = floor(g);
    vec2 r = hash22(i + 11.3);
    float d = length(g - i - 0.2 - 0.6 * r);
    float on = step(1.0 - share, hash(i + 5.1));
    return on * exp(-d * d * 26.0) * (0.55 + 0.45 * sin(t * (1.1 + 2.0 * r.x) + 40.0 * r.y));
}

vec3 spectrum(float x) {
    return 0.5 + 0.5 * cos(6.2831853 * (x + vec3(0.0, 0.33, 0.67)));
}

vec3 sky(vec2 p) {
    vec2 at = vec2(0.5 + p.x * 0.86, 0.10 + p.y * 0.86);
    if (Metal.w < 0.5) at.y = 1.0 - at.y;
    vec3 c = texture(SkySampler, clamp(at, 0.004, 0.996)).rgb;
    float l = dot(c, vec3(0.30, 0.55, 0.15));
    c = max(mix(vec3(l), c, 1.32), 0.0);
    c = pow(c, vec3(1.0 - 0.20 * exp(-l * 4.0))) * (1.0 + 0.85 * exp(-l * 4.5));
    return c + vec3(0.9, 0.95, 1.0) * stars(p, 9.0, 0.10, Clock.x) * 0.35 * (1.0 - smoothstep(0.25, 0.7, l));
}

// light that streams through coloured glass
vec3 energy(vec2 p, float t, vec3 c) {
    float top = max(c.r, max(c.g, c.b));
    c = c / max(top, 0.12) * mix(0.55, 1.0, smoothstep(0.0, 0.6, top));
    vec2 q = vec2(p.x * 3.4, p.y * 2.2 - t * 0.28);
    float bend = fbm(q + vec2(0.0, 3.0));
    float n = fbm(q * 1.3 + vec2(bend * 2.4, bend * 1.1 - t * 0.12));
    float veins = pow(1.0 - abs(2.0 * n - 1.0), 7.0);
    vec3 deep = c * c * 0.26 + c * 0.20;
    vec3 col = mix(deep, c * 0.90, smoothstep(0.32, 0.78, n + 0.10 * bend));
    col += (c * 0.7 + 0.35) * veins * 0.85;
    float beat = (fract(t * 0.16) * 1.8 - 0.4 - p.y) * 5.0;
    float pulse = exp(-beat * beat);
    col += (c + 0.25) * pulse * 0.30;
    return col + (c * 0.5 + 0.5) * stars(vec2(p.x, p.y - t * 0.05), 12.0, 0.09, t * 1.6) * 0.8;
}

vec3 ember(vec2 p, float t) {
    vec2 q = p * vec2(4.6, 3.6) + vec2(0.0, -t * 0.05);
    q += (fbm(q * 0.9 + t * 0.06) - 0.5) * 1.5;
    vec3 c = cells(q);
    float heat = 0.45 + 0.75 * fbm(p * 2.6 + vec2(t * 0.10, -t * 0.22));
    float low = 1.0 - smoothstep(-0.1, 1.1, p.y);
    float crack = exp(-c.y * 13.0) * heat;
    float glow = exp(-c.y * 3.6) * heat;
    vec3 col = vec3(0.075, 0.030, 0.032) * (0.7 + 0.6 * c.z);
    col += vec3(0.95, 0.17, 0.03) * glow * (0.62 + 0.5 * low);
    col += vec3(1.0, 0.62, 0.16) * crack * 1.05;
    col += vec3(1.0, 0.95, 0.70) * pow(crack, 3.0) * 0.8;
    vec2 up = vec2(p.x + 0.03 * sin(p.y * 9.0 + t), p.y - t * 0.16);
    col += vec3(1.0, 0.60, 0.18) * stars(up, 8.0, 0.22, t * 3.0) * 1.1;
    return col;
}

vec3 frost(vec2 p, float t) {
    vec3 c = cells(p * vec2(5.2, 3.4) + vec2(0.0, 1.0));
    vec3 d = cells(p * vec2(11.0, 7.5) + 4.0);
    float turn = 0.5 + 0.5 * sin(t * 0.7 + c.z * 6.28 + p.y * 3.0);
    vec3 col = mix(vec3(0.10, 0.36, 0.72), vec3(0.50, 0.84, 1.0), smoothstep(0.0, 1.0, c.z * 0.65 + 0.35 * turn));
    col = mix(col, vec3(0.84, 0.97, 1.0), 0.30 * d.z * d.z + 0.25 * turn * c.z);
    col += vec3(0.75, 0.93, 1.0) * exp(-c.y * 16.0) * 0.55;
    col += vec3(0.70, 0.90, 1.0) * exp(-d.y * 24.0) * 0.16;
    float mist = fbm(p * 3.0 + vec2(t * 0.07, -t * 0.05));
    col = mix(col, vec3(0.90, 0.98, 1.0), 0.30 * smoothstep(0.55, 0.9, mist));
    return col + vec3(1.0) * stars(p + vec2(0.0, t * 0.03), 11.0, 0.16, t * 2.4) * 0.95;
}

vec3 galaxy(vec2 p, float t) {
    vec2 q = p - vec2(0.03, 0.52);
    float r = length(q * vec2(1.5, 1.0));
    float a = atan(q.y, q.x * 1.5);
    float cloud = fbm(q * 4.2 + vec2(t * 0.03, -t * 0.05));
    float arms = 0.5 + 0.5 * cos(2.0 * a - 9.0 * r - t * 0.35 + cloud * 3.2);
    arms *= exp(-r * 1.9);
    vec3 col = vec3(0.030, 0.020, 0.095) + vec3(0.12, 0.06, 0.34) * cloud;
    col += mix(vec3(0.24, 0.42, 1.0), vec3(0.95, 0.30, 0.86), smoothstep(0.25, 0.80, fbm(q * 3.0 + 9.0 - t * 0.02))) * arms * (0.45 + cloud);
    col += vec3(1.0, 0.86, 0.78) * exp(-r * r * 42.0) * 0.6;
    col += vec3(0.62, 0.24, 0.80) * pow(cloud, 3.0) * 0.8;
    col += vec3(0.86, 0.92, 1.0) * stars(p, 13.0, 0.26, t * 1.5) * 0.95;
    return col + vec3(1.0, 0.90, 0.80) * stars(p + 3.1, 6.0, 0.20, t) * 1.0;
}

vec3 prism(vec2 p, float t) {
    vec3 c = cells(p * vec2(4.4, 2.8) + 2.0);
    float flow = p.y * 0.85 + p.x * 0.7 - t * 0.09;
    vec3 col = spectrum(flow + c.z * 0.30);
    col = mix(col, spectrum(flow * 1.6 + 0.25 + c.x * 0.4), 0.22);
    col = pow(col, vec3(0.62)) * vec3(1.0, 0.86, 1.06);
    col = mix(col, vec3(1.0), 0.10 + 0.26 * pow(0.5 + 0.5 * sin(t * 0.9 + c.z * 12.6 + p.y * 5.0), 4.0));
    col += vec3(1.0) * exp(-c.y * 20.0) * 0.40;
    return col + vec3(1.0) * stars(p, 10.0, 0.12, t * 2.0) * 0.8;
}

vec3 gold(vec2 p, float t) {
    float brush = noise(vec2(p.x * 60.0, p.y * 3.0)) - 0.5;
    float wave = 0.5 + 0.5 * sin(p.y * 7.0 + p.x * 9.0 + 1.6 * fbm(p * 3.0 + t * 0.05) - t * 0.35);
    vec3 col = mix(vec3(0.50, 0.25, 0.03), vec3(1.0, 0.72, 0.17), smoothstep(0.0, 0.85, wave));
    col = mix(col, vec3(1.0, 0.93, 0.60), smoothstep(0.72, 1.0, wave) * 0.8);
    col *= 1.0 + 0.14 * brush;
    float line = abs(fract(p.y * 5.0 + 0.16 * sin(p.x * 26.0)) - 0.5);
    col *= 1.0 - 0.34 * (1.0 - smoothstep(0.02, 0.06, line));
    col += vec3(1.0, 0.85, 0.45) * (smoothstep(0.05, 0.08, line) - smoothstep(0.08, 0.13, line)) * 0.22;
    return col + vec3(1.0, 0.95, 0.75) * stars(p, 9.0, 0.10, t * 2.2) * 1.0;
}

vec3 fill(vec2 p, float t) {
    int style = int(Clock.w + 0.5);
    if (style == 1) return Size.w > 0.5 ? sky(p) : galaxy(p, t);
    if (style == 3) return ember(p, t);
    if (style == 4) return frost(p, t);
    if (style == 5) return galaxy(p, t);
    if (style == 6) return prism(p, t);
    if (style == 7) return gold(p, t);
    return energy(p, t, Colour.rgb);
}

void main() {
    vec2 uv = texCoord;
    if (Clock.z > 0.5) uv.y = 1.0 - uv.y;
    vec4 item = texture(ItemSampler, uv);
    if (item.a < 0.004) {
        fragColor = vec4(0.0);
        return;
    }
    vec4 plan = texture(PlanSampler, uv);
    float t = Clock.x;
    vec2 from = uv * Size.xy - Axis.xy;
    vec2 p = vec2(-from.x * Axis.w + from.y * Axis.z, from.x * Axis.z + from.y * Axis.w) / Span.x;
    float px = plan.g * 1.5;
    vec3 f = vec3(0.0);
    if (Colour.w > 1.5) {
        float o = Span.y * 0.25 / Span.x;
        f = (fill(p + vec2(o, o), t) + fill(p + vec2(-o, o), t) + fill(p + vec2(o, -o), t) + fill(p - vec2(o, o), t)) * 0.25;
    } else {
        f = fill(p, t);
    }
    if (plan.r < 0.5) {
        float spill = (1.0 - smoothstep(0.0, 1.0, px)) * Clock.y;
        fragColor = vec4(min(item.rgb + f * spill * 0.16, 1.0), item.a);
        return;
    }
    float shade = plan.b;
    float block = clamp(dot(item.rgb, vec3(0.21, 0.72, 0.07)) / max(dot(Metal.rgb, vec3(0.21, 0.72, 0.07)), 0.05), 0.0, 1.3);
    float deep = Size.z > 0.5 && Size.z < 1.5 ? 0.75 : Size.z > 2.5 && Size.z < 3.5 ? 0.70 : 0.34;
    vec3 c = f * (1.18 - deep + deep * mix(shade, block, 0.62));
    c = mix(c, item.rgb, Clock.w < 1.5 ? 0.05 : Size.z > 2.5 && Size.z < 3.5 ? 0.10 : abs(Clock.w - 2.0) < 0.5 || Clock.w > 6.5 ? 0.20 : 0.13);
    c = c * (1.0 - 0.42 * exp(-px * 4.5));
    float lit = smoothstep(-0.10, 0.06, -p.x);
    float line = smoothstep(0.02, 0.10, px) * (1.0 - smoothstep(0.16, 0.34, px));
    c += (Metal.rgb * 0.75 + 0.25 * f) * line * (0.16 + 0.44 * lit);
    c += (Metal.rgb * 0.5 + 0.5) * pow(shade, 4.0) * 0.16;
    float sweep = (fract(t * 0.085) * 2.6 - 0.8) - (p.y + p.x * 0.9);
    c += (vec3(0.6) + 0.4 * f) * exp(-sweep * sweep * 170.0) * (Size.z > 0.5 && Size.z < 1.5 ? 0.25 : 0.42);
    fragColor = vec4(mix(item.rgb, clamp(c, 0.0, 1.0), Clock.y), item.a);
}
