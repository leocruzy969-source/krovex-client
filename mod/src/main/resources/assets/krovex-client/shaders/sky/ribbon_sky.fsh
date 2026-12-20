#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Ribbon sky: long silk ribbons wind across a lavender evening, between cauliflower towers lit pink from a glowing horizon.

const vec3 SUN = vec3(0.35, 0.62, -0.70);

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

// like noise3 but without the small steps of the graphics card, for edges that run across the whole sky
float calm(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 at = ivec2(i.xy) + ivec2(37, 239) * int(i.z);
    vec2 a = mix(texelFetch(NoiseSampler, at & 255, 0).rg, texelFetch(NoiseSampler, (at + ivec2(1, 0)) & 255, 0).rg, f.x);
    vec2 b = mix(texelFetch(NoiseSampler, (at + ivec2(0, 1)) & 255, 0).rg, texelFetch(NoiseSampler, (at + ivec2(1, 1)) & 255, 0).rg, f.x);
    vec2 v = mix(a, b, f.y);
    return mix(v.x, v.y, f.z);
}

// one silk ribbon of cloud: a thin band round the sky, crossing sideways in slow curves. x = light, y = cover, z = the shine
vec3 silk(vec3 d, vec3 axis, float high, float wide, float seed, float t) {
    float off = dot(d, axis) - high;
    if (abs(off) > 0.30) return vec3(0.0);
    vec3 flat1 = normalize(d - axis * dot(d, axis));
    float bend = (calm(flat1 * 1.5 + vec3(seed, t * 0.030, seed * 2.0)) - 0.5) * 0.36 + (calm(flat1 * 3.4 + vec3(t * 0.040, seed, 4.0)) - 0.5) * 0.08;
    bend *= 1.2 - 0.95 * high;
    float swell = noise3(flat1 * 2.3 + vec3(9.0, seed, -t * 0.04));
    float w = wide * (0.25 + 1.6 * swell * swell);
    // the silk turns over: it gets narrow and bright where it twists
    float twist = calm(flat1 * 2.9 + vec3(seed * 3.0, 2.0, t * 0.05));
    w *= 0.45 + 0.75 * smoothstep(0.25, 0.60, twist);
    float u = (off - bend) / w;
    if (abs(u) > 1.0) return vec3(0.0);
    float thread = calm(vec3(u * 1.8 + seed, flat1.xz * 1.6 + t * 0.03)) * 0.50 + calm(vec3(u * 5.5 + seed * 3.0, flat1.zx * 2.2 - t * 0.02)) * 0.32 + noise3(vec3(u * 14.0 + seed, flat1.xz * 3.2)) * 0.18;
    float run = noise3(flat1 * 2.4 + vec3(-t * 0.16, seed, t * 0.11));
    // one crisp edge, one that melts away
    float body = smoothstep(-1.0, -0.72, u) * smoothstep(1.0, -0.35, u);
    body *= 0.45 + 0.75 * smoothstep(0.28, 0.62, thread);
    return vec3(sat(0.10 + 0.75 * smoothstep(0.28, 0.72, thread) + 0.45 * smoothstep(0.2, -0.8, u)), sat(body), smoothstep(0.50, 0.80, run));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 sun = normalize(vec3(0.80, 0.10, 0.56));
    float toSun = 0.5 + 0.5 * dot(d, sun);
    vec3 col = gradient(d.y * 1.15, mix(vec3(0.78, 0.42, 0.74), vec3(1.0, 0.56, 0.72), smoothstep(0.3, 1.0, toSun)), vec3(0.60, 0.42, 0.84), vec3(0.30, 0.22, 0.62));
    col += vec3(1.0, 0.62, 0.62) * pow(toSun, 16.0) * 0.30;
    if (d.y > -0.07) {
        vec2 st = stars(d, 90.0, 0.10, 0.6);
        col += vec3(1.0, 0.92, 1.0) * st.x * smoothstep(0.35, 0.9, d.y) * 0.6;
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float lean = k * 2.3 + 0.7;
            vec3 axis = normalize(vec3(cos(lean) * 0.34, 1.0, sin(lean) * 0.34));
            vec3 s = silk(d, axis, 0.31 + 0.165 * k, 0.085 - 0.008 * k, k * 13.0 + 3.0, t);
            vec3 c = mix(mix(vec3(0.58, 0.36, 0.80), vec3(0.95, 0.44, 0.68), pow(toSun, 2.0)), mix(vec3(0.93, 0.72, 0.97), vec3(1.0, 0.84, 0.80), pow(toSun, 2.0)), s.x);
            c = mix(c, vec3(1.0, 0.95, 0.98), s.z * 0.6);
            col = mix(col, c, s.y * 0.9 * (0.72 + 0.28 * s.z) * smoothstep(0.02, 0.22, d.y) * Clock.y);
        }
        float side = max(length(d.xz), 0.05);
        float el = d.y / side;
        vec2 ring = d.xz / side;
        vec3 sum = vec3(0.0);
        float open = 1.0;
        for (int i = 0; i < 3; i++) {
            if (open < 0.02) break;
            float k = float(i);
            vec3 c = towers(d, el, ring, t * (0.0055 - 0.002 * k) + 0.9 + k * 2.0, 5.2 + 4.2 * k, 0.86 - 0.24 * k, 0.50 - 0.07 * k, 11.0 + 17.0 * k, t * 0.05);
            if (c.x <= 0.0) continue;
            float light = sat(c.y + 0.10 + 0.10 * (toSun - 0.5));
            vec3 body = mix(vec3(0.46, 0.30, 0.68), vec3(0.80, 0.56, 0.83), smoothstep(0.0, 0.45, light));
            body = mix(body, mix(vec3(1.0, 0.82, 0.90), vec3(1.0, 0.92, 0.86), toSun), smoothstep(0.34, 1.0, light));
            vec3 haze = mix(Horizon.rgb, vec3(1.0, 0.58, 0.74), 0.55 * toSun);
            body = mix(body, haze, 0.05 + 0.20 * k + (0.92 - 0.2 * k) * smoothstep(0.17 - 0.03 * k, -0.01, el));
            sum += body * c.x * open;
            open *= 1.0 - c.x;
        }
        col = mix(col, sum + col * open, Clock.y);
    }
    finish(col, d);
}
