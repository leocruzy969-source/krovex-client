#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Charcoal storm over a far fire: a dull red glow under the clouds, a few embers on the wind, now and then red lightning inside.

// Round puffs: balls scattered in space, melted together. xyz = which way their surface faces, w = its height 0..1.
vec4 puffs(vec3 p) {
    vec3 base = floor(p - 0.5);
    vec4 sum = vec4(0.0, 0.0, 0.0, 0.0001);
    for (int i = 0; i < 8; i++) {
        vec3 cell = base + vec3(float(i & 1), float((i >> 1) & 1), float((i >> 2) & 1));
        vec2 rnd = texelFetch(NoiseSampler, (ivec2(cell.xy) + ivec2(37, 239) * int(cell.z)) & 255, 0).rg;
        vec3 o = p - cell - 0.2 - vec3(rnd, fract(rnd.x * 7.31 + rnd.y * 3.77)) * 0.6;
        float w = max(0.0, 1.0 - dot(o, o) * 2.1);
        w *= w * w;
        w *= w;
        sum += vec4(o, 1.0) * w;
    }
    return vec4(sum.xyz / sum.w * 1.45, sqrt(sqrt(sum.w)) * 0.85);
}

// Puffs on puffs with rough edges: one painted cumulus. rough 0 = smooth balls, 1 = torn. It boils slowly with t.
vec4 heap(vec3 p, float t, float rough) {
    vec3 m = p * 1.7 + vec3(0.0, t, 0.0);
    p += (vec3(noise3(m), noise3(m + 31.0), noise3(m + 67.0)) - 0.5) * 0.5;
    vec4 a = puffs(p);
    float f = noise3(p * 5.0 + vec3(0.0, -t * 0.3, 0.0));
    float c = noise3(p * 11.0);
    vec4 b = puffs(TURN * p * 2.7 + 3.7 + (f - 0.5) * rough);
    float e = noise3(p * 23.0 + 5.0);
    return vec4(a.xyz * 0.7 + (b.xyz * TURN) * 0.6 + (c + e - 1.0) * 0.25 * rough, a.w * 0.5 + b.w * 0.3 + (f * 0.4 + c * 0.35 + e * 0.25) * 0.3);
}

// Small things floating in the air, evenly spread at every height: snow, petals, embers, bubbles. They travel against "move"
// (sideways and down on the sides of the sky; straight above they come and go softly instead of running to one point).
// xy = place inside the fleck (1 = one cell), z = how visible 0..1, w = its random number.
vec4 fleck(vec3 d, float scale, vec3 move, float amount) {
    move = mod(move, 1024.0);
    vec3 cell = floor(d * scale + move);
    vec3 id = mod(cell, 1024.0);
    vec3 rnd = hash33(id);
    if (rnd.x > amount) return vec4(9.0, 9.0, 0.0, 0.0);
    vec3 centre = cell + 0.3 + hash33(id + 19.7) * 0.4 - move;
    float far = max(length(centre), 0.01);
    float seen = 1.0 - smoothstep(0.08, 0.33, abs(far - scale));
    vec3 n = centre / far;
    vec3 o = (d - n) * scale;
    vec3 side = cross(n, abs(n.y) < 0.8 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0));
    side /= max(length(side), 0.01);
    return vec4(dot(o, side), dot(o, cross(side, n)), seen, rnd.y);
}

