#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Clear day: rich clean blue, a few crisp fair weather clouds with flat bases, thin cirrus.

const vec3 SUN = vec3(0.40, 0.74, 0.54);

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
    vec3 col = gradient(d.y * 1.15, vec3(0.70, 0.87, 0.98), vec3(0.25, 0.56, 0.93), vec3(0.07, 0.29, 0.74));
    col += vec3(1.0, 0.96, 0.84) * (pow(near, 10.0) * 0.12 + pow(near, 90.0) * 0.22 + smoothstep(0.99925, 0.9996, near));
    if (d.y > -0.07) {
        // cirrus
        vec3 axis = vec3(0.80, 0.0, -0.60);
        vec3 q = d * 1.5 + vec3(t * 0.010, 0.0, t * 0.004) + 20.0;
        q += (vec3(noise3(q * 1.2), noise3(q * 1.2 + 20.0), noise3(q * 1.2 + 40.0)) - 0.5) * 0.22;
        vec3 comb = vec3(dot(q, axis), q.y, dot(q, vec3(0.60, 0.0, 0.80)));
        float feather = noise3(comb * 1.9 + 3.0) * 0.40 + noise3(comb * vec3(1.6, 8.0, 8.0)) * 0.27 + noise3(comb * vec3(3.0, 19.0, 19.0) + 7.0) * 0.20 + noise3(comb * vec3(6.0, 42.0, 42.0)) * 0.13;
        float veil = smoothstep(0.50, 0.85, feather + 0.22 * (noise3(q * 1.1 + 60.0) - 0.5)) * smoothstep(0.1, 0.5, d.y) * smoothstep(0.94, 0.60, abs(dot(d, axis)));
        col = mix(col, vec3(0.96, 0.98, 1.0), veil * 0.55 * Clock.y);

        // fair weather clouds: each one a low dome on a flat base
        float best = -9.0;
        vec2 info = vec2(0.0);
        for (int i = 0; i < 13; i++) {
            float k = float(i);
            float h1 = hash1(k + 3.0);
            float h2 = hash1(k + 17.0);
            float lift = i < 7 ? 0.085 + 0.09 * h2 : 0.50 + 0.75 * h2;
            vec3 mid = toward((i < 7 ? k * 0.897 : k * 2.4 + 0.3) + h1 * 0.9 + t * (0.0035 + 0.004 * lift), lift);
            float far = dot(d, mid);
            if (far < 0.90) continue;
            vec3 across = normalize(vec3(-mid.z, 0.0, mid.x));
            vec2 p = vec2(dot(d, across), -dot(d, cross(mid, across)));
            float f;
            float tall;
            float rise;
            if (i < 7) {
                float size = 0.15 + 0.27 * h1 * h1;
                tall = size * (0.50 + 0.32 * hash1(k + 31.0));
                float x = p.x / size;
                float hump = 0.74 + 0.26 * sin(x * 3.3 + k * 2.0) * sin(x * 1.7 + k);
                float edge = 1.0 - x * x;
                f = min(tall * hump * edge - p.y, (p.y + tall * 0.22) * 2.2) / tall;
                rise = (p.y + tall * 0.22) / (tall * 1.2);
            } else {
                float size = 0.13 + 0.12 * h1;
                tall = size * 0.6;
                vec2 o = vec2(p.x + p.y * (h2 - 0.5) * 1.4, p.y * (1.15 + 0.5 * h1)) / size;
                f = (1.0 - dot(o, o)) * 0.9;
                rise = 0.55 + 0.25 * o.y;
            }
            if (f > best) {
                best = f;
                info = vec2(rise, tall);
            }
        }
        if (best > -0.9) {
            vec4 k = cauli(d * 9.5 + vec3(-t * 0.04, 3.0, t * 0.02), t * 0.06, 1.0);
            best *= best < 0.0 ? 4.5 : 1.0;
            float f = best + (k.w - 0.62) * 1.25 * mix(0.35, 1.0, smoothstep(0.0, 0.5, info.x));
            float cover = smoothstep(0.0, 0.10, f);
            float light = 0.50 + dot(k.xyz, sun) * 0.55 + (k.w - 0.62) * 0.9 + 0.62 * (info.x - 0.42) + 0.15 * smoothstep(0.5, 0.0, f);
            light = sat(light);
            vec3 body = mix(vec3(0.50, 0.62, 0.80), vec3(0.80, 0.88, 0.97), smoothstep(0.0, 0.45, light));
            body = mix(body, vec3(1.0, 0.995, 0.97), smoothstep(0.35, 0.75, light));
            body = mix(body, Horizon.rgb, smoothstep(0.16, 0.0, d.y) * 0.75);
            col = mix(col, body, cover * Clock.y);
        }
    }
    finish(col, d);
}
