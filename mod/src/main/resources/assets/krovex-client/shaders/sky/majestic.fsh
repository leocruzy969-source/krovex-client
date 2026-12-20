#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Majestic clouds: towers of cream white cumulus standing round you in three distances, steel blue shade, cirrus far above.

// Cauliflower cloud surface: balls on balls, each a crisp dome. xyz = which way it faces, w = height 0..1.
vec4 balls(vec3 p) {
    vec3 base = floor(p - 0.5);
    vec4 sum = vec4(0.0, 0.0, 0.0, 0.00001);
    for (int i = 0; i < 8; i++) {
        vec3 cell = base + vec3(float(i & 1), float((i >> 1) & 1), float((i >> 2) & 1));
        vec2 rnd = texelFetch(NoiseSampler, (ivec2(cell.xy) + ivec2(37, 239) * int(cell.z)) & 255, 0).rg;
        vec3 o = p - cell - 0.2 - vec3(rnd, fract(rnd.x * 7.31 + rnd.y * 3.77)) * 0.6;
        float w = max(0.0, 1.0 - dot(o, o) * 1.9);
        w *= w;
        w *= w;
        w *= w;
        sum += vec4(o, 1.0) * w;
    }
    return vec4(sum.xyz / sum.w * 1.5, sqrt(sqrt(sqrt(sum.w))) * 0.95);
}

// big heads carrying smaller heads carrying fine curls. rough 0 = smooth, 1 = torn
vec4 cauli(vec3 p, float boil, float rough) {
    vec3 m = p * 1.1 + vec3(0.0, -boil, 0.0);
    p += (vec3(noise3(m), noise3(m + 31.0), noise3(m + 67.0)) - 0.5) * 0.6;
    vec3 fine = p * 4.6;
    float e1 = noise3(fine + vec3(0.0, boil, 0.0));
    vec4 a = balls(p * 0.55 + 1.3 + (e1 - 0.5) * 0.10 * rough);
    vec4 b = balls(TURN * p * 1.45 + 3.7 + (e1 - 0.5) * 0.75 * rough);
    float e2 = noise3(fine * 2.3 + b.xyz + 5.0);
    float e3 = noise3(fine * 5.1 + 9.0);
    float e = e1 * 0.50 + e2 * 0.31 + e3 * 0.19 - 0.5;
    return vec4(a.xyz * 0.78 + (b.xyz * TURN) * 0.36 + vec3(0.0, e * 1.7 * rough, 0.0), a.w * 0.55 + b.w * 0.27 + e * 0.34 * rough + 0.10);
}

const vec3 SUN = vec3(0.62, 0.52, -0.587);

// one distance of towers: x = cover, y = light 0..1, z = how deep inside the cloud
vec3 towers(vec3 d, float el, vec2 ring, float turn, float scale, float high, float gaps, float seed, float t) {
    float c = cos(turn);
    float s = sin(turn);
    vec2 r = vec2(ring.x * c - ring.y * s, ring.x * s + ring.y * c);
    float sky1 = noise3(vec3(r * 1.35 + 9.0, seed + el * 0.2));
    float sky2 = noise3(vec3(r * 3.6 + 5.0, seed + 4.0 + el * 0.7));
    float top = high * (smoothstep(gaps, 0.92, sky1 * 0.72 + sky2 * 0.36) * 1.25 - 0.12 + (sky2 - 0.5) * 0.35);
    float room = 1.3 / scale;
    if (el > top + room) return vec3(0.0);
    vec3 p = vec3(r.x, el * 1.05, r.y) * scale + seed;
    vec4 k = cauli(p, t, 1.0);
    float f = top - el + (k.w - 0.66) * room * 1.5;
    float cover = smoothstep(0.0, 0.07 / scale, f);
    if (cover <= 0.0) return vec3(0.0);
    vec3 sun = vec3(SUN.x * c - SUN.z * s, SUN.y, SUN.x * s + SUN.z * c);
    float light = 0.40 + dot(k.xyz, sun) * 0.78 + (k.w - 0.62) * 0.75;
    light += 0.30 * smoothstep(0.35 * high, 0.0, f) - 0.34 * smoothstep(0.30, 1.0, f / max(top, 0.05));
    return vec3(cover, light, f);
}

// one bird seen from below: p in wing lengths, flap -1..1; returns how dark it is
float bird(vec2 p, float flap, float soft) {
    float x = abs(p.x);
    if (x > 1.1 || abs(p.y) > 1.0) return 0.0;
    float wing = flap * 0.55 * x + 0.34 * sin(min(x, 1.0) * 2.6) * (1.0 - 0.3 * flap) - 0.12;
    float thick = 0.10 * (1.0 - x * 0.75) + 0.10 * exp(-x * 14.0);
    return smoothstep(thick + soft, thick - soft * 0.5, abs(p.y - wing)) * smoothstep(1.02, 0.94, x);
}

