#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Storm: heaps of dark cloud that boil and roll, lightning that lights them from inside, now and then a thin bolt far away.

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

// one lightning cell: direction in xyz, strength in w
vec4 flash(float seed, float period) {
    float s = Clock.x / period + seed * 0.618;
    float slot = floor(s);
    float age = (s - slot) * period;
    float go = step(0.25, hash1(slot * 1.7 + seed * 11.0));
    float az = TAU * hash1(slot * 2.3 + seed * 5.0);
    float el = 0.14 + 0.45 * hash1(slot * 3.1 + seed * 7.0);
    float wave = smoothstep(0.0, 0.18, age) * exp(-age * 2.2) + 0.6 * smoothstep(0.6, 0.85, age) * exp(-max(age - 0.7, 0.0) * 2.0);
    return vec4(normalize(vec3(cos(az), el, sin(az))), wave * go * Clock.z);
}

// a thin branching line from the cloud base to the horizon, at the direction of a flash
float bolt(vec3 d, vec4 f, float seed) {
    vec3 side = normalize(vec3(-f.z, 0.0, f.x));
    float x = dot(d, side);
    if (f.w < 0.02 || abs(x) > 0.2 || dot(d, f.xyz) < 0.5) return 0.0;
    float y = d.y;
    float top = f.y + 0.02;
    float run = (top - y) * 16.0;
    float path = (noise2(vec2(run * 0.35, seed)) - 0.5) * 0.10 + (noise2(vec2(run, seed + 7.0)) - 0.5) * 0.035 + (noise2(vec2(run * 3.5, seed + 3.0)) - 0.5) * 0.010;
    float start = (noise2(vec2(0.0, seed)) - 0.5) * 0.10;
    path -= start;
    float off = abs(x - path);
    float fork = 0.35 + 0.4 * hash1(seed);
    float away = max(0.0, top * fork - y);
    float path2 = path + away * (0.45 + 0.3 * noise2(vec2(run * 1.3, seed + 20.0))) * (hash1(seed + 2.0) > 0.5 ? 1.0 : -1.0);
    float off2 = abs(x - path2) + (away <= 0.0 ? 1.0 : 0.0);
    float body = exp(-off * 900.0) + exp(-off * 90.0) * 0.16 + (exp(-off2 * 1300.0) * 0.6 + exp(-off2 * 110.0) * 0.07) * smoothstep(0.0, 0.1, y);
    return body * smoothstep(top, top - 0.05, y) * smoothstep(0.0, 0.03, y);
}

void main() {
    vec3 d = normalize(skyPos);
    vec3 lit = Primary.rgb * vec3(0.84, 0.94, 1.06);
    vec3 dark = Secondary.rgb;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.11, 0.135, 0.205), vec3(0.04, 0.05, 0.085));
    if (d.y > -0.07) {
        float t = Clock.x;
        float seed = floor(t / 5.3 + 0.618);
        vec4 f1 = flash(1.0, 5.3);
        vec4 f2 = flash(2.0, 7.9);
        float glow = f1.w * exp(-10.0 * (1.0 - dot(d, f1.xyz))) + f2.w * exp(-16.0 * (1.0 - dot(d, f2.xyz)));
        float low = smoothstep(0.30, 0.0, d.y);

        // the heaps in front
        vec3 p = d * vec3(3.7, 5.2, 3.7) + vec3(t * 0.035, 0.0, t * 0.015);
        float big = noise3(p * 0.4 + vec3(0.0, t * 0.012, 0.0)) * 0.6 + noise3(p * 0.9 + 4.0) * 0.4;
        vec4 h = heap(p, t * 0.35, 0.6);
        float cover = smoothstep(0.40, 0.50, big * 0.62 + h.w * 0.46);
        float shade = sat(0.43 + dot(h.xyz, vec3(0.30, 0.78, 0.18)) * 0.62 + (h.w - 0.55) * 0.55 + (big - 0.5) * 0.7);
        if (cover < 0.995) {
            // a soft torn veil behind everything
            vec3 q = d * vec3(2.4, 4.5, 2.4) + vec3(-t * 0.012, 0.0, t * 0.02);
            q += noise3(q * 1.4 + 3.0) * 0.8;
                float veil = noise3(q) * 0.45 + noise3(q * 2.3 + 8.0) * 0.28 + noise3(q * 5.1) * 0.17 + noise3(q * 11.0) * 0.10;
            vec3 back = mix(dark * 0.7, mix(dark, lit, 0.42), smoothstep(0.28, 0.85, veil));
            back = mix(back, Horizon.rgb, low * 0.85) + lit * glow * (0.25 + 0.5 * veil);
            back += lit * bolt(d, f1, seed) * min(f1.w * 1.6, 1.0) * step(0.45, hash1(seed * 3.3));
            col = mix(col, back, Clock.y);
        }
        vec3 c = mix(dark * 0.8, lit, shade * (0.3 + 0.6 * shade));
        c = mix(c, Horizon.rgb, low * 0.72);
        c += lit * glow * (0.15 + 0.85 * shade);
        col = mix(col, c, cover * Clock.y);
    }
    finish(col, d);
}
