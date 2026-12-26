#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Opal Clouds: mother-of-pearl clouds, thin silky waves very high in a blue green twilight. The sun stands just under the horizon in front
// of you and lights them from below; at their thin edges its light splits into soft bands of rose, gold, mint, turquoise and lilac.

// directions on the flat layer of the clouds: the wind (from left to right in front of you) and the way to the sun
const vec2 WIND = vec2(-0.6947, 0.7193);
const vec2 SUNWARD = vec2(0.7193, 0.6947);

// like noise3 but without the small steps of the graphics card, for shapes that run across the whole sky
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

// a long soft lens, 1 in its middle; its edge is crisper on the side of the sun and thins out like silk on the other
float lens(vec2 p, vec2 mid, vec2 size) {
    vec2 q = (p - mid) / size;
    q.y *= q.y > 0.0 ? 1.25 : 0.88;
    return exp(-dot(q, q));
}

// light split by a thin film: rose, gold, mint, turquoise, lilac and round again, all of them equally bright
vec3 film(float phase) {
    vec3 c = 0.5 + 0.5 * cos(TAU * (phase * vec3(1.0, 1.05, 1.11) - vec3(0.0, 0.32, 0.64)));
    return c + 0.8 * (0.60 - dot(c, vec3(0.25, 0.60, 0.15)));
}

