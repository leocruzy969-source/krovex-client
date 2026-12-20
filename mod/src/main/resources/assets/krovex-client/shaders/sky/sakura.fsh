#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Cherry blossom evening: fluffy painted clouds in pink and lavender, petals on the wind that tumble as they fall.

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

// one depth of petals: x = cover, y = light side
vec2 petals(vec3 d, float scale, float fall, float drift, float amount, float size, float soft) {
    float t = Clock.x;
    vec3 move = vec3(-t * drift + 0.6 * sin(t * 0.4 + scale), t * fall, t * drift * 0.5 + 0.6 * sin(t * 0.31 + scale * 3.0));
    vec4 f = fleck(d, scale, move, amount);
    if (f.z <= 0.0) return vec2(0.0);
    float turn = f.w * 40.0 + t * (0.5 + f.w);
    float c = cos(turn);
    float s = sin(turn);
    vec2 o = vec2(f.x * c - f.y * s, f.x * s + f.y * c) / (size * (0.7 + 0.6 * f.w));
    float flip = cos(t * (0.9 + 1.3 * f.w) + f.w * 90.0);
    o.x /= 0.22 + 0.50 * abs(flip);
    o.x /= 1.0 - 0.45 * clamp(o.y, -1.0, 1.0);
    float notch = 0.25 * max(0.0, 1.0 - abs(o.x) * 4.0) * step(0.0, o.y);
    float r = length(o) + notch;
    return vec2((1.0 - smoothstep(1.0 - soft, 1.0, r)) * f.z, sat(0.5 + 0.4 * flip + 0.25 * o.y));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 sun = normalize(vec3(0.78, 0.16, 0.60));
    float toSun = 0.5 + 0.5 * dot(d, sun);
    vec3 pink = Primary.rgb;

    vec3 warm = gradient(d.y * 1.15, vec3(1.0, 0.80, 0.70), vec3(0.93, 0.56, 0.68), vec3(0.42, 0.32, 0.62));
    vec3 cool = gradient(d.y * 1.15, vec3(0.93, 0.70, 0.76), vec3(0.64, 0.46, 0.74), vec3(0.28, 0.23, 0.50));
    vec3 col = mix(cool, warm, smoothstep(0.1, 1.0, toSun));
    col += vec3(1.0, 0.75, 0.5) * pow(toSun, 24.0) * 0.28;

    if (d.y > -0.07) {
        vec2 st = stars(d, 80.0, 0.12, 0.5);
        col += st.x * smoothstep(0.55, 0.95, d.y) * 0.5;

        // feathery far clouds
        vec2 flat1 = d.xz / (d.y + 0.5);
        vec3 q = vec3(dot(flat1, vec2(-0.61, 0.79)) * 1.8, t * 0.012, dot(flat1, vec2(0.79, 0.61)) * 3.2);
        q.z += (noise3(q * 0.8 + 11.0) - 0.5) * 2.2;
        q.x += t * 0.02;
        float wisp = noise3(q) * 0.5 + noise3(q * 2.1 + 5.0) * 0.3 + noise3(q * 4.6) * 0.2;
        col = mix(col, mix(vec3(0.80, 0.60, 0.84), vec3(1.0, 0.82, 0.80), toSun), smoothstep(0.45, 0.80, wisp) * 0.55 * Clock.y);

        // fluffy banks
        vec3 p = d * vec3(3.6, 5.4, 3.6) + vec3(-t * 0.028, 0.0, t * 0.014);
        float big = noise3(p * 0.40 + vec3(7.0, t * 0.008, 2.0)) * 0.62 + noise3(p * 0.95 + 4.0) * 0.38;
        big += 0.16 * smoothstep(0.42, 0.10, d.y) - 0.08 * smoothstep(0.4, 1.0, d.y);
        if (big > 0.32) {
            vec4 k = heap(p, t * 0.22, 0.45);
            float cover = smoothstep(0.56, 0.64, big * 0.70 + k.w * 0.46);
            float shade = sat(0.46 + dot(k.xyz, normalize(sun + vec3(0.0, 0.75, 0.0))) * 0.60 + (k.w - 0.55) * 0.35);
            vec3 dark = mix(mix(Secondary.rgb, vec3(0.55, 0.42, 0.72), 0.70), vec3(0.78, 0.46, 0.66), toSun);
            vec3 lit = mix(mix(pink, vec3(0.92, 0.80, 0.96), 0.45), mix(pink, vec3(1.0, 0.93, 0.84), 0.65), smoothstep(0.2, 1.0, toSun));
            vec3 c = mix(dark, lit, smoothstep(0.05, 0.95, shade));
            c += vec3(1.0, 0.8, 0.6) * pow(toSun, 14.0) * (1.0 - cover) * 0.4;
            c = mix(c, Horizon.rgb, smoothstep(0.22, 0.0, d.y) * 0.7);
            col = mix(col, c, cover * 0.96 * Clock.y);
        }

        // petals, far to near
        float low = smoothstep(-0.03, 0.08, d.y) * Clock.y;
        vec2 a = petals(d, 46.0, 1.7, 1.5, 0.22, 0.24, 0.35);
        col = mix(col, mix(vec3(0.88, 0.48, 0.64), vec3(1.0, 0.84, 0.89), a.y), a.x * 0.8 * low);
        a = petals(d.zyx, 25.0, 1.2, 1.2, 0.20, 0.24, 0.22);
        col = mix(col, mix(vec3(0.90, 0.47, 0.64), vec3(1.0, 0.88, 0.92), a.y), a.x * 0.95 * low);
        a = petals(d, 11.0, 0.7, 0.8, 0.16, 0.19, 0.4);
        col = mix(col, mix(vec3(0.93, 0.52, 0.67), vec3(1.0, 0.90, 0.94), a.y), a.x * 0.9 * low);
    }
    finish(col, d);
}
