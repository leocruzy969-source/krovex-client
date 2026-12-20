#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Polar Night: deep blue night with fine stars, a milky way, brushed moonlit clouds low down and one calm aurora band.

const vec3 MOON = vec3(-0.62, 0.50, 0.60);
const vec3 BAND = vec3(0.52, 0.48, -0.706);
const vec2 SIDE = vec2(0.80, 0.60);

float wisps(vec3 p, int octaves, float t) {
    float w = noise3(p * 0.8 + vec3(t, 4.0, -t));
    float v = noise3(p * 0.8 + vec3(9.0, t, 2.0));
    return fbm(p + vec3(w * 1.9 + t, v * 0.9, w * 1.1 - t * 0.6), octaves);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x * 0.05;
    vec3 col = gradient(d.y * 1.05, Horizon.rgb, vec3(0.026, 0.070, 0.205), vec3(0.010, 0.026, 0.082));

    if (d.y > -0.08) {
        // milky way: a soft river of light with dark lanes
        float off = dot(d, BAND);
        float n = fbm(d * 4.2 + 11.0, 3);
        float river = exp(-off * off * 16.0);
        float core = exp(-off * off * 60.0);
        float lane = smoothstep(0.42, 0.66, fbm(d * vec3(6.5, 5.5, 6.5) + 31.0, 3)) * core;
        float milk = river * smoothstep(0.30, 0.78, n) * (1.0 - 0.75 * lane);
        float high = smoothstep(0.02, 0.35, d.y);
        col += power * high * milk * mix(vec3(0.10, 0.17, 0.36), vec3(0.33, 0.33, 0.44), core * n * 1.3);

        // stars: dust, normal ones, a few bigger soft ones
        vec2 dust = stars(d, 170.0, 0.10 + 0.30 * river, 0.2);
        vec2 mid = stars(d, 95.0, 0.17, 0.5);
        vec2 big = stars(d, 34.0, 0.075, 0.45);
        float clear = smoothstep(0.0, 0.22, d.y);
        vec3 star = dust.x * 0.42 * vec3(0.75, 0.85, 1.0);
        star += mid.x * mix(vec3(0.70, 0.84, 1.0), vec3(1.0, 0.93, 0.84), step(0.72, mid.y));
        star += big.x * big.x * big.x * 1.5 * mix(vec3(0.72, 0.86, 1.0), vec3(1.0, 0.90, 0.78), step(0.75, big.y));

        // aurora: one faint curtain low on one side
        vec2 flat2 = d.xz / max(length(d.xz), 0.05);
        float facing = dot(flat2, SIDE);
        if (facing > 0.0 && d.y < 0.75) {
            float u = flat2.x * SIDE.y - flat2.y * SIDE.x;
            float curve = 0.17 + 0.07 * sin(u * 3.1 + t * 2.1) + 0.11 * (noise2(vec2(u * 3.4 + t * 1.3, t)) - 0.5);
            float up = d.y - curve;
            float rays = noise2(vec2(u * 21.0 + t * 2.4, t * 2.0)) * 0.6 + noise2(vec2(u * 58.0 - t * 3.0, t * 2.6 + 9.0)) * 0.4;
            float tall = 0.10 + 0.16 * rays;
            float veil = smoothstep(-0.028, 0.012, up) * exp(-max(up, 0.0) / tall);
            float patches = 0.45 + 0.75 * noise2(vec2(u * 2.6 - t * 1.6, 5.0 + t));
            veil *= patches * (0.55 + 0.65 * rays) * smoothstep(0.1, 0.75, facing);
            vec3 glow = mix(Primary.rgb, Secondary.rgb, smoothstep(0.02, 0.26, up));
            col += power * veil * 0.27 * glow;
        }

        // brushed clouds: thick low down, thin strokes higher up
        vec3 p = vec3(d.x, d.y * 2.5, d.z) * 2.1;
        float n1 = wisps(p, 5, t);
        float n2 = wisps(p + MOON * 0.16, 2, t);
        float lowness = 1.0 - smoothstep(0.10, 0.85, d.y);
        float cover = smoothstep(0.58 - 0.17 * lowness, 0.80 - 0.10 * lowness, n1) * (0.45 + 0.55 * lowness);
        float light = sat(0.42 + (n1 - n2) * 3.6);
        float moonSide = 0.5 + 0.5 * dot(d, MOON);
        vec3 cloud = mix(vec3(0.060, 0.110, 0.245), vec3(0.36, 0.48, 0.72), light * (0.40 + 0.60 * moonSide));
        cloud = mix(Horizon.rgb, cloud, smoothstep(0.0, 0.16, d.y) * 0.85 + 0.15);
        star *= clear * (1.0 - 0.85 * cover * power);
        col = mix(col, cloud, cover * 0.86 * power) + star;

        // drifting snow haze over the ground
        float haze = exp(-max(d.y, 0.0) * 13.0) * (0.35 + 0.9 * noise3(vec3(d.x * 5.0 + t * 2.0, d.y * 16.0, d.z * 5.0 - t)));
        col = mix(col, Horizon.rgb * 1.06, haze * 0.70 * power);
    }
    finish(col, d);
}
