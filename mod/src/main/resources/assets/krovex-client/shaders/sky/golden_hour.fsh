#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Golden Hour: a low sun behind standing cumulus. Its light burns along their edges and falls in long soft shafts,
// the sides turned away stay blue grey, a broken high sheet overhead catches the last gold.

const vec3 SUN = vec3(0.7706, 0.1960, 0.6064);

// Heaped noise on a flat sheet: broad masses, then round puffs with creases between them. fine 0..1 = how much small detail
float heaps(vec3 p, float fine, int octaves) {
    float sum = noise3(p) * 0.50 + noise3(TURN * p * 2.05 + 3.1) * 0.24;
    float amp = 0.165;
    vec3 q = TURN * p * 4.3 + 7.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(q) * 2.0 - 1.0;
        sum += amp * mix(0.45, sqrt(n * n + 0.006), i > 1 ? fine : 1.0);
        amp *= 0.60;
        q = TURN * q * 2.13 + 5.0;
    }
    return sum;
}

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

// Cumulus detail: round heads with creases between them, heads on heads. About 0..1.
float curls(vec3 p, int octaves) {
    float sum = 0.0;
    float amp = 0.52;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(p) * 2.0 - 1.0;
        sum += amp * sqrt(n * n + 0.003);
        total += amp;
        p = TURN * p * 2.11 + 5.3;
        amp *= 0.56;
    }
    return sum / total;
}

