#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Neon evening: the great striped sun sinks behind far mountains, long thin clouds glow in its light, stars above in deep violet.

const vec3 SUN = vec3(0.7860, 0.2950, 0.5433);
const float SIZE = 0.245;

// noise3 mixed by hand: the picture filter of a graphics card only knows 256 steps, which shows as stripes in very broad noise
float broad(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 at = ivec2(i.xy) + ivec2(37, 239) * int(mod(i.z, 256.0));
    vec2 a = texelFetch(NoiseSampler, at & 255, 0).rg;
    vec2 b = texelFetch(NoiseSampler, (at + ivec2(1, 0)) & 255, 0).rg;
    vec2 c = texelFetch(NoiseSampler, (at + ivec2(0, 1)) & 255, 0).rg;
    vec2 e = texelFetch(NoiseSampler, (at + ivec2(1, 1)) & 255, 0).rg;
    vec2 v = mix(mix(a, b, f.x), mix(c, e, f.x), f.y);
    return mix(v.x, v.y, f.z);
}

// long flat clouds seen from the side: r = direction on the ground, y = height
float bars(vec2 r, float y, float t, int octaves) {
    float bend = (noise3(vec3(r * 2.4, 27.0)) - 0.5) * 0.07;
    vec3 p = vec3(r * 1.5 + 9.0 + t * vec2(0.006, -0.004), (y + bend) * 17.0);
    float sum = noise3(p) * 0.56;
    float amp = 0.23;
    p = p * vec3(2.9, 2.9, 2.0) + 5.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(p) * 2.0 - 1.0;
        sum += amp * sqrt(n * n + 0.01);
        amp *= 0.56;
        p = p.yxz * vec3(2.2, 2.2, 1.85) + 3.0;
    }
    return sum;
}

