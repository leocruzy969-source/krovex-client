#version 330

#moj_import <krovex-client:sky_paint.glsl>

// A dark contour map of wide, calm heights that slowly change shape. Hair-thin even lines, every fifth one stronger, the ground between
// them laid in soft layers like stacked paper, and quiet light that glides along some of the strong lines.

// smooth noise with its slope: x = value 0..1, yzw = slope. Exact (no texture filtering), so lines drawn from it are clean.
vec4 land(vec3 p) {
    vec3 c = floor(p);
    vec3 f = p - c;
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    vec3 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    ivec2 i = ivec2(c.xy) + ivec2(37, 239) * (int(c.z) & 255);
    vec2 a = texelFetch(NoiseSampler, i & 255, 0).rg;
    vec2 b = texelFetch(NoiseSampler, (i + ivec2(1, 0)) & 255, 0).rg;
    vec2 e = texelFetch(NoiseSampler, (i + ivec2(0, 1)) & 255, 0).rg;
    vec2 g = texelFetch(NoiseSampler, (i + ivec2(1, 1)) & 255, 0).rg;
    vec2 low = mix(a, b, u.x);
    vec2 high = mix(e, g, u.x);
    vec2 row = mix(low, high, u.y);
    vec2 dx = mix(b - a, g - e, u.y);
    return vec4(mix(row.x, row.y, u.z), mix(dx.x, dx.y, u.z) * du.x, mix(high.x - low.x, high.y - low.y, u.z) * du.y, (row.y - row.x) * du.z);
}

// half the width of a screen pixel in the sky
const float PIXEL = 0.00052;
const float LEVELS = 46.0;

void main() {
    vec3 d = normalize(skyPos);
    vec3 deep = vec3(0.022, 0.014, 0.052);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.055, 0.030, 0.115), deep);
    if (d.y > -0.07) {
        float t = Clock.x;
        vec3 main1 = Primary.rgb;
        vec3 ink = Secondary.rgb;

        // the heights: three sizes, each drifting its own way, so the land changes shape instead of sliding
        vec3 w1 = d.yzx * 2.6 + vec3(0.0, 2.0, 4.0) + sin(t * 0.021) * 1.4;
        vec3 w2 = d.zxy * 5.3 + vec3(1.0, 3.0, 5.0) - sin(t * 0.017) * 2.0;
        vec3 w = d + 0.17 * sin(w1) + 0.045 * sin(w2);
        vec4 a = land(TURN * w * 2.0 + vec3(t * 0.014, 40.0 - t * 0.012, t * 0.009));
        vec4 b = land(w.yzx * 4.1 + vec3(-t * 0.019, t * 0.015, 9.0));
        vec4 c = land(TURN * w.zxy * 8.3 + vec3(5.0, -t * 0.022, t * 0.017));
        float h = a.x * 0.64 + b.x * 0.27 + c.x * 0.09;
        vec3 slope = (a.yzw * TURN) * 2.0 * 0.64 + b.wyz * 4.1 * 0.27 + (c.yzw * TURN).yzx * 8.3 * 0.09;
        slope += 0.442 * (slope * cos(w1)).zxy + 0.2385 * (slope * cos(w2)).yzx;
        slope -= d * dot(slope, d);
        float steep = max(length(slope), 0.0001);
        float level = smoothstep(0.24, 0.78, h);

        // where the lines are: distance to the next level divided by the slope gives every line the same width
        float steps = h * LEVELS;
        float number = floor(steps + 0.5);
        float thin = abs(steps - number) / (LEVELS * steep);
        float strong = 1.0 - step(0.5, mod(number, 5.0));
        float clean = smoothstep(0.03, 0.16, steep);

        // stacked layers: each one a little lighter than the one below, with a soft shadow at the foot of the next
        float layer = floor(h * LEVELS / 5.0);
        float foot = ((layer + 1.0) * 5.0 / LEVELS - h) / steep;
        float lip = (h - layer * 5.0 / LEVELS) / steep;
        float tone = sat((layer - 1.4) / 5.6);
        vec3 sun = normalize(vec3(0.55, 0.62, -0.56));
        float relief = clamp(-dot(slope, sun) * 0.42, -0.45, 0.75);
        vec3 body = mix(ink * 0.42, main1 * 0.30, tone * tone) + main1 * 0.34 * smoothstep(0.54, 0.80, h);
        body = mix(body, mix(ink * 0.42, main1 * 0.36, level * level), 0.45);
        body *= 0.86 + relief;
        body *= 1.0 - 0.42 * exp(-foot * 24.0) * clean;
        body += main1 * exp(-lip * 26.0) * clean * (0.035 + 0.13 * level);
        body += deep * 0.75;

        // light that glides along some of the strong lines, and a faint swell that climbs the heights
        float some = step(0.45, hash1(number * 0.37 + 3.0));
        vec3 q = d * 1.7 + vec3(t * 0.055, -t * 0.040, t * 0.032);
        float glide = smoothstep(0.56, 0.80, noise3(q) * 0.75 + noise3(q * 2.3 + 9.0) * 0.25) * strong * some;
        float swell = 0.5 + 0.5 * sin(h * 13.0 - t * 0.33);
        swell *= swell * swell;

        float width = mix(0.00076, 0.00140, strong);
        float line = smoothstep(width + PIXEL, width - PIXEL, thin) * clean;
        float halo = strong * clean * exp(-thin * 120.0);
        vec3 bright = mix(main1, vec3(1.0), 0.48);
        vec3 lineCol = mix(main1 * 0.84, bright, smoothstep(0.30, 0.80, h) * 0.85);
        vec3 map = body + main1 * halo * (0.15 + 0.22 * level + 0.40 * glide);
        map = mix(map, lineCol, line * (mix(0.46, 0.88, strong) + 0.10 * level + 0.10 * swell));
        map += (bright * line * 0.55 + main1 * exp(-thin * 45.0) * 0.12 * clean) * glide;

        map = mix(map, Horizon.rgb, smoothstep(0.26, 0.0, d.y) * 0.92);
        col = mix(col, map, Clock.y);
    }
    finish(col, d);
}
