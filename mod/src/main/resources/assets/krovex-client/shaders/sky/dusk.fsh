#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Just after sunset: the glow on one side, long cloud banks lit from below, violet shade on the other side, first stars overhead.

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

void main() {
    vec3 d = normalize(skyPos);
    vec3 sun = vec3(0.786, 0.03, 0.618);
    float t = Clock.x;
    float toSun = dot(d, sun);
    float side = 0.5 + 0.5 * toSun;
    float h = max(d.y, 0.0);

    vec3 warm = gradient(h * 1.25, vec3(1.0, 0.60, 0.33), vec3(0.80, 0.33, 0.42), vec3(0.14, 0.10, 0.30));
    vec3 cool = gradient(h * 1.35, vec3(0.62, 0.36, 0.46), vec3(0.28, 0.20, 0.42), vec3(0.07, 0.06, 0.20));
    vec3 col = mix(cool, warm, smoothstep(0.10, 1.0, side));
    col = mix(col, Horizon.rgb, smoothstep(0.16, 0.0, d.y) * 0.8);
    float ball = max(toSun, 0.0);
    col += vec3(1.0, 0.62, 0.28) * (pow(ball, 8.0) * 0.28 + pow(ball, 90.0) * 0.35) * smoothstep(0.75, 0.0, h);

    if (d.y > -0.07) {
        // stars
        float night = smoothstep(0.35, 0.95, d.y + 0.25 * (1.0 - side));
        if (night > 0.0) {
            vec2 a = stars(d, 110.0, 0.16, 0.5);
            vec2 b = stars(d, 46.0, 0.10, 0.4);
            col += vec3(1.0, 0.93, 0.88) * (a.x * 0.6 + b.x) * night * 0.9;
        }

        // thin high streaks, combed one way
        vec2 flat1 = d.xz / (d.y + 0.45);
        vec3 q = vec3(dot(flat1, vec2(-0.618, 0.786)) * 1.6, t * 0.012, dot(flat1, vec2(0.786, 0.618)) * 3.6);
        q.z += (noise3(q * vec3(0.9, 1.0, 0.4) + 11.0) - 0.5) * 2.4;
        q.x += t * 0.02;
        float wisp = noise3(q) * 0.5 + noise3(q * vec3(1.6, 1.0, 2.4) + 5.0) * 0.3 + noise3(q * vec3(2.6, 1.0, 5.5)) * 0.2;
        wisp = smoothstep(0.46, 0.80, wisp) * smoothstep(0.02, 0.25, d.y);
        vec3 wispCol = mix(vec3(0.46, 0.28, 0.50), mix(Primary.rgb, vec3(1.0, 0.50, 0.46), 0.35), smoothstep(0.25, 1.0, side));
        col = mix(col, wispCol, wisp * 0.45 * Clock.y);

        // long banks
        vec2 flat2 = d.xz / (d.y + 0.45) * 2.9;
        vec3 p = vec3(flat2.x + t * 0.03, 0.3 + t * 0.01, flat2.y - t * 0.02);
        float big = noise3(p * 0.42) * 0.65 + noise3(p * 1.0 + 4.0) * 0.35;
        float bands = big - 0.10 * smoothstep(0.35, 0.95, d.y);
        if (bands > 0.30) {
            vec4 k = heap(p, t * 0.25, 0.7);
            float cover = smoothstep(0.54, 0.68, bands * 0.72 + k.w * 0.46);
            vec2 down = d.xz / max(length(d.xz), 0.05);
            vec3 light = normalize(vec3(sun.x * 0.7 + down.x * 0.9, -0.35, sun.z * 0.7 + down.y * 0.9));
            float glow = sat(0.50 + dot(k.xyz, light) * 0.68 - (cover - 0.6) * 0.25);
            glow *= glow;
            vec3 shade = mix(Secondary.rgb * 1.3 + vec3(0.08, 0.05, 0.10), vec3(0.42, 0.20, 0.36), smoothstep(0.1, 1.0, side) * 0.8);
            vec3 lit = mix(vec3(0.62, 0.36, 0.54), mix(Primary.rgb, vec3(1.0, 0.50, 0.34), 0.35), smoothstep(0.15, 0.95, side));
            lit += vec3(0.35, 0.28, 0.12) * pow(ball, 6.0);
            vec3 c = mix(shade, lit, glow);
            c += vec3(1.0, 0.65, 0.35) * pow(ball, 14.0) * (1.0 - cover) * 0.5;
            c = mix(c, Horizon.rgb, smoothstep(0.20, 0.0, d.y) * 0.7);
            col = mix(col, c, cover * 0.94 * Clock.y);
        }
    }
    finish(col, d);
}