// height of a mountain range in the direction r on the ground, about 0..1
float ridge(vec2 r, float freq, float seed) {
    vec3 p = vec3(r * freq, seed);
    float a = broad(p);
    float b = 1.0 - abs(broad(p * 2.1 + 11.0) * 2.0 - 1.0);
    float c = 1.0 - abs(noise3(p * 4.7 + 23.0) * 2.0 - 1.0);
    float e = 1.0 - abs(noise3(p * 10.3 + 31.0) * 2.0 - 1.0);
    float f = noise3(p * 23.0 + 47.0);
    return a * a * 0.55 + b * (0.15 + 0.35 * a) * 0.80 + c * 0.14 * a + e * 0.065 + f * 0.022;
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 neon = Primary.rgb;
    vec3 night = Secondary.rgb;
    float toSun = dot(d, SUN);
    float side = 0.5 + 0.5 * toSun;
    float away = length(d - SUN);
    float h = max(d.y, 0.0);
    float breathe = 0.95 + 0.05 * sin(t * 0.45);

    vec3 col = gradient(h * 1.10, mix(vec3(0.42, 0.075, 0.42), vec3(0.74, 0.13, 0.46), side * side), vec3(0.170, 0.040, 0.34), night * 0.85 + vec3(0.006, 0.004, 0.030));
    col += neon * exp(-h * 9.0) * 0.16 * breathe;
    float halo = max(away - SIZE, 0.0);
    col += (neon * vec3(0.62, 0.60, 0.80) * exp(-halo * 3.4) * 0.44 + (neon * 0.6 + vec3(0.40, 0.16, 0.05)) * exp(-halo * 13.0) * 0.42) * breathe * power;

    if (d.y > -0.07 && power > 0.0) {
        // stars, two sizes
        float up = smoothstep(0.12, 0.55, d.y) * smoothstep(0.25, 0.75, away);
        if (up > 0.0) {
            vec2 s1 = stars(d, 130.0, 0.16, 0.5);
            vec2 s2 = stars(d, 50.0, 0.08, 0.5);
            col += (mix(vec3(1.0, 0.78, 0.95), vec3(0.70, 0.88, 1.0), s1.y) * s1.x * 0.65 + mix(vec3(1.0, 0.75, 0.95), vec3(0.65, 0.92, 1.0), s2.y) * s2.x) * up * power;
        }

        // soft violet haze high up
        vec3 q = d * vec3(1.7, 2.6, 1.7) + vec3(t * 0.012, 3.0, -t * 0.008);
        q += (noise3(q * 1.3 + 8.0) - 0.5) * 0.8;
        float haze = noise3(q) * 0.46 + noise3(q * 2.2 + 3.0) * 0.28 + noise3(TURN * q * 4.7) * 0.16 + noise3(TURN * q * 9.9) * 0.10;
        haze = smoothstep(0.46, 0.82, haze) * smoothstep(0.02, 0.25, d.y);
        col += mix(vec3(0.16, 0.09, 0.42), neon * 0.42, side * side) * haze * 0.55 * power;

        // the sun
        vec3 right = normalize(vec3(-SUN.z, 0.0, SUN.x));
        vec3 over = cross(right, SUN);
        if (toSun > 0.5) {
            vec2 p = vec2(dot(d, right), dot(d, over)) / SIZE;
            float r = length(p);
            float disc = 1.0 - smoothstep(0.994, 1.004, r);
            float v = p.y * 0.5 + 0.5;
            vec3 face = mix(mix(neon, vec3(1.0, 0.24, 0.50), 0.6), vec3(1.0, 0.48, 0.28), smoothstep(0.06, 0.48, v));
            face = mix(face, vec3(1.0, 0.86, 0.40), smoothstep(0.42, 0.95, v));
            // the gaps slide down slowly and open up towards the bottom
            float row = (0.30 - p.y) * 5.6 - t * 0.10;
            float gap = sat((0.36 - p.y) * 0.42);
            float f = abs(fract(row) - 0.5) * 2.0;
            float cut = mix(1.0, smoothstep(gap - 0.06, gap + 0.06, f), smoothstep(0.36, 0.26, p.y));
            col = mix(col, vec3(0.50, 0.055, 0.42), disc * smoothstep(0.40, 0.30, p.y) * 0.75 * power);
            col = mix(col, face * breathe, disc * cut * power);
        }

        float len = max(length(d.xz), 0.1);
        vec2 ring = d.xz / len;
        float el = d.y / len;

        // long thin clouds, burning on the side of the sun
        if (d.y < 0.46) {
            float hold = smoothstep(0.46, 0.22, d.y) * smoothstep(0.02, 0.09, d.y) * mix(1.0, 0.45, smoothstep(SIZE + 0.10, SIZE - 0.06, away));
            float a = bars(ring, d.y, t, 5);
            float cut = 0.640 - 0.085 * hold;
            float cover = smoothstep(cut, cut + 0.13, a) * hold;
            if (cover > 0.0) {
                float lift = d.y > SUN.y ? -0.012 : 0.012;
                float lit = sat(0.42 + (a - bars(ring, d.y + lift, t, 3)) * 4.0);
                float near = exp(-max(away - SIZE * 0.6, 0.0) * 2.4);
                vec3 c = mix(vec3(0.115, 0.030, 0.255), vec3(0.30, 0.045, 0.33), near);
                c = mix(c, mix(vec3(0.46, 0.13, 0.62), mix(neon, vec3(1.0, 0.55, 0.42), 0.45), near), lit * lit * (0.30 + 0.70 * near));
                col = mix(col, c, cover * 0.86 * power);
            }
        }

        // two mountain ranges, far one in the haze, near one dark with a thin neon edge
        if (el < 0.30) {
            float sunward = smoothstep(0.2, 1.0, dot(ring, normalize(SUN.xz)));
            float h1 = 0.030 + 0.165 * ridge(ring, 2.3, 4.0);
            float h2 = 0.004 + 0.125 * ridge(ring, 3.7, 19.0);
            float a1 = smoothstep(0.0011, -0.0011, el - h1);
            float a2 = smoothstep(0.0011, -0.0011, el - h2);
            vec3 c1 = mix(vec3(0.225, 0.045, 0.36), mix(vec3(0.34, 0.06, 0.42), vec3(0.62, 0.11, 0.46), sunward), smoothstep(h1, h1 * 0.25, el));
            c1 += neon * exp(-max(h1 - el, 0.0) * 420.0) * (0.12 + 0.30 * sunward);
            col = mix(col, c1, a1 * power);
            vec3 c2 = mix(vec3(0.060, 0.014, 0.135), vec3(0.24, 0.045, 0.30), smoothstep(h2, h2 * 0.1, el) * 0.8);
            c2 += neon * exp(-max(h2 - el, 0.0) * 520.0) * (0.30 + 0.45 * sunward) * breathe;
            col = mix(col, c2, a2 * power);
            col = mix(col, Horizon.rgb, smoothstep(0.060, 0.0, el) * 0.85);
        }
    }
    finish(col, d);
}
