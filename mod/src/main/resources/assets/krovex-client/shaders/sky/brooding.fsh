#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Brooding: long heavy rolls of fog grey cloud press down on far dark hills; one warm slit of light stays open at the horizon
// and catches the undersides.

const vec3 SUN = vec3(0.75, 0.02, 0.66);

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
    vec2 sun = normalize(SUN.xz);
    float side = max(length(d.xz), 0.05);
    float el = d.y / side;
    vec2 ring = d.xz / side;
    float facing = sat(0.5 + 0.5 * dot(ring, sun));
    float warm = pow(facing, 5.0);
    float breath = 0.88 + 0.12 * sin(t * 0.31);

    vec3 slit = mix(vec3(0.52, 0.54, 0.58), vec3(1.0, 0.64, 0.32), smoothstep(0.1, 0.9, warm));
    vec3 col = mix(slit, vec3(0.33, 0.35, 0.39), smoothstep(0.06, 0.40, d.y));
    col += vec3(1.0, 0.72, 0.40) * pow(facing, 60.0) * exp(-max(el, 0.0) * 9.0) * 0.45 * breath;
    if (d.y > -0.07) {
        float up = max(d.y, 0.0) + 0.16;
        vec2 flat1 = d.xz / up;
        // rolls lie across the light
        vec2 q = vec2(dot(flat1, sun), dot(flat1, vec2(-sun.y, sun.x)));
        float lift = 0.085 + 0.10 * (noise3(vec3(ring * 1.9 + t * 0.008, 3.0)) - 0.35);
        vec3 sum = vec3(0.0);
        float open = 1.0;
        for (int i = 0; i < 2; i++) {
            if (open < 0.02) break;
            float k = float(i);
            vec2 s = q * vec2(1.75, 1.05) * (0.85 + 0.5 * k) + vec2(-t * (0.050 - 0.022 * k), k * 9.0 + t * 0.008);
            s.x += (noise3(vec3(q * vec2(0.5, 0.7), t * 0.01 + k * 6.0)) - 0.5) * 1.2;
            vec4 c = relief(s, t + k * 50.0, i == 0);
            float big = noise3(vec3(s * 0.45, 5.0 + k * 7.0 + t * 0.012));
            float face = dot(c.xy, vec2(1.0, 0.2)) + c.w * 0.5;
            float f = k > 0.5 ? 1.0 : smoothstep(0.50, 0.62, big + (c.z - 0.6) * 0.30 + c.w * 0.35);
            f *= smoothstep(lift + 0.035 * k, lift + 0.035 * k + 0.045, el + (c.z - 0.6) * 0.07 + c.w * 0.10);
            float shape = 0.46 - face * 0.45 + (c.z - 0.62) * 0.75 + c.w * 0.45 + (big - 0.5) * 0.50;
            vec3 body = mix(vec3(0.095, 0.103, 0.125), vec3(0.43, 0.45, 0.49), smoothstep(0.0, 1.0, shape)) * (0.72 + 0.28 * k);
            float low = sat(0.42 + face * 0.95 + (c.z - 0.62) * 0.7);
            float reach = exp(-max(el - 0.05, 0.0) * 4.2) * warm * breath;
            body += vec3(1.0, 0.50, 0.22) * low * low * reach * 1.25;
            body += vec3(1.0, 0.66, 0.36) * warm * smoothstep(0.09, 0.0, el - lift) * 0.16;
            body = mix(body, vec3(0.42, 0.44, 0.48), 0.45 * smoothstep(0.30, 0.0, el) * (1.0 - warm));
            sum += body * f * open;
            open *= 1.0 - f;
        }
        col = mix(col, sum + col * open, Clock.y);
        // hills and mist
        float far = 0.030 + 0.055 * noise3(vec3(ring * 4.0, 3.0)) + 0.016 * noise3(vec3(ring * 15.0, 8.0)) + 0.004 * noise3(vec3(ring * 60.0, 1.0));
        float mist = noise3(vec3(ring * 3.0 + t * 0.03, el * 14.0)) * 0.6 + noise3(vec3(ring * 8.0 - t * 0.02, el * 30.0)) * 0.4;
        vec3 hill = mix(vec3(0.17, 0.18, 0.21), vec3(0.34, 0.24, 0.20), warm * 0.7);
        hill = mix(hill, Horizon.rgb, 0.15 + 0.75 * smoothstep(0.065, 0.0, el + (mist - 0.5) * 0.03));
        col = mix(col, hill, smoothstep(0.002, -0.002, el - far) * Clock.y);
    }
    finish(col, d);
}