// one of the first stars
float early(vec3 d, vec3 star) {
    float off = length(d - star);
    return exp(-off * off * 520000.0) + 0.10 * exp(-off * 240.0);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.231, 0.431, 0.596), vec3(0.063, 0.188, 0.369));
    if (d.y > -0.08 && power > 0.0) {
        float up = max(d.y, 0.0);
        // 1 = toward the sun, 0 = away from it
        float side = 0.5 + 0.5 * dot(d.xz, SUNWARD);
        side = side * side * (3.0 - 2.0 * side);
        vec3 pearl = Primary.rgb;
        vec3 tone = mix(vec3(0.54, 0.61, 0.80), vec3(1.0, 0.985, 0.97), side);
        vec3 glint = mix(vec3(0.74, 0.70, 0.80), vec3(1.0, 0.985, 0.97), side);

        // the air: peach, pale rose, aqua, deep blue green; warm over the sun, cool and dusky behind you
        vec3 sky = mix(mix(vec3(0.80, 0.60, 0.58), vec3(0.98, 0.76, 0.58), side), mix(vec3(0.60, 0.50, 0.62), vec3(0.90, 0.72, 0.68), side), smoothstep(0.0, 0.16, up));
        sky = mix(sky, Secondary.rgb * mix(vec3(0.52, 0.55, 0.66), vec3(0.98, 0.87, 0.84), side), smoothstep(0.07, 0.36, up));
        sky = mix(sky, mix(vec3(0.085, 0.215, 0.385), vec3(0.135, 0.360, 0.520), side), smoothstep(0.28, 0.72, up));
        sky = mix(sky, vec3(0.050, 0.170, 0.340), smoothstep(0.60, 1.0, up));
        float near = exp((dot(d, vec3(0.7183, -0.0523, 0.6938)) - 1.0) * 14.0);
        sky = mix(sky, vec3(1.0, 0.87, 0.68), near * 0.60);

        // the first stars
        float star = early(d, vec3(0.2954, 0.7771, 0.5556)) + early(d, vec3(0.4317, 0.8988, -0.0761)) + early(d, vec3(-0.5118, 0.8387, 0.1863))
                + early(d, vec3(-0.1281, 0.9272, -0.3520)) + early(d, vec3(-0.6296, 0.7193, -0.2936));
        sky += vec3(0.95, 0.98, 1.0) * star * (0.42 + 0.06 * sin(t * 0.9 + d.x * 40.0));

        // a very thin high veil that runs a little across the wind
        if (d.y > 0.08) {
            vec2 g = d.xz / (up + 0.42);
            vec2 h = vec2(dot(g, vec2(-0.4540, 0.8910)) - t * 0.0016, dot(g, vec2(0.8910, 0.4540)));
            h.y += 0.08 * sin(h.x * 2.3 + 2.0);
            float area = smoothstep(0.46, 0.76, calm(vec3(h.x * 0.8 + 30.0, h.y * 1.5 + 4.0, 23.0)));
            if (area > 0.0) {
                float thread = noise3(vec3(h.x * 1.1, h.y * 7.0, 60.0)) * 0.50 + noise3(vec3(h.x * 2.4, h.y * 19.0, 71.0)) * 0.32 + noise3(vec3(h.x * 5.0, h.y * 47.0, 83.0)) * 0.18;
                float veil = smoothstep(0.34, 0.78, thread) * area * smoothstep(0.08, 0.30, d.y);
                sky = mix(sky, mix(film(thread * 1.4 + h.y * 0.8 + 0.3), pearl, 0.72) * tone, veil * 0.42);
            }
        }

        // the opal clouds: long lenses on a flat layer, bent by slow waves
        if (d.y > 0.02) {
            vec2 f = d.xz / (up + 0.30);
            vec2 p = vec2(dot(f, WIND), dot(f, SUNWARD));
            p += vec2(0.10 * sin(p.y * 3.1 + 0.7), 0.10 * sin(p.x * 1.9 + 1.0 + t * 0.0016) + 0.035 * sin(p.x * 4.3 + p.y * 2.6 + 2.0 - t * 0.0021));
            vec2 w = p - vec2(t * 0.0025, 0.0);
            float a = calm(vec3(w.x * 0.50 + 3.0, w.y * 1.85 + 7.0, 5.0 + t * 0.0015));
            float b = calm(vec3(w.x * 1.25 + 9.0, w.y * 4.50 + 2.0, 17.0 + t * 0.0020));
            // a few always stand in front of you with open sky around them: the wind blows through them, they stay.
            // Inside them the drifting noise has only half its say, so it frays their edges but never tears them apart
            float stand = 0.42 * lens(p, vec2(-0.20, 1.14), vec2(0.70, 0.140)) + 0.38 * lens(p, vec2(0.26, 0.74), vec2(0.45, 0.075));
            stand += 0.36 * lens(p, vec2(-0.88, 1.46), vec2(0.55, 0.090)) + 0.36 * lens(p, vec2(0.72, 1.45), vec2(0.50, 0.080));
            float body = 1.1 * (a * 0.66 + b * 0.34 - 0.54) * (1.0 - 1.2 * min(stand, 0.42));
            body += stand - 0.10 * lens(p, vec2(0.0, 1.10), vec2(1.40, 0.55));
            if (body > -0.22) {
                // silk: fine fibres along the wind, and soft parallel ripples across some parts
                float silk = (noise3(vec3(w.x * 1.3, w.y * 15.0, 31.0)) - 0.5) * 0.55;
                silk += (noise3(vec3(w.x * 2.7, w.y * 36.0, 43.0)) - 0.5) * 0.30 * smoothstep(0.04, 0.16, d.y);
                silk += (noise3(vec3(w.x * 5.2, w.y * 82.0, 57.0)) - 0.5) * 0.15 * smoothstep(0.16, 0.36, d.y);
                float ripple = sin(TAU * (w.x * 5.5 + w.y * 19.0 + 0.5 * sin(w.x * 3.0))) * smoothstep(0.42, 0.70, b) * smoothstep(0.08, 0.22, d.y);
                float thick = body + silk * 0.21 + ripple * 0.018;
                float cover = smoothstep(-0.03, 0.13, thick);
                float core = smoothstep(0.07, 0.30, thick);
                float clear = smoothstep(0.03, 0.15, d.y);
                sky = mix(sky, pearl * tone, smoothstep(-0.22, 0.05, body) * clear * 0.13);

                // the colour follows the thickness, so its bands run along the edges; the thick middle is white
                float phase = thick * 3.2 + calm(vec3(w.x * 0.45 + 20.0, w.y * 1.0 + 6.0, 41.0)) * 1.1 + 0.3 * (1.0 - side);
                vec3 cloud = mix(film(phase) * glint, pearl * tone, 0.50 + 0.36 * core);
                cloud *= 0.95 + 0.06 * core + 0.30 * silk + 0.050 * ripple;
                cloud *= mix(vec3(1.0), vec3(1.0, 0.88, 0.78), exp(-up * 7.0) * side);
                sky = mix(sky, cloud, cover * clear * 0.93);
            }
        }

        // thin dark strips low over the horizon, their edges touched by the sun
        float level = max(length(d.xz), 0.05);
        float el = d.y / level;
        if (el > 0.0 && el < 0.20) {
            vec2 ring = d.xz / level;
            float band = calm(vec3(ring * 1.9 + 4.0 + t * 0.0010, el * 25.0 + 3.0)) * 0.70 + noise3(vec3(ring * 6.5 + 9.0 + t * 0.0020, el * 56.0 + 20.0)) * 0.30;
            float strip = smoothstep(0.54, 0.68, band) * smoothstep(0.004, 0.030, el) * smoothstep(0.20, 0.09, el);
            vec3 dusk = mix(vec3(0.34, 0.31, 0.50), vec3(0.44, 0.32, 0.48), side);
            dusk += vec3(0.46, 0.30, 0.10) * side * smoothstep(0.70, 0.56, band);
            sky = mix(sky, dusk, strip * 0.70);
        }
        sky = mix(sky, Horizon.rgb, 0.8 * exp(-up * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