// one lightning cell: direction in xyz, strength in w
vec4 flash(float seed, float period) {
    float s = Clock.x / period + seed * 0.618;
    float slot = floor(s);
    float age = (s - slot) * period;
    float go = step(0.45, hash1(slot * 1.7 + seed * 11.0));
    float az = TAU * hash1(slot * 2.3 + seed * 5.0);
    float el = 0.18 + 0.5 * hash1(slot * 3.1 + seed * 7.0);
    float wave = smoothstep(0.0, 0.25, age) * exp(-age * 1.8) + 0.6 * smoothstep(0.7, 1.0, age) * exp(-max(age - 0.8, 0.0) * 1.6);
    return vec4(normalize(vec3(cos(az), el, sin(az))), wave * go * Clock.z);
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

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 fire = Primary.rgb;
    vec3 coal = Secondary.rgb;
    vec3 source = vec3(0.79, 0.0, 0.61);
    float toFire = 0.5 + 0.5 * dot(d, source);
    float low = smoothstep(0.50, 0.0, d.y);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.13, 0.055, 0.05), vec3(0.05, 0.03, 0.035));
    col += vec3(0.62, 0.13, 0.035) * pow(toFire, 5.0) * low * 0.8;

    if (d.y > -0.07) {
        vec4 f1 = flash(1.0, 8.3);
        vec4 f2 = flash(2.0, 12.7);
        float glow = f1.w * exp(-10.0 * (1.0 - dot(d, f1.xyz))) + f2.w * exp(-15.0 * (1.0 - dot(d, f2.xyz)));
        vec3 red = vec3(1.0, 0.20, 0.13);

        // high torn smoke
        vec3 q = vec3(d.x, 0.0, d.z) / (d.y + 0.5) * 2.0 + vec3(t * 0.03, t * 0.012, -t * 0.015);
        q.xz += (noise3(q * 1.3 + 8.0) - 0.5) * 1.2;
        float smoke = noise3(q) * 0.52 + noise3(q * 2.3 + 3.0) * 0.30 + noise3(q * 5.1) * 0.18;
        vec3 far = mix(coal * 0.55, vec3(0.30, 0.20, 0.19), smoothstep(0.3, 0.85, smoke));
        far = mix(far, vec3(0.55, 0.13, 0.05), pow(toFire, 4.0) * low * 0.75);
        col = mix(col, far, smoothstep(0.25, 0.6, smoke) * (1.0 - 0.8 * smoothstep(0.2, 0.0, d.y)) * Clock.y);
        col += red * glow * (0.2 + 0.5 * smoke) * Clock.y;

        // storm heaps
        vec3 p = d * vec3(3.3, 5.6, 3.3) + vec3(t * 0.045, 0.0, -t * 0.022);
        float big = noise3(p * 0.40 + vec3(11.0, t * 0.012, 6.0)) * 0.6 + noise3(p * 0.9 + 14.0) * 0.4;
        vec4 k = heap(p, t * 0.3, 0.8);
        float cover = smoothstep(0.42, 0.55, big * 0.64 + k.w * 0.46);
        vec2 down = d.xz / max(length(d.xz), 0.05);
        float top = sat(0.40 + dot(k.xyz, vec3(-0.2, 0.85, -0.15)) * 0.6 + (k.w - 0.55) * 0.5);
        float under = sat(0.22 + dot(k.xyz, vec3(down.x * 0.45 + source.x * 0.3, -0.75, down.y * 0.45 + source.z * 0.3)) * 0.75);
        vec3 c = mix(coal * 0.55, vec3(0.44, 0.33, 0.32), top * top);
        c = mix(c, mix(vec3(0.42, 0.09, 0.045), fire * 0.95, pow(toFire, 4.0) * 0.8), under * under * (0.25 + 0.75 * low) * (0.35 + 0.65 * toFire));
        c += red * glow * (0.12 + 0.75 * top);
        c = mix(c, Horizon.rgb, smoothstep(0.22, 0.0, d.y) * 0.65);
        col = mix(col, c, cover * Clock.y);

        float e = embers(d, 44.0, 3.2, 0.06, 0.18) * 0.8 + embers(d.zyx, 19.0, 1.9, 0.06, 0.13);
        col += mix(fire, vec3(1.0, 0.80, 0.5), sat(e * 0.7)) * e * smoothstep(-0.02, 0.1, d.y) * Clock.y;
    }
    finish(col, d);
}
