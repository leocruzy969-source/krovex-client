#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Squall: a shelf cloud rolls in, layer over layer with stark white edges, a dark belly and grey curtains of rain below it.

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

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 ahead = vec3(cos(FRONT), 0.0, sin(FRONT));
    vec3 across = vec3(-ahead.z, 0.0, ahead.x);
    float side = max(length(d.xz), 0.05);
    float el = d.y / side;
    float x = atan(dot(d, across), dot(d, ahead));
    float front = 0.5 + 0.5 * dot(d, ahead);

    vec3 col = gradient(d.y * 1.2, vec3(0.47, 0.52, 0.59), vec3(0.22, 0.26, 0.33), vec3(0.10, 0.125, 0.17));
    if (d.y > -0.07) {
        // a torn steel ceiling behind it, every lump with a white rim
        float up = max(d.y, 0.0) + 0.17;
        vec2 q0 = d.xz / up * 1.15 + ahead.xz * t * 0.060;
        vec4 k = relief(q0 * 1.3, t * 1.4, false);
        float face = dot(k.xy, -ahead.xz) * 0.8 + k.w * 0.5;
        float big = noise3(vec3(q0 * 0.55, 2.0 + t * 0.015)) * 0.65 + noise3(vec3(q0 * 1.3, 9.0)) * 0.35;
        float f = big * 1.05 + (k.z - 0.6) * 0.30 + k.w * 0.24 - 0.40;
        float cover = smoothstep(0.0, 0.10, f);
        float shade = sat(0.42 + face * 0.62 + (k.z - 0.62) * 0.80 - (big - 0.5) * 0.7);
        vec3 steel = mix(vec3(0.075, 0.09, 0.12), vec3(0.34, 0.39, 0.47), smoothstep(0.0, 0.58, shade));
        steel = mix(steel, vec3(0.86, 0.90, 0.96), smoothstep(0.55, 1.0, shade + 0.28 * smoothstep(0.16, 0.0, f)));
        steel = mix(steel, vec3(0.36, 0.41, 0.48), smoothstep(0.24, 0.0, d.y) * 0.75);
        col = mix(col, steel, cover * 0.96 * Clock.y);

        // the shelf
        float arch = cos(clamp(x * 0.80, -1.5708, 1.5708));
        float edge = 0.30 * arch - 0.02 + (noise3(vec3(x * 2.0, 4.0, t * 0.025)) - 0.5) * 0.07 * arch;
        float thick = 0.34 + 0.30 * arch;
        float ends = smoothstep(0.10, 0.55, arch + (noise3(vec3(x * 3.0, el * 4.0, 6.0)) - 0.5) * 0.35);
        float v = (el - edge) / thick;
        if (ends > 0.0 && v < 1.15) {
            if (v > -0.12) {
                // layers rolling up and over
                vec4 c = relief(vec2(x * 3.6 + t * 0.03, v * 3.2 - t * 0.05), t, true);
                c.z += c.w * 0.5;
                float tier = 3.6 * sqrt(max(v + 0.12, 0.0)) + (noise3(vec3(x * 1.7, v * 1.5, t * 0.02 + 8.0)) - 0.5) * 1.5 + (c.z - 0.62) * 0.80 * smoothstep(0.70, 0.32, v) - t * 0.012;
                float s = fract(tier);
                float rim = smoothstep(0.0, 0.10, s) * smoothstep(0.55, 0.08, s);
                float hollow = smoothstep(0.60, 1.0, s);
                float light = 0.24 + 0.48 * rim * smoothstep(0.80, 0.50, v) - 0.24 * hollow * smoothstep(0.75, 0.40, v) + c.y * 0.42 + c.w * 0.35 + (c.z - 0.62) * 0.75 + 0.10 * v;
                light *= 0.65 + 0.35 * smoothstep(0.2, 0.9, arch);
                light = mix(light, 0.40, 0.85 * smoothstep(0.42, 0.72, v));
                vec3 shelf = mix(vec3(0.055, 0.067, 0.09), vec3(0.30, 0.35, 0.43), smoothstep(0.0, 0.50, light));
                shelf = mix(shelf, vec3(0.93, 0.96, 1.0), smoothstep(0.50, 1.05, light) * (0.93 + 0.35 * c.w));
                float low = v + (c.z - 0.62) * 0.10;
                float body = smoothstep(0.0, 0.025, low) * smoothstep(0.90, 0.48, v + (c.z - 0.6) * 0.5);
                col = mix(col, shelf, body * ends * Clock.y);
            }
            // under it: dark belly, pale light far off, curtains of rain
            float under = smoothstep(0.02, -0.05, v) * ends * Clock.y;
            if (under > 0.0) {
                float h = sat(el / max(edge, 0.02));
                float lean = x + el * 0.22;
                float strand = noise3(vec3(lean * 7.0 + t * 0.05, el * 0.7 + t * 0.10, 5.0)) * 0.42 + noise3(vec3(lean * 30.0 + t * 0.08, el * 1.6 + t * 0.6, 11.0)) * 0.30 + noise3(vec3(lean * 85.0, el * 3.0 + t * 1.3, 17.0)) * 0.12 + noise3(vec3(lean * 260.0, el * 6.0 + t * 2.6, 23.0)) * 0.16;
                vec3 deep = mix(vec3(0.40, 0.46, 0.53), vec3(0.060, 0.072, 0.095), smoothstep(0.10, 0.95, h + (noise3(vec3(x * 4.0, el * 9.0 - t * 0.04, t * 0.04)) - 0.5) * 0.5));
                deep = mix(deep, vec3(0.26, 0.31, 0.37), smoothstep(0.34, 0.70, strand) * 0.80 * smoothstep(1.0, 0.55, h));
                col = mix(col, deep, under);
            }
        }
        col = mix(col, Horizon.rgb * 1.25, smoothstep(0.06, 0.0, d.y) * 0.85);
    }
    finish(col, d);
}
