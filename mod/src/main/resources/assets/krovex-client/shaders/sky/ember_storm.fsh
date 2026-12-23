#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Ash storm at night: cold charcoal clouds in layers, one low bed of embers far away, dull lightning inside the clouds.

const vec3 FIRE = vec3(0.7845, 0.0200, 0.6198);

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

// one depth of embers, carried sideways by the wind
float embers(vec3 d, float scale, float wind, float amount, float size) {
    float t = Clock.x;
    vec3 move = vec3(-t * wind, 0.7 * sin(t * 0.4 + scale) - t * wind * 0.18, t * wind * 0.55);
    vec4 f = fleck(d, scale, move, amount);
    if (f.z <= 0.0) return 0.0;
    float r = length(f.xy) / (size * (0.5 + 0.9 * f.w));
    return (exp(-r * r * 7.0) * 1.3 + exp(-r * 2.4) * 0.3) * smoothstep(2.2, 1.2, r) * f.z * (0.7 + 0.3 * sin(t * (2.0 + 3.0 * f.w) + f.w * 50.0));
}

// a far lightning: xyz = where, w = how bright now. It swells and dies softly, seconds apart
vec4 flash(float seed, float period) {
    float s = Clock.x / period + seed * 0.618;
    float slot = floor(s);
    float age = (s - slot) * period;
    float go = step(0.40, hash1(slot * 1.7 + seed * 11.0));
    float az = TAU * hash1(slot * 2.3 + seed * 5.0);
    float el = 0.16 + 0.42 * hash1(slot * 3.1 + seed * 7.0);
    float wave = smoothstep(0.0, 0.25, age) * exp(-age * 1.7) + 0.6 * smoothstep(0.7, 1.0, age) * exp(-max(age - 0.8, 0.0) * 1.5);
    return vec4(normalize(vec3(cos(az), el, sin(az))), wave * go * Clock.z);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    float power = Clock.y;
    vec3 fire = Primary.rgb;
    vec3 coal = Secondary.rgb;
    float toFire = dot(d, FIRE);
    float side = 0.5 + 0.5 * toFire;
    float ball = max(toFire, 0.0);
    float h = max(d.y, 0.0);
    float away = length(d - FIRE);

    // cold night above, a dull red bed of embers at the horizon
    vec3 dull = mix(vec3(0.36, 0.080, 0.045), fire * vec3(0.72, 0.62, 0.55), pow(ball, 4.0));
    vec3 col = gradient(h * 1.2, vec3(0.17, 0.060, 0.050), vec3(0.075, 0.062, 0.074), coal * 0.45 + vec3(0.0, 0.004, 0.014));
    float bed = exp(-h * mix(13.0, 5.5, side * side)) * (0.30 + 0.70 * side * side);
    bed *= 0.92 + 0.12 * noise3(vec3(d.xz * 2.0, t * 0.15));
    col = mix(col, dull, sat(bed));
    col += vec3(0.55, 0.20, 0.06) * exp(-away * 5.5) * 0.55 * power;
    col = mix(col, Horizon.rgb, smoothstep(0.09, 0.0, d.y) * (1.0 - 0.35 * pow(ball, 8.0)));

    if (d.y > -0.07 && power > 0.0) {
        vec2 toward = normalize(FIRE.xz);
        vec2 across = vec2(-toward.y, toward.x);
        vec4 f1 = flash(1.0, 8.3);
        vec4 f2 = flash(2.0, 12.7);
        float bolt = f1.w * exp(-9.0 * (1.0 - dot(d, f1.xyz))) + f2.w * exp(-14.0 * (1.0 - dot(d, f2.xyz)));
        vec3 cold = vec3(0.62, 0.56, 0.68);

        // thunderheads standing far away
        float len = max(length(d.xz), 0.05);
        float el = d.y / len;
        vec2 ring = d.xz / len;
        float open = 1.0;
        vec3 sum = vec3(0.0);
        if (el < 0.80) {
            float turn = t * 0.0045 + 4.05;
            float c1 = cos(turn);
            float s1 = sin(turn);
            vec3 pull = normalize(vec3(0.25, 0.95, -0.30));
            vec3 w = bank(vec2(ring.x * c1 - ring.y * s1, ring.x * s1 + ring.y * c1), el, 6.0, 0.45, 0.40, 37.0, t * 0.05,
                    vec3(pull.x * c1 - pull.z * s1, pull.y, pull.x * s1 + pull.z * c1));
            if (w.x > 0.0) {
                float light = sat(w.y);
                vec3 c = mix(coal * 0.60 + vec3(0.004, 0.004, 0.010), vec3(0.255, 0.222, 0.245), smoothstep(0.15, 0.95, light));
                float low = exp(-el * 7.5) * (0.25 + 0.75 * side * side);
                c = mix(c, mix(vec3(0.42, 0.095, 0.050), fire * 0.85, pow(ball, 5.0)), smoothstep(0.85, 0.20, light) * low * 0.75);
                c += dull * exp(-w.z * 10.0) * 0.50 * pow(ball, 3.0);
                c += cold * bolt * (0.10 + 0.55 * smoothstep(0.25, 0.9, light));
                c = mix(c, mix(Horizon.rgb, col, 0.45), 0.08 + 0.88 * smoothstep(0.13, -0.01, el));
                sum = c * w.x;
                open = 1.0 - w.x;
            }
        }

        // the ash deck, torn into long rolls
        vec4 deck = vec4(0.0);
        if (open > 0.02 && d.y > 0.0) {
            float fine = smoothstep(0.03, 0.24, d.y);
            vec2 q = d.xz / (h + 0.19) * 0.52;
            vec3 p = vec3(q.x - t * 0.013, q.y + t * 0.008, 131.0 + t * 0.010);
            p.xy += (vec2(noise3(p * 1.4 + 11.0), noise3(p * 1.4 + 41.0)) - 0.5) * 0.40;
            p.xy = vec2(dot(p.xy, across) * 0.95, dot(p.xy, toward) * 1.55);
            float field = heaps(p, fine, 5);
            float gaps = 0.412;
            float cover = smoothstep(gaps, gaps + 0.10, field);
            if (cover > 0.0) {
                float near1 = heaps(p + vec3(0.0, 0.035, 0.0), fine, 3);
                float near2 = heaps(p + vec3(0.0, 0.16, 0.0), fine, 1);
                float mass = smoothstep(gaps + 0.02, gaps + 0.26, field);
                float light = (field - near1) * 6.0 + (field - near2) * 3.2 - mass * 0.45 + 0.05;
                light = 0.5 + 0.62 * light / (1.0 + abs(light) * 0.9);
                vec3 c = mix(coal * 0.55, vec3(0.150, 0.132, 0.150), smoothstep(0.10, 0.55, light));
                c = mix(c, vec3(0.300, 0.262, 0.285), smoothstep(0.50, 0.90, light));
                float reach = exp(-h * 3.4) * side * side * side;
                c = mix(c, mix(vec3(0.46, 0.105, 0.055), fire * 0.9, pow(ball, 6.0)), smoothstep(0.35, 0.90, light) * reach * 0.95);
                c += cold * bolt * (0.12 + 0.60 * smoothstep(0.3, 0.9, light));
                c = mix(c, col, 0.75 * smoothstep(0.17, 0.0, d.y));
                deck = vec4(c, cover * (0.84 + 0.14 * mass) * smoothstep(-0.01, 0.07, d.y) * power);
            }
            // a thin veil of ash very high up, seen through the gaps
            if (deck.a < 0.9) {
            vec3 v = vec3(d.x, 0.0, d.z) / (h + 0.55) * 1.9 + vec3(t * 0.012, t * 0.010, -t * 0.008);
            v.xz += sin(v.zx * 1.7 + 2.0) * 0.35;
            float veil = noise3(v) * 0.50 + noise3(TURN * v * 2.3 + 3.0) * 0.28 + noise3(TURN * v * 5.3) * 0.22;
            col = mix(col, mix(vec3(0.118, 0.104, 0.128), vec3(0.23, 0.085, 0.065), exp(-h * 4.5)), smoothstep(0.38, 0.74, veil) * 0.80 * smoothstep(0.02, 0.22, d.y) * power);
            }
            col = mix(col, deck.rgb, deck.a);
            col += cold * bolt * 0.10 * power;
        }
        col = mix(col, sum + col * open, power);

        // slow embers on the wind
        float air = smoothstep(-0.02, 0.10, d.y) * power;
        float e = embers(d, 24.0, 0.42, 0.13, 0.052);
        col += mix(fire, vec3(1.0, 0.62, 0.30), 0.4) * e * air;
    }
    finish(col, d);
}
