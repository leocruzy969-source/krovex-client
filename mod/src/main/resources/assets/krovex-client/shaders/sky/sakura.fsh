#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Cherry blossom evening: great pink clouds round a low soft sun, a feathery sheet above them, a few petals on the wind.

const vec3 SUN = vec3(0.7880, 0.1500, 0.5971);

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

// Small things floating in the air, evenly spread at every height: snow, petals, embers, bubbles. They travel against "move"
// (sideways and down on the sides of the sky; straight above they come and go softly instead of running to one point).
// xy = place inside the fleck (1 = one cell), z = how visible 0..1, w = its random number.
vec4 fleck(vec3 d, float scale, vec3 move, float amount) {
    move = mod(move, 1024.0);
    vec3 cell = floor(d * scale + move);
    if (texelFetch(NoiseSampler, (ivec2(cell.xy) + ivec2(37, 239) * int(cell.z)) & 255, 0).r > amount) return vec4(9.0, 9.0, 0.0, 0.0);
    vec3 id = mod(cell, 1024.0);
    vec3 rnd = hash33(id);
    vec3 centre = cell + 0.3 + hash33(id + 19.7) * 0.4 - move;
    float far = max(length(centre), 0.01);
    float seen = 1.0 - smoothstep(0.08, 0.33, abs(far - scale));
    vec3 n = centre / far;
    vec3 o = (d - n) * scale;
    vec3 side = cross(n, abs(n.y) < 0.8 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0));
    side /= max(length(side), 0.01);
    return vec4(dot(o, side), dot(o, cross(side, n)), seen, rnd.y);
}