// One distance of standing cumulus. ring = direction on the ground, el = height, light = where the sun pulls from (in ring space).
// x = cover, y = light 0..1, z = depth inside the cloud (0 = its edge)
vec3 bank(vec2 ring, float el, float freq, float high, float gaps, float seed, float t, vec3 light) {
    if (el > high * 1.32 + 0.92 / freq || el < -0.005) return vec3(0.0);
    vec2 r = ring + 0.02 * vec2(sin(seed), cos(seed));
    float low1 = broad(vec3(r * 1.5 + seed, t * 0.10));
    float low2 = broad(vec3(r * 4.3 + seed * 1.7, t * 0.14 + 4.0));
    float low3 = noise3(vec3(r * 10.5 + seed * 2.3, t * 0.2 + 8.0));
    float top = high * (smoothstep(gaps, gaps + 0.42, low1 * 0.70 + low2 * 0.38) * 1.10 - 0.16 + (low2 - 0.5) * 0.30 + (low3 - 0.5) * 0.42);
    float rise = (top - el) * freq;
    if (rise < -0.90) return vec3(0.0);
    vec3 p = vec3(r.x, el * 1.15, r.y) * freq + seed;
    vec3 m = p * 0.9 + vec3(0.0, -t * 0.5, 0.0);
    p += (vec3(noise3(m), noise3(m + 31.0), noise3(m + 67.0)) - 0.5) * 0.35;
    p.y -= t * 0.25;
    float puff = curls(p, 5);
    float dens = min(rise, 1.6) * 0.78 + puff * 1.35 - 0.62;
    float cover = smoothstep(0.0, 0.085, dens) * smoothstep(-0.005, 0.075, el);
    if (cover <= 0.0) return vec3(0.0);
    float a = curls(p + light * 0.10, 3);
    float b = curls(p + light * 0.36, 2);
    float shade = (puff - a) * 2.6 + (puff - b) * 1.5 + light.y * (0.55 - 0.42 * min(rise, 2.2)) - 0.10;
    shade = 0.5 + 0.60 * shade / (1.0 + abs(shade) * 0.85);
    return vec3(cover, shade, dens);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    float toSun = dot(d, SUN);
    float side = 0.5 + 0.5 * toSun;
    float ball = max(toSun, 0.0);
    float h = max(d.y, 0.0);
    float away = length(d - SUN);

    vec3 blue = mix(vec3(0.46, 0.55, 0.64), Secondary.rgb, 0.35);
    vec3 warm = gradient(h * 1.10, vec3(1.0, 0.74, 0.40), vec3(0.93, 0.63, 0.39), blue * vec3(1.12, 1.02, 0.95));
    vec3 cool = gradient(h * 1.35, vec3(0.92, 0.68, 0.49), vec3(0.65, 0.58, 0.60), blue * 0.88);
    vec3 col = mix(cool, warm, smoothstep(0.15, 1.0, side));
    col = mix(col, Horizon.rgb, smoothstep(0.16, 0.0, d.y) * 0.80);
    float halo = exp(-away * 2.6);
    col += Primary.rgb * vec3(0.55, 0.42, 0.22) * halo * power * 0.75;

    if (d.y > -0.07 && power > 0.0) {
        vec2 toward = normalize(SUN.xz);
        vec2 across = vec2(-toward.y, toward.x);
        vec3 gold = mix(Primary.rgb, vec3(1.0, 0.88, 0.62), 0.55);

        // the sun
        col += vec3(0.60, 0.42, 0.20) * exp(-max(away - 0.045, 0.0) * 13.0) * power * 0.55;
        col = mix(col, max(col, vec3(1.0, 0.97, 0.82)), (1.0 - smoothstep(0.044, 0.048, away)) * power);

        // standing clouds, far and near: dark against the light with burning edges, golden where the sun reaches them
        float len = max(length(d.xz), 0.05);
        float el = d.y / len;
        vec2 ring = d.xz / len;
        float open = 1.0;
        vec3 sum = vec3(0.0);
        vec3 pull = SUN - d * toSun + vec3(0.0, 0.25, 0.0);
        pull = normalize(vec3(pull.x, pull.y * 1.15, pull.z));
        float back = smoothstep(0.45, 1.0, side);
        for (int i = 0; i < 2; i++) {
            if (open < 0.02) break;
            float k = float(i);
            float turn = t * (0.0050 - 0.0018 * k) + 0.06 + k * 2.0;
            float c1 = cos(turn);
            float s1 = sin(turn);
            vec3 w = bank(vec2(ring.x * c1 - ring.y * s1, ring.x * s1 + ring.y * c1), el, 7.0 + 5.0 * k, 0.40 - 0.16 * k, 0.40 - 0.06 * k, 23.0 + 14.0 * k, t * 0.04,
                    vec3(pull.x * c1 - pull.z * s1, pull.y, pull.x * s1 + pull.z * c1));
            if (w.x <= 0.0) continue;
            float light = sat(w.y);
            vec3 dark = mix(vec3(0.42, 0.45, 0.55), vec3(0.40, 0.30, 0.34), back);
            vec3 body = mix(dark, mix(vec3(0.76, 0.66, 0.63), vec3(0.66, 0.43, 0.36), back), smoothstep(0.08, 0.55, light));
            body = mix(body, mix(vec3(1.0, 0.89, 0.72), gold, back), smoothstep(0.42, 0.88, light) * (1.0 - 0.35 * back));
            float burn = 0.10 + 1.25 * exp(-away * 1.7);
            body = mix(body, mix(gold, vec3(1.0, 0.62, 0.30), back), sat(exp(-w.z * 4.5) * burn));
            body = mix(body, vec3(1.0, 0.93, 0.68), sat(exp(-w.z * 13.0) * burn * 1.35));
            body = mix(body, mix(Horizon.rgb, col, 0.35), 0.06 + 0.16 * k + (0.90 - 0.16 * k) * smoothstep(0.17 - 0.03 * k, -0.01, el));
            sum += body * w.x * open;
            open *= 1.0 - w.x;
        }

        // broken high sheet
        if (open > 0.02 && d.y > 0.10) {
            float fine = smoothstep(0.06, 0.28, d.y);
            vec2 q = d.xz / (h + 0.26) * 0.66;
            vec3 p = vec3(q.x - t * 0.009, q.y + t * 0.006, 17.0 + t * 0.007);
            p.xy += (vec2(noise3(p * 1.4 + 11.0), noise3(p * 1.4 + 41.0)) - 0.5) * 0.40;
            p.xy = vec2(dot(p.xy, across), dot(p.xy, toward) * 1.25);
            float field = heaps(p, fine, 5);
            float gaps = 0.550;
            float cover = smoothstep(gaps, gaps + 0.11, field) * smoothstep(0.10, 0.28, d.y);
            if (cover > 0.0) {
                float near1 = heaps(p + vec3(0.0, 0.035, 0.0), fine, 4);
                float near2 = heaps(p + vec3(0.0, 0.16, 0.0), fine, 2);
                float mass = smoothstep(gaps + 0.02, gaps + 0.26, field);
                float light = (field - near1) * 5.5 + (field - near2) * 3.0 - mass * 0.55 + 0.10;
                light = 0.5 + 0.62 * light / (1.0 + abs(light) * 0.9);
                vec3 shade = mix(vec3(0.40, 0.42, 0.49), vec3(0.62, 0.45, 0.38), smoothstep(0.2, 1.0, side));
                vec3 c = mix(shade, mix(vec3(0.78, 0.66, 0.60), vec3(0.94, 0.66, 0.40), side), smoothstep(0.12, 0.50, light));
                c = mix(c, mix(vec3(0.98, 0.86, 0.72), gold, smoothstep(0.3, 1.0, side)), smoothstep(0.45, 0.85, light));
                c += vec3(0.35, 0.24, 0.08) * (1.0 - mass) * pow(ball, 5.0);
                col = mix(col, c, cover * (0.72 + 0.24 * mass) * power);
            }
        }

        col = mix(col, sum + col * open, power);

        // long soft shafts of light
        if (away < 1.5) {
        vec3 fan = d - SUN * toSun;
        fan /= max(length(fan), 0.001);
        float ray = noise3(fan * 3.6 + vec3(t * 0.030, 3.0, 0.0)) * 0.55 + noise3(fan * 8.5 - vec3(t * 0.045, 2.0, 0.0)) * 0.30 + noise3(fan * 19.0 + vec3(0.0, t * 0.05, 7.0)) * 0.15;
        ray = smoothstep(0.42, 0.76, ray) * exp(-away * 1.55) * smoothstep(1.5, 1.1, away) * smoothstep(0.03, 0.30, away) * smoothstep(-0.02, 0.10, d.y);
        ray *= 0.46 * power;
        col += (1.0 - col * 0.75) * vec3(1.0, 0.70, 0.44) * ray;
        }

        // soft shoulder so the glow stays gold and never clips to lemon
        vec2 over = max(col.gb - vec2(0.78, 0.48), 0.0);
        col.gb = mix(col.gb, min(col.gb, vec2(0.78, 0.48)) + vec2(0.20, 0.44) * over / (over + vec2(0.20, 0.44)), back);
    }
    finish(col, d);
}