// a direction from its turn and its height
vec3 toward(float az, float el) {
    return vec3(cos(az) * cos(el), sin(el), sin(az) * cos(el));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 sun = normalize(SUN);
    float near = max(dot(d, sun), 0.0);
    vec3 col = gradient(d.y * 1.2, vec3(0.60, 0.86, 0.95), vec3(0.13, 0.43, 0.75), vec3(0.035, 0.17, 0.43));
    col += vec3(0.9, 0.95, 0.9) * (pow(near, 8.0) * 0.14 + pow(near, 120.0) * 0.45);
    if (d.y > -0.07) {
        float side = max(length(d.xz), 0.05);
        float el = d.y / side;
        vec2 ring = d.xz / side;
        // cirrus
        vec3 q = d * 1.7 + vec3(t * 0.010, 0.0, t * 0.006);
        q += (vec3(noise3(q * 1.2), noise3(q * 1.2 + 20.0), noise3(q * 1.2 + 40.0)) - 0.5) * 0.22;
        vec3 comb = vec3(dot(q, vec3(0.28, 0.0, 0.96)), dot(q, vec3(0.0, 1.0, 0.0)), dot(q, vec3(-0.96, 0.0, 0.28)));
        float feather = noise3(comb * 1.9 + 3.0) * 0.40 + noise3(comb * vec3(1.6, 8.0, 8.0)) * 0.27 + noise3(comb * vec3(3.0, 19.0, 19.0) + 7.0) * 0.20 + noise3(comb * vec3(6.0, 42.0, 42.0)) * 0.13;
        float veil = smoothstep(0.50, 0.80, feather + 0.22 * (noise3(q * 1.1 + 60.0) - 0.5)) * smoothstep(0.1, 0.5, d.y) * smoothstep(0.97, 0.80, abs(dot(d, vec3(0.28, 0.0, 0.96))));
        col = mix(col, vec3(0.93, 0.97, 1.0), veil * 0.75 * Clock.y);

        // towers, near to far
        vec3 haze = mix(Horizon.rgb, vec3(0.70, 0.90, 0.97), 0.5);
        float patch1 = smoothstep(0.3, 0.7, noise3(vec3(ring * 2.2 + t * vec2(0.05, 0.03), el * 1.5)));
        vec3 sum = vec3(0.0);
        float open = 1.0;
        for (int i = 0; i < 3; i++) {
            if (open < 0.02) break;
            float k = float(i);
            vec3 c = towers(d, el, ring, t * (0.0060 - 0.0017 * k) + k * 2.0, 5.2 + 4.2 * k, 0.95 - 0.27 * k, 0.50 - 0.07 * k, 11.0 + 17.0 * k, t * 0.05);
            if (c.x <= 0.0) continue;
            float light = sat(c.y + 0.22 * (patch1 - 0.5));
            vec3 body = mix(vec3(0.25, 0.40, 0.60), vec3(0.66, 0.74, 0.82), smoothstep(0.0, 0.45, light));
            body = mix(body, vec3(1.0, 0.965, 0.88), smoothstep(0.35, 0.80, light));
            body = mix(body, haze, 0.04 + 0.15 * k + (0.94 - 0.15 * k) * smoothstep(0.17 - 0.03 * k, -0.01, el));
            sum += body * c.x * open;
            open *= 1.0 - c.x;
        }
        col = mix(col, sum + col * open, Clock.y);

        // birds circling on the warm air
        float dark = 0.0;
        for (int g = 0; g < 3; g++) {
            float k = float(g);
            vec3 mid = toward(0.75 + k * 2.09 + 0.35 * sin(t * 0.031 + k * 2.0), 0.44 + 0.08 * sin(t * 0.05 + k));
            if (dot(d, mid) > 0.965) {
                vec3 across = normalize(vec3(-mid.z, 0.0, mid.x));
                vec2 p = vec2(dot(d, across), -dot(d, cross(mid, across)));
                for (int i = 0; i < 5; i++) {
                    float b = float(i) + k * 5.0;
                    float turn = t * (0.22 + 0.06 * hash1(b)) + b * 1.9;
                    vec2 at = vec2(cos(turn), 0.42 * sin(turn)) * (0.07 + 0.10 * hash1(b + 4.0)) + vec2(0.0, (hash1(b + 9.0) - 0.5) * 0.07);
                    float beat = smoothstep(0.35, 0.75, noise2(vec2(t * 0.3, b * 7.0)));
                    vec2 o = (p - at) / (0.013 + 0.007 * hash1(b + 2.0)) / vec2(0.6 + 0.4 * abs(sin(turn)), 1.0);
                    dark = max(dark, bird(o, 0.25 + beat * 0.75 * sin(t * 7.0 + b), 0.06));
                }
            }
        }
        col = mix(col, vec3(0.08, 0.13, 0.22), dark * 0.9 * Clock.y);
    }
    finish(col, d);
}