// one depth of petals: x = cover, y = light side
vec2 petals(vec3 d, float scale, float fall, float drift, float amount, float size, float soft) {
    float t = Clock.x;
    vec3 move = vec3(-t * drift + 0.6 * sin(t * 0.4 + scale), t * fall, t * drift * 0.5 + 0.6 * sin(t * 0.31 + scale * 3.0));
    vec4 f = fleck(d, scale, move, amount);
    if (f.z <= 0.0) return vec2(0.0);
    float turn = f.w * 40.0 + t * (0.5 + f.w);
    float c = cos(turn);
    float s = sin(turn);
    vec2 o = vec2(f.x * c - f.y * s, f.x * s + f.y * c) / (size * (0.7 + 0.6 * f.w));
    float flip = cos(t * (0.9 + 1.3 * f.w) + f.w * 90.0);
    o.x /= 0.22 + 0.50 * abs(flip);
    o.x /= 1.0 - 0.45 * clamp(o.y, -1.0, 1.0);
    float notch = 0.25 * max(0.0, 1.0 - abs(o.x) * 4.0) * step(0.0, o.y);
    float r = length(o) + notch;
    return vec2((1.0 - smoothstep(1.0 - soft, 1.0, r)) * f.z, sat(0.5 + 0.4 * flip + 0.25 * o.y));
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
    vec3 pink = Primary.rgb;
    vec3 violet = Secondary.rgb;

    vec3 warm = gradient(h * 1.05, vec3(1.0, 0.79, 0.68), vec3(0.95, 0.60, 0.69), mix(vec3(0.60, 0.46, 0.74), violet, 0.20));
    vec3 cool = gradient(h * 1.20, vec3(0.94, 0.71, 0.76), vec3(0.72, 0.55, 0.78), mix(vec3(0.44, 0.39, 0.70), violet, 0.20));
    vec3 col = mix(cool, warm, smoothstep(0.10, 1.0, side));
    col = mix(col, Horizon.rgb, smoothstep(0.16, 0.0, d.y) * 0.75);
    col += vec3(0.60, 0.34, 0.20) * exp(-away * 3.2) * 0.45 * power;

    if (d.y > -0.07 && power > 0.0) {
        vec2 toward = normalize(SUN.xz);
        vec2 across = vec2(-toward.y, toward.x);
        float back = smoothstep(0.35, 1.0, side);

        // the low sun, soft in the haze
        col += vec3(0.50, 0.24, 0.22) * exp(-max(away - 0.05, 0.0) * 9.0) * power * 0.55;
        vec2 over = max(col.gb - vec2(0.78, 0.62), 0.0);
        col.gb = min(col.gb, vec2(0.78, 0.62)) + vec2(0.18, 0.30) * over / (over + vec2(0.18, 0.30));
        col = mix(col, max(col, vec3(1.0, 0.97, 0.90)), (1.0 - smoothstep(0.044, 0.050, away)) * power);

        // standing blossom clouds, near and far
        float len = max(length(d.xz), 0.05);
        float el = d.y / len;
        vec2 ring = d.xz / len;
        float open = 1.0;
        vec3 sum = vec3(0.0);
        vec3 pull = SUN - d * toSun + vec3(0.0, 0.45, 0.0);
        pull = normalize(vec3(pull.x, pull.y * 1.15, pull.z));
        for (int i = 0; i < 2; i++) {
            if (open < 0.02) break;
            float k = float(i);
            float turn = t * (0.0050 - 0.0018 * k) + 1.12 + k * 2.1;
            float c1 = cos(turn);
            float s1 = sin(turn);
            vec3 w = bank(vec2(ring.x * c1 - ring.y * s1, ring.x * s1 + ring.y * c1), el, 6.0 + 5.0 * k, 0.47 - 0.20 * k, 0.40 - 0.05 * k, 51.0 + 14.0 * k, t * 0.04,
                    vec3(pull.x * c1 - pull.z * s1, pull.y, pull.x * s1 + pull.z * c1));
            if (w.x <= 0.0) continue;
            float light = sat(w.y);
            vec3 dark = mix(mix(vec3(0.60, 0.47, 0.74), violet, 0.12), vec3(0.65, 0.39, 0.60), back);
            vec3 body = mix(dark, mix(vec3(0.86, 0.68, 0.84), vec3(0.92, 0.60, 0.71), back), smoothstep(0.08, 0.50, light));
            body = mix(body, mix(pink, vec3(1.0, 0.95, 0.91), mix(0.70, 0.66, back)), smoothstep(0.42, 0.82, light));
            float burn = 0.10 + 1.10 * exp(-away * 2.0);
            body = mix(body, vec3(1.0, 0.76, 0.70), sat(exp(-w.z * 4.5) * burn));
            body = mix(body, vec3(1.0, 0.95, 0.86), sat(exp(-w.z * 13.0) * burn * 1.3));
            body = mix(body, mix(Horizon.rgb, col, 0.35), 0.06 + 0.18 * k + (0.90 - 0.18 * k) * smoothstep(0.17 - 0.03 * k, -0.01, el));
            sum += body * w.x * open;
            open *= 1.0 - w.x;
        }

        // feathery high sheet
        if (open > 0.02 && d.y > 0.06) {
            float fine = smoothstep(0.06, 0.28, d.y);
            vec2 q = d.xz / (h + 0.26) * 0.66;
            vec3 p = vec3(q.x - t * 0.009, q.y + t * 0.006, 41.0 + t * 0.007);
            p.xy += (vec2(noise3(p * 1.4 + 11.0), noise3(p * 1.4 + 41.0)) - 0.5) * 0.45;
            p.xy = vec2(dot(p.xy, across), dot(p.xy, toward) * 1.35);
            float field = heaps(p, fine, 5);
            float gaps = 0.550;
            float cover = smoothstep(gaps, gaps + 0.13, field) * smoothstep(0.06, 0.24, d.y);
            if (cover > 0.0) {
                float near1 = heaps(p + vec3(0.0, 0.035, 0.0), fine, 3);
                float near2 = heaps(p + vec3(0.0, 0.16, 0.0), fine, 1);
                float mass = smoothstep(gaps + 0.02, gaps + 0.26, field);
                float light = (field - near1) * 5.0 + (field - near2) * 2.6 - mass * 0.45 + 0.16;
                light = 0.5 + 0.62 * light / (1.0 + abs(light) * 0.9);
                vec3 c = mix(mix(vec3(0.58, 0.46, 0.74), vec3(0.78, 0.48, 0.66), back), mix(vec3(0.82, 0.65, 0.84), vec3(0.98, 0.66, 0.73), back), smoothstep(0.10, 0.50, light));
                c = mix(c, mix(pink, vec3(1.0, 0.92, 0.88), 0.55), smoothstep(0.45, 0.88, light));
                c += vec3(0.22, 0.16, 0.10) * (1.0 - mass) * pow(ball, 5.0);
                col = mix(col, c, cover * (0.70 + 0.24 * mass) * power);
            }
        }
        col = mix(col, sum + col * open, power);

        // petals, far to near: few of them, slow, each one tumbling
        float low = smoothstep(-0.02, 0.10, d.y) * power;
        vec2 a = petals(d, 40.0, 1.0, 1.1, 0.050, 0.26, 0.40);
        col = mix(col, mix(vec3(0.86, 0.45, 0.62), vec3(1.0, 0.84, 0.89), a.y), a.x * 0.75 * low);
        a = petals(d.zyx, 21.0, 0.75, 0.8, 0.055, 0.25, 0.25);
        col = mix(col, mix(vec3(0.88, 0.44, 0.61), vec3(1.0, 0.88, 0.92), a.y), a.x * 0.90 * low);
        a = petals(d, 10.0, 0.45, 0.5, 0.060, 0.21, 0.45);
        col = mix(col, mix(vec3(0.91, 0.50, 0.66), vec3(1.0, 0.90, 0.94), a.y), a.x * 0.80 * low);
    }
    finish(col, d);
}
