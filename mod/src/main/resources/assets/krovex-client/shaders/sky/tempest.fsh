#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Tempest: a slowly turning supercell hangs on one side: uneven bands wind round it, a wall cloud hangs lower, it glows
// from inside. A pale strip of light and a rain core lie under it. Its anvil covers the rest of the sky.

const float FRONT = 0.75;

// round pouches side by side: xy = which way they lean, z = how far they hang
vec3 pouches(vec2 p, float t) {
    vec2 cell = floor(p);
    vec4 sum = vec4(0.0, 0.0, 0.000002, 0.0000025);
    for (int i = 0; i < 9; i++) {
        vec2 c = cell + vec2(float(i % 3) - 1.0, float(i / 3) - 1.0);
        vec2 rnd = texelFetch(NoiseSampler, ivec2(c) & 255, 0).rg;
        vec2 o = p - c - 0.5 - (rnd - 0.5) * 0.75 - 0.08 * sin(t * 0.15 + rnd.yx * 40.0);
        float size = dot(o, o) / (0.55 + 0.75 * fract(rnd.x * 9.7 + rnd.y * 5.3));
        float room = max(1.0 - dot(o, o) * 0.86, 0.0);
        float w = exp(-size * 11.0) * room * room;
        sum += vec4(o, size, 1.0) * w;
    }
    return vec3(sum.xy / sum.w * 1.5, sqrt(max(1.0 - sum.z / sum.w * 1.25, 0.0)));
}

