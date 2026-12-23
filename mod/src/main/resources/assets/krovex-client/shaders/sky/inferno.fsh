#version 330

#moj_import <krovex-client:sky_paint.glsl>

// The burning sky: a heavy deck of dark smoke lit from below by a great fire, glowing cracks where it breaks, embers rising.

const vec3 FIRE = vec3(0.7862, 0.0300, 0.6173);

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

// one depth of embers, rising and swirling
float embers(vec3 d, float scale, float rise, float amount, float size) {
    float t = Clock.x;
    vec3 move = vec3(0.9 * sin(t * 0.33 + scale) - t * 0.35, -t * rise, 0.9 * cos(t * 0.27 + scale * 2.0) + t * 0.2);
    vec4 f = fleck(d, scale, move, amount);
    if (f.z <= 0.0) return 0.0;
    float r = length(f.xy) / (size * (0.5 + 0.9 * f.w));
    float flicker = 0.65 + 0.35 * sin(t * (2.0 + 4.0 * f.w) + f.w * 50.0);
    return (exp(-r * r * 7.0) * 1.4 + exp(-r * 2.4) * 0.35) * smoothstep(2.2, 1.2, r) * f.z * flicker;
}

// colour of fire by heat 0..1
vec3 burn(float heat, vec3 fire) {
    vec3 c = mix(vec3(0.30, 0.035, 0.012), vec3(0.80, 0.16, 0.030), smoothstep(0.0, 0.40, heat));
    c = mix(c, mix(fire, vec3(1.0, 0.45, 0.10), 0.5), smoothstep(0.32, 0.68, heat));
    return mix(c, vec3(1.0, 0.64, 0.22), smoothstep(0.72, 1.0, heat));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    float power = Clock.y;
    vec3 fire = Primary.rgb;
    vec3 soot = Secondary.rgb;
    float toFire = dot(d, FIRE);
    float side = 0.5 + 0.5 * toFire;
    float ball = max(toFire, 0.0);
    float h = max(d.y, 0.0);
    float away = length(d - FIRE);

    // the light behind the smoke: hot at the horizon, deep red above
    float heat = exp(-h * mix(4.6, 2.5, side * side)) * mix(0.50, 0.80, side) + 0.34 * exp(-away * 1.9) + 0.10 * side;
    heat *= 0.94 + 0.10 * noise3(vec3(d.xz * 2.0, t * 0.22)) + 0.03 * sin(t * 0.7);
    vec3 col = burn(heat, fire);
    col = mix(col, Horizon.rgb, smoothstep(0.10, 0.0, d.y) * (1.0 - 0.45 * pow(ball, 6.0)));

    if (d.y > -0.07 && power > 0.0) {
        vec2 toward = normalize(FIRE.xz);
        vec2 across = vec2(-toward.y, toward.x);

        // columns of smoke standing over the horizon
        float len = max(length(d.xz), 0.05);
        float el = d.y / len;
        vec2 ring = d.xz / len;
        float open = 1.0;
        vec3 sum = vec3(0.0);
        if (el < 0.75) {
            float turn = t * 0.006 + 1.60;
            float c1 = cos(turn);
            float s1 = sin(turn);
            vec3 pull = normalize(vec3(FIRE.x - d.x * toFire, -0.35, FIRE.z - d.z * toFire) + vec3(0.0, 0.0001, 0.0));
            vec3 w = bank(vec2(ring.x * c1 - ring.y * s1, ring.x * s1 + ring.y * c1), el, 7.0, 0.24, 0.38, 23.0, t * 0.07,
                    vec3(pull.x * c1 - pull.z * s1, pull.y, pull.x * s1 + pull.z * c1));
            if (w.x > 0.0) {
                float light = sat(w.y);
                float low = exp(-el * 5.0);
                vec3 c = mix(soot * 0.9 + vec3(0.020, 0.012, 0.010), vec3(0.23, 0.080, 0.045), smoothstep(0.10, 0.60, light));
                c = mix(c, burn(0.30 + 0.45 * heat, fire), smoothstep(0.35, 0.95, light) * (0.18 + 0.70 * low) * (0.35 + 0.65 * side));
                c += burn(heat * 0.8, fire) * exp(-w.z * 9.0) * 0.55 * side;
                c = mix(c, mix(Horizon.rgb, burn(heat * 0.6, fire), 0.4), 0.05 + 0.90 * smoothstep(0.15, -0.01, el));
                sum = c * w.x;
                open = 1.0 - w.x;
            }
        }

        // the smoke deck overhead
        if (open > 0.02 && d.y > 0.0) {
            float fine = smoothstep(0.03, 0.22, d.y);
            vec2 q = d.xz / (h + 0.20) * 0.62;
            vec3 p = vec3(q.x + t * 0.016, q.y - t * 0.011, 88.0 + t * 0.016);
            p.xy += (vec2(noise3(p * 1.4 + 11.0), noise3(p * 1.4 + 41.0)) - 0.5) * 0.40;
            p.xy = vec2(dot(p.xy, across), dot(p.xy, toward) * 1.25);
            float field = heaps(p, fine, 5);
            float gaps = 0.400 + 0.02 * smoothstep(0.4, 0.95, d.y);
            float cover = smoothstep(gaps - 0.02, gaps + 0.085, field);
            if (cover > 0.0) {
                float near1 = heaps(p + vec3(0.0, 0.035, 0.0), fine, 3);
                float near2 = heaps(p + vec3(0.0, 0.16, 0.0), fine, 1);
                float mass = smoothstep(gaps + 0.02, gaps + 0.26, field);
                float light = (field - near1) * 6.0 + (field - near2) * 3.2 - mass * 0.55 + 0.05;
                light = 0.5 + 0.62 * light / (1.0 + abs(light) * 0.9);
                float reach = exp(-h * 1.15) * (0.30 + 0.70 * side * side);
                vec3 c = mix(soot * 0.85 + vec3(0.012, 0.007, 0.007), vec3(0.165, 0.070, 0.050), smoothstep(0.12, 0.60, light));
                c = mix(c, burn(0.24 + 0.72 * reach * smoothstep(0.3, 1.0, light), fire), smoothstep(0.40, 0.84, light) * (0.30 + 0.70 * reach));
                float rim = 1.0 - mass;
                c += burn(heat * 0.9, fire) * rim * rim * rim * (0.30 + 0.45 * reach);
                float melt = (0.75 + 0.22 * pow(ball, 5.0)) * smoothstep(0.15 + 0.17 * pow(ball, 9.0), 0.0, d.y);
                c = mix(c, mix(burn(heat * (0.35 + 0.65 * melt), fire), Horizon.rgb, smoothstep(0.10, 0.0, d.y)), melt);
                col = mix(col, c, cover * (0.86 + 0.12 * mass) * smoothstep(-0.01, 0.07, d.y) * power);
            }
        }
        col = mix(col, sum + col * open, power);

        // embers, far to near
        float air = smoothstep(-0.02, 0.10, d.y) * power;
        float e = embers(d, 36.0, 1.3, 0.16, 0.070) * 0.85 + embers(d.zyx, 16.0, 0.70, 0.13, 0.050);
        col += mix(fire, vec3(1.0, 0.72, 0.34), 0.5) * e * air;
    }
    finish(col, d);
}
