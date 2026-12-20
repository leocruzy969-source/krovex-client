#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Burning smoke: black clouds lit from below by fire, cracks of lava light crawling through them, embers floating up.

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

// one depth of embers, rising and swirling
float embers(vec3 d, float scale, float rise, float amount, float size) {
    float t = Clock.x;
    vec3 move = vec3(0.9 * sin(t * 0.33 + scale) - t * 0.35, -t * rise, 0.9 * cos(t * 0.27 + scale * 2.0) + t * 0.2);
    vec4 f = fleck(d, scale, move, amount);
    if (f.z <= 0.0) return 0.0;
    float r = length(f.xy) / (size * (0.5 + 0.9 * f.w));
    float flicker = 0.65 + 0.35 * sin(t * (2.0 + 4.0 * f.w) + f.w * 50.0);
    return (exp(-r * r * 7.0) * 1.4 + exp(-r * 2.4) * 0.35) * smoothstep(2.2, 1.2, r) * f.z * flicker;
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 fire = Primary.rgb;
    vec3 ash = Secondary.rgb;
    float low = smoothstep(0.55, 0.0, d.y);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.30, 0.075, 0.04), vec3(0.06, 0.015, 0.02));

    if (d.y > -0.07) {
        // glow behind the smoke, climbing like flames
        vec3 q = d * vec3(3.0, 2.2, 3.0) + vec3(0.0, -t * 0.10, t * 0.02);
        q += (noise3(q * 1.3 + vec3(0.0, -t * 0.08, 9.0)) - 0.5) * 1.5;
        float tongue = noise3(q * vec3(1.0, 0.8, 1.0)) * 0.50 + noise3(q * vec3(2.4, 1.7, 2.4) + vec3(0.0, -t * 0.12, 0.0)) * 0.32 + noise3(q * vec3(5.3, 3.6, 5.3)) * 0.18;
        float heat = sat((tongue - 0.22) * 1.75) * (0.42 + 0.72 * low);
        vec3 flame = vec3(0.10, 0.018, 0.012) + vec3(0.75, 0.13, 0.03) * smoothstep(0.05, 0.50, heat) + fire * vec3(0.55, 0.75, 0.6) * smoothstep(0.35, 0.85, heat)
                + vec3(0.25, 0.32, 0.14) * smoothstep(0.70, 1.05, heat);
        col = mix(col, flame, 0.9 * Clock.y);

        // the smoke
        vec3 p = d * vec3(3.7, 4.8, 3.7) + vec3(t * 0.02, -t * 0.045, t * 0.015);
        float big = noise3(p * 0.42 + vec3(3.0, 0.0, t * 0.01)) * 0.6 + noise3(p * 0.95 + 4.0) * 0.4;
        vec4 k = heap(p, -t * 0.35, 0.6);
        float body = big * 0.64 + k.w * 0.46;
        float cover = smoothstep(0.385, 0.50, body);
        vec2 down = d.xz / max(length(d.xz), 0.05);
        float under = sat(0.30 + dot(k.xyz, vec3(down.x * 0.45, -0.80, down.y * 0.45)) * 0.75);
        under *= under;
        float pulse = 0.75 + 0.25 * sin(t * 0.7 + big * 14.0);
        float top = sat(0.35 + k.y * 0.55 + (k.w - 0.5) * 0.8);
        vec3 c = mix(ash * 0.6, vec3(0.235, 0.115, 0.095), top * top);
        c = mix(c, vec3(0.70, 0.15, 0.045), sat(under * 1.25));
        c = mix(c, fire, under * under * (0.45 + 0.75 * low) * pulse);
        // light in the cracks between the puffs
        float vein = noise3(p * 0.8 + vec3(0.0, -t * 0.10, 20.0));
        float crack = smoothstep(0.68, 0.42, k.w) * smoothstep(0.30, 0.60, vein) * smoothstep(0.45, 0.62, body);
        c += (vec3(0.75, 0.13, 0.02) * crack + fire * crack * crack * 1.1 + vec3(0.35, 0.32, 0.15) * crack * crack * crack) * pulse;
        c = mix(c, Horizon.rgb, smoothstep(0.22, 0.0, d.y) * 0.65);
        col = mix(col, c, cover * 0.97 * Clock.y);

        float e = embers(d, 60.0, 2.2, 0.16, 0.20) * 0.8 + embers(d.zyx, 30.0, 1.5, 0.14, 0.17) + embers(d, 14.0, 0.8, 0.10, 0.12);
        col += mix(fire, vec3(1.0, 0.85, 0.55), sat(e * 0.7)) * e * smoothstep(-0.02, 0.1, d.y) * Clock.y;
    }
    finish(col, d);
}