// a cloud surface seen on a flat place: xy = which way it leans, z = how far it bulges (0..1), w = fine grain (about -0.5..0.5).
// small = with smaller pouches on the big ones
vec4 relief(vec2 r, float t, bool small) {
    float fine = noise3(vec3(r * 4.3, t * 0.06)) * 0.40 + noise3(vec3(r * 9.0 + 5.0, t * 0.08 + 3.0)) * 0.30 + noise3(vec3(r * 19.0, 7.0)) * 0.20 + noise3(vec3(r * 41.0, 9.0)) * 0.10 - 0.5;
    r += (vec2(noise3(vec3(r * 0.9, 3.0 + t * 0.02)), noise3(vec3(r * 0.9, 23.0 + t * 0.02))) - 0.5) * 1.0 + fine * 0.30;
    vec3 a = pouches(r, t);
    if (!small) return vec4(a.xy * 0.72, a.z, fine);
    vec3 b = pouches(r * 2.3 + 7.7, t);
    return vec4(a.xy * 0.62 + b.xy * 0.26, a.z * 0.70 + b.z * 0.30, fine);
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

// lightning inside the storm: xy = where, z = how bright
vec3 spark(float seed, float period) {
    float s = Clock.x / period + seed * 0.618;
    float slot = floor(s);
    float age = (s - slot) * period;
    float wave = smoothstep(0.0, 0.25, age) * exp(-age * 1.5) + 0.7 * smoothstep(0.8, 1.1, age) * exp(-max(age - 0.9, 0.0) * 1.4);
    return vec3((hash1(slot * 2.3 + seed * 5.0) - 0.5) * 1.3, 0.20 + 0.55 * hash1(slot * 3.1 + seed * 7.0), wave * Clock.z * step(0.2, hash1(slot * 1.7 + seed * 11.0)));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 ahead = vec3(cos(FRONT), 0.0, sin(FRONT));
    vec3 across = vec3(-ahead.z, 0.0, ahead.x);
    float side = max(length(d.xz), 0.05);
    float el = d.y / side;
    float x = atan(dot(d, across), dot(d, ahead));
    float front = 0.5 + 0.5 * dot(d, ahead);

    vec3 pale = vec3(0.70, 0.80, 0.74);
    vec3 col = gradient(d.y * 1.3, mix(vec3(0.30, 0.35, 0.38), pale, smoothstep(0.55, 1.0, front) * 0.95), vec3(0.16, 0.19, 0.23), vec3(0.085, 0.10, 0.13));
    if (d.y > -0.07) {
        vec3 f1 = spark(1.0, 6.1);
        vec3 f2 = spark(2.0, 4.3);
        float lit = 0.0;
        vec2 at = vec2(x, el);
        lit += f1.z * exp(-dot(at - f1.xy, at - f1.xy) * 9.0);
        lit += f2.z * 0.8 * exp(-dot(at - f2.xy, at - f2.xy) * 14.0);
        vec3 spark1 = vec3(0.60, 0.76, 1.0);

        vec3 storm = vec3(0.0);
        float body = 0.0;
        if (front > 0.30) {
            // the storm itself: one turning body, leaning out toward the top, with a lowered wall cloud under it
            float up1 = atan(el);
            float wide = 0.56 + 0.20 * smoothstep(0.05, 0.35, up1) + 0.95 * smoothstep(0.30, 0.95, up1);
            float u = x / wide + (noise3(vec3(x * 2.4, up1 * 5.0, t * 0.03)) - 0.5) * 0.12;
            if (abs(u) < 1.15) {
                float cu = clamp(u * 0.88, -0.99, 0.99);
                float deep = sqrt(1.0 - cu * cu);
                float ang = asin(cu) + t * 0.045;
                // seen from below, everything round it bends down in the middle
                float v = up1 + 0.10 * deep * (0.25 + up1);
                vec4 c = relief(vec2(ang * 2.6, v * 5.2 - ang * 0.35), t, true);
                float bulge = c.z + c.w * 0.5;
                float rag = (bulge - 0.6) * 0.055 + (noise3(vec3(cos(ang) * 2.0, sin(ang) * 2.0, v * 2.0 + 3.0)) - 0.5) * 0.12;
                // three bands of different thickness, each winding a little up as it goes round
                float lip = 0.0;
                float under = 0.0;
                for (int i = 0; i < 3; i++) {
                    float k = float(i);
                    float mid = i == 0 ? 0.245 : (i == 1 ? 0.43 : 0.76);
                    float thick = i == 0 ? 0.075 : (i == 1 ? 0.20 : 0.15);
                    thick *= 0.65 + 0.7 * noise3(vec3(cos(ang) * 1.3 + k * 5.0, sin(ang) * 1.3, 4.0));
                    float s1 = (v - mid - 0.045 * sin(ang + k * 2.1) - rag * (0.8 + 0.5 * k)) / thick;
                    lip = max(lip, smoothstep(0.0, 0.10, s1) * smoothstep(1.0, 0.12, s1) * (1.0 - 0.18 * k));
                    under = max(under, smoothstep(-0.75, -0.05, s1) * smoothstep(0.10, -0.02, s1));
                }
                // wall cloud
                float drop = smoothstep(0.30, 0.17, abs(x - 0.06 + c.w * 0.10 + (noise3(vec3(el * 14.0, t * 0.04, 2.0)) - 0.5) * 0.07));
                float base = 0.150 - 0.085 * drop + (bulge - 0.6) * 0.020 + c.w * 0.045 + (noise3(vec3(x * 9.0, t * 0.05, 6.0)) - 0.5) * 0.022;
                body = smoothstep(base, base + 0.018, el) * smoothstep(0.95, 0.82, abs(u) - (bulge - 0.6) * 0.30 - c.w * 0.12) * smoothstep(0.98, 0.70, up1 + (bulge - 0.6) * 0.30);
                c.xy *= 1.0 - 0.65 * drop;
                c.z = mix(c.z, 0.62, 0.65 * drop);
                c.w *= 1.0 + 0.5 * drop;
                float light = 0.26 - c.y * 0.42 + c.x * cu * 0.25 + c.w * 0.36 + (c.z - 0.62) * 0.62;
                light += 0.40 * lip - 0.30 * under - 0.10 * deep;
                light += 0.20 * smoothstep(0.10, 0.0, el - base) - 0.12 * drop * smoothstep(0.17, 0.10, el);
                light = sat(light);
                storm = mix(vec3(0.030, 0.038, 0.052), vec3(0.18, 0.225, 0.27), smoothstep(0.0, 0.55, light));
                storm = mix(storm, vec3(0.50, 0.60, 0.62), smoothstep(0.45, 1.0, light) * 0.85);
                // light from inside: always a faint glow in the hollows, and the flashes
                float heart = exp(-dot(vec2(x * 1.5, up1 - 0.36), vec2(x * 1.5, up1 - 0.36)) * 7.0) * (0.75 + 0.25 * sin(t * 0.4));
                storm += vec3(0.20, 0.34, 0.46) * heart * (0.25 + 0.75 * under + 0.5 * light) * 0.62;
                storm += spark1 * lit * (0.18 + 0.75 * light + 0.45 * under) * 0.85;
            }
        }
        if (body < 0.99) {
            // the anvil and torn clouds over the rest of the sky
            float up = max(d.y, 0.0) + 0.17;
            vec2 q0 = d.xz / up * 1.30 + ahead.zx * t * 0.030;
            vec2 from = normalize(ahead.xz * 4.0 - d.xz / up);
            vec4 k = relief(q0 * 1.2, t, false);
            float face = dot(k.xy, from) * 0.8 + k.w * 0.5;
            float big = noise3(vec3(q0 * 0.5, 7.0 + t * 0.01));
            float cover = smoothstep(0.20, 0.45, big + (k.z - 0.4) * 0.40 + k.w * 0.3);
            float shade = sat(0.38 + face * 0.55 + (k.z - 0.62) * 0.65 + (big - 0.5) * 0.35);
            vec3 torn = mix(vec3(0.060, 0.072, 0.092), vec3(0.40, 0.46, 0.50), shade * (0.80 + 0.40 * front));
            torn += spark1 * (f1.z + f2.z * 0.6) * shade * smoothstep(0.45, 1.0, front) * 0.22;
            torn = mix(torn, Horizon.rgb * 1.15, smoothstep(0.13, 0.0, d.y) * 0.5);
            col = mix(col, torn, cover * (0.35 + 0.65 * smoothstep(0.02, 0.25, d.y)) * Clock.y);

        }

        if (front > 0.30) {
            // the rain core, falling beside the base
            float curtain = exp(-pow((x + 0.46 - el * 0.25) / 0.26, 2.0));
            float strand = noise3(vec3((x - el * 0.25) * 26.0, el * 1.2 + t * 0.5, 3.0)) * 0.6 + noise3(vec3((x - el * 0.25) * 70.0, el * 2.0 + t * 0.9, 9.0)) * 0.4;
            col = mix(col, vec3(0.17, 0.205, 0.235), sat(curtain * (0.55 + 0.6 * strand)) * smoothstep(0.32, 0.10, el) * Clock.y);

            col = mix(col, storm, body * Clock.y);
            // a bolt out of the base now and then
            float slot = floor(t / 6.1 + 0.618);
            float far = FRONT + 0.25 + 0.35 * (hash1(slot * 7.7) - 0.5);
            vec4 cell = vec4(normalize(vec3(cos(far), 0.14, sin(far))), f1.z);
            col += vec3(0.75, 0.86, 1.0) * bolt(d, cell, slot) * min(f1.z * 1.4, 1.0) * step(0.35, hash1(slot * 3.3)) * smoothstep(0.17, 0.12, el);
        }
        col = mix(col, mix(Horizon.rgb, pale * 0.75, smoothstep(0.80, 1.0, front) * 0.6), smoothstep(0.055, 0.0, d.y) * 0.8);
    }
    finish(col, d);
}
