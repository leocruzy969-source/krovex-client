#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Overcast: a silver ceiling of soft round clouds runs away to the horizon, with a bright veiled sun and its ring behind it.

const vec3 SUN = vec3(0.72, 0.50, 0.50);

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
    vec3 sun = normalize(SUN);
    float near = max(dot(d, sun), 0.0);
    vec3 plain = gradient(d.y * 1.2, vec3(0.86, 0.875, 0.895), vec3(0.72, 0.745, 0.78), vec3(0.60, 0.63, 0.675));
    vec3 col = plain;
    if (d.y > -0.07) {
        float up = max(d.y, 0.0) + 0.20;
        vec2 q = d.xz / up * 1.55;
        vec2 from = normalize(sun.xz / (sun.y + 0.20) - d.xz / up + vec2(0.001));
        vec2 move = vec2(t * 0.030, -t * 0.018);
        float big = noise3(vec3(q * 0.42 + move * 0.5, 12.0 + t * 0.01));
        vec4 c = relief(q * 1.35 + move, t, true);
        // they come and go in fields
        float field = smoothstep(0.30, 0.55, big);
        float light = 0.46 + dot(c.xy, from) * mix(0.35, 0.85, field) + (c.z - 0.62) * mix(0.30, 0.75, field) + c.w * 0.42 + (big - 0.5) * 0.40;
        light = sat(light);
        vec3 cloud = mix(vec3(0.36, 0.395, 0.46), vec3(0.69, 0.725, 0.775), smoothstep(0.0, 0.46, light));
        cloud = mix(cloud, vec3(0.975, 0.975, 0.97), smoothstep(0.42, 1.0, light));
        col = mix(col, cloud, smoothstep(0.0, 0.16, d.y));
        // the veiled sun: the disc shows best where the cloud is thin
        float breath = 0.90 + 0.10 * sin(t * 0.25);
        float thin = sat(1.25 - c.z * 0.8 + (big - 0.5) * 0.6);
        float ring = acos(clamp(dot(d, sun), -1.0, 1.0));
        vec3 warm = vec3(1.0, 0.975, 0.92);
        col = mix(col, warm, sat(pow(near, 12.0) * 0.42 + pow(near, 80.0) * 0.50) * breath);
        col = mix(col, vec3(1.0), sat((smoothstep(0.9970, 0.9988, near) * 0.75 + pow(near, 260.0) * 0.45) * (0.75 + 0.25 * thin)));
        col += warm * 0.13 * (smoothstep(0.030, 0.0, abs(ring - 0.40)) + 0.5 * smoothstep(0.11, 0.0, abs(ring - 0.47)) * step(0.40, ring)) * thin;
        col = mix(col, Horizon.rgb, smoothstep(0.15, 0.0, d.y) * 0.85);
        col = mix(plain, col, Clock.y);
    }
    finish(col, d);
}
