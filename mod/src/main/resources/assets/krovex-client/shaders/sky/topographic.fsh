#version 330

#moj_import <krovex-client:sky_paint.glsl>

// A dark contour map of mountains that slowly change shape: hair-thin even lines, every fifth one stronger,
// soft relief between them, glowing peaks, a pulse of light that climbs the heights.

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

void main() {
    vec3 d = normalize(skyPos);
    vec3 deep = vec3(0.020, 0.013, 0.045);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.055, 0.030, 0.115), deep);
    if (d.y > -0.07) {
        float t = Clock.x;
        vec3 main1 = Primary.rgb;
        vec3 ink = Secondary.rgb;

        // the mountains: three sizes, each drifting its own way, so the land changes shape instead of sliding
        vec3 w1 = d.yzx * 3.7 + vec3(0.0, 2.0, 4.0) + sin(t * 0.021) * 2.0;
        vec3 w2 = d.zxy * 9.1 + vec3(1.0, 3.0, 5.0) - sin(t * 0.017) * 3.0;
        vec3 w = d + 0.16 * sin(w1) + 0.05 * sin(w2);
        vec4 a = land(TURN * w * 2.2 + vec3(t * 0.016, 40.0 - t * 0.013, t * 0.010));
        vec4 b = land(w.yzx * 4.7 + vec3(-t * 0.022, t * 0.017, 9.0));
        vec4 c = land(TURN * w.zxy * 9.6 + vec3(5.0, -t * 0.026, t * 0.020));
        float h = a.x * 0.58 + b.x * 0.28 + c.x * 0.14;
        vec3 slope = (a.yzw * TURN) * 2.2 * 0.58 + b.wyz * 4.7 * 0.28 + (c.yzw * TURN).yzx * 9.6 * 0.14;
        slope += 0.592 * (slope * cos(w1)).zxy + 0.455 * (slope * cos(w2)).yzx;
        slope -= d * dot(slope, d);
        float pixel = max(length(dFdx(d)) + length(dFdy(d)), 0.00001) * 0.5;
        float steep = max(length(slope), 0.0001);

        // relief: light from one side, shade on the other
        vec3 sun = normalize(vec3(0.55, 0.62, -0.56));
        float relief = -dot(slope, sun) * 0.55;
        float peak = smoothstep(0.50, 0.80, h);
        float level = smoothstep(0.22, 0.80, h);
        vec3 body = mix(ink * 0.45, main1 * 0.36, level * level) + main1 * peak * peak * 0.30;
        body *= 0.80 + clamp(relief, -0.60, 1.3);
        body += deep * 0.6;

        // lines of equal width: distance to the next level divided by the slope
        float steps = h * 46.0;
        float off = abs(fract(steps) - 0.5);
        float thin = (0.5 - off) / (46.0 * steep);
        float number = floor(steps + 0.5);
        float main5 = 1.0 - step(0.5, mod(number, 5.0));
        float width = mix(0.00085, 0.0017, main5);
        float line = 1.0 - smoothstep(width - pixel * 0.5, width + pixel, thin);
        line *= smoothstep(0.02, 0.14, steep);
        line *= min(1.0, width * 2.0 / max(pixel, 0.0001));
        float halo = exp(-thin * 130.0) * main5 * smoothstep(0.05, 0.3, steep);

        // the pulse climbs from the valleys to the peaks, fading in and out
        float run = fract(t * 0.055);
        float pulse = exp(-pow((h - mix(0.18, 0.88, run)) * 17.0, 2.0)) * smoothstep(0.0, 0.15, run) * smoothstep(1.0, 0.80, run);

        vec3 bright = mix(main1, vec3(1.0), 0.45);
        vec3 lineCol = mix(main1 * 0.70, bright, smoothstep(0.30, 0.78, h));
        vec3 map = body + main1 * halo * (0.12 + 0.25 * level) + main1 * pulse * 0.16;
        map = mix(map, lineCol, line * (mix(0.42, 0.85, main5) + 0.15 * level));
        map += bright * line * pulse * 0.75;

        map = mix(map, Horizon.rgb, smoothstep(0.24, 0.0, d.y) * 0.85);
        col = mix(col, map, Clock.y);
    }
    finish(col, d);
}
