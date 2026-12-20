#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Winter overcast: pale light behind soft layered clouds, snow falling at four distances.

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

// one depth of snow; soft = how blurred (near flakes are out of focus)
float snow(vec3 d, float scale, float fall, float drift, float amount, float size, float soft) {
    float t = Clock.x;
    vec3 move = vec3(t * drift + 0.5 * sin(t * 0.35 + scale), t * fall, 0.4 * sin(t * 0.27 + scale * 2.0) - t * drift * 0.4);
    vec4 f = fleck(d, scale, move, amount);
    if (f.z <= 0.0) return 0.0;
    float r = length(f.xy) / (size * (0.6 + 0.8 * f.w));
    return (1.0 - smoothstep(1.0 - soft, 1.0, r)) * f.z;
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 sun = normalize(vec3(0.75, 0.42, 0.55));
    float toSun = 0.5 + 0.5 * dot(d, sun);
    vec3 pale = Primary.rgb;
    vec3 slate = mix(Secondary.rgb, vec3(0.34, 0.43, 0.60), 0.72);

    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.56, 0.66, 0.81), vec3(0.38, 0.48, 0.66));
    col = mix(col, pale, pow(toSun, 7.0) * 0.55);

    if (d.y > -0.07) {
        // far soft sheet
        vec3 q = vec3(d.x, 0.0, d.z) / (d.y + 0.5) * 2.1 + vec3(t * 0.012, t * 0.01, 0.0);
        float sheet = noise3(q) * 0.62 + noise3(q * 2.6 + 3.0) * 0.38;
        col = mix(col, mix(slate * 1.15, pale, 0.35 + 0.5 * toSun), smoothstep(0.35, 0.8, sheet) * 0.5 * Clock.y);

        // heavy snow clouds
        vec3 p = d * vec3(3.0, 5.0, 3.0) + vec3(t * 0.025, 0.0, t * 0.012);
        float big = noise3(p * 0.42 + vec3(0.0, t * 0.008, 0.0)) * 0.6 + noise3(p * 0.95 + 4.0) * 0.4;
        vec4 k = heap(p, t * 0.2, 0.75);
        float cover = smoothstep(0.42, 0.66, big * 0.66 + k.w * 0.44);
        float shade = sat(0.48 + dot(k.xyz, normalize(sun + vec3(0.0, 0.5, 0.0))) * 0.50 + (k.w - 0.55) * 0.4);
        vec3 c = mix(slate, mix(pale * vec3(0.82, 0.88, 0.95), pale * 1.04, pow(toSun, 3.0)), shade);
        c += pale * pow(toSun, 10.0) * (1.0 - cover) * 0.35;
        c = mix(c, Horizon.rgb, smoothstep(0.30, 0.0, d.y) * 0.75);
        col = mix(col, c, cover * 0.9 * Clock.y);

        // snow
        float low = smoothstep(-0.03, 0.10, d.y);
        float s = snow(d, 88.0, 5.5, 1.2, 0.45, 0.16, 0.7) * 0.6;
        s = max(s, snow(d, 52.0, 4.6, 1.3, 0.38, 0.16, 0.6) * 0.8);
        s = max(s, snow(d.zyx, 29.0, 3.6, 1.1, 0.30, 0.15, 0.6) * 0.95);
        s = max(s, snow(d, 13.0, 2.2, 0.8, 0.22, 0.13, 0.9) * 0.6);
        col = mix(col, vec3(1.0), s * low * Clock.y);
    }
    finish(col, d);
}
