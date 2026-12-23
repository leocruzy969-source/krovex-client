#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Dusk: the sun touches the horizon and lights a broken cloud deck from below, rose and orange near it, plum far from it.
// Long dark bars lie in front of the light, thin streaks hang high above, the first stars come out overhead.

const vec3 SUN = vec3(0.7850, 0.0480, 0.6176);

// Heaped noise on a flat sheet: broad masses, then round puffs with creases between them. fine 0..1 = how much small detail
float heaps(vec3 p, float fine, int octaves) {
    float sum = noise3(p) * 0.50 + noise3(TURN * p * 2.05 + 3.1) * 0.24;
    float amp = 0.165;
    vec3 q = TURN * p * 4.3 + 7.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(q) * 2.0 - 1.0;
        sum += amp * mix(0.45, sqrt(n * n + 0.006), i > 1 ? fine : 1.0);
        amp *= 0.60;
        q = TURN * q * 2.13 + 5.0;
    }
    return sum;
}

// long flat banks seen from the side: r = direction on the ground, y = height
float bars(vec2 r, float y, float t, int octaves) {
    float bend = (noise3(vec3(r * 2.6, 7.0)) - 0.5) * 0.06;
    vec3 p = vec3(r * 1.7 + t * vec2(0.004, -0.003), (y + bend) * 23.0);
    float sum = noise3(p) * 0.56;
    float amp = 0.23;
    p = p * vec3(3.1, 3.1, 1.9) + 5.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(p) * 2.0 - 1.0;
        sum += amp * sqrt(n * n + 0.01);
        amp *= 0.58;
        p = p.yxz * vec3(2.3, 2.3, 1.75) + 3.0;
    }
    return sum;
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    float toSun = dot(d, SUN);
    float side = 0.5 + 0.5 * toSun;
    float ball = max(toSun, 0.0);
    float h = max(d.y, 0.0);

    vec3 warm = gradient(h * 1.30, vec3(1.0, 0.60, 0.34), vec3(0.78, 0.31, 0.43), Secondary.rgb * vec3(1.2, 1.15, 1.15));
    vec3 cool = gradient(h * 1.45, vec3(0.66, 0.38, 0.47), vec3(0.30, 0.205, 0.44), Secondary.rgb * vec3(0.60, 0.66, 0.76));
    vec3 col = mix(cool, warm, smoothstep(0.10, 1.0, side));
    col = mix(col, Horizon.rgb, smoothstep(0.14, 0.0, d.y) * 0.75);
    float low = smoothstep(0.70, 0.0, h);
    float glare = pow(ball, 9.0) * 0.26 + pow(ball, 70.0) * 0.16;
    col += vec3(1.0, 0.56, 0.24) * glare * low;

    if (d.y > -0.07) {
        // first stars
        float night = smoothstep(0.38, 0.95, d.y + 0.25 * (1.0 - side));
        if (night > 0.0) {
            vec2 a = stars(d, 120.0, 0.14, 0.5);
            vec2 b = stars(d, 50.0, 0.09, 0.4);
            col += vec3(1.0, 0.93, 0.88) * (a.x * 0.6 + b.x) * night * 0.9;
        }

        // the sun itself, half sunk in haze
        float away = length(d - SUN);
        float disc = 1.0 - smoothstep(0.047, 0.050, away);
        col += vec3(0.7, 0.36, 0.13) * exp(-max(away - 0.048, 0.0) * 15.0) * 0.38 * Clock.y;
        col = mix(col, max(col, vec3(1.0, 0.95, 0.72)), disc * smoothstep(-0.02, 0.05, d.y) * Clock.y);

        vec2 toward = normalize(SUN.xz);
        vec2 across = vec2(-toward.y, toward.x);

        // thin high streaks
        vec2 f = d.xz / (d.y + 0.42);
        vec2 g = vec2(dot(f, across), dot(f, toward)) + vec2(t * 0.006, 0.0);
        float bend = noise3(vec3(g * 0.9, 3.0));
        g.y += (bend - 0.5) * 0.9 + g.x * 0.22;
        float wisp = noise3(vec3(g * vec2(1.8, 2.4), t * 0.01)) * 0.40 + noise3(vec3(g * vec2(3.6, 8.0), 9.0)) * 0.30 + noise3(vec3(g.yx * vec2(17.0, 8.0) + bend * 3.0, 5.0)) * 0.18 + noise3(vec3(g * vec2(19.0, 36.0), 5.0)) * 0.12;
        wisp = smoothstep(0.48, 0.86, wisp + (bend - 0.55) * 0.60) * smoothstep(0.05, 0.30, d.y);
        vec3 wispCol = mix(vec3(0.40, 0.27, 0.50), mix(Primary.rgb, vec3(1.0, 0.45, 0.45), 0.45), smoothstep(0.30, 1.0, side));
        col = mix(col, wispCol, wisp * mix(0.38, 0.55, side) * Clock.y);

        // the broken deck
        float fine = smoothstep(0.03, 0.22, d.y);
        vec2 q = d.xz / (d.y + 0.17) * 0.62;
        vec3 p = vec3(q.x + t * 0.010, q.y - t * 0.007, 2.0 + t * 0.008);
        p.xy += (vec2(noise3(p * 1.4 + 11.0), noise3(p * 1.4 + 41.0)) - 0.5) * 0.35;
        p.xy = vec2(dot(p.xy, across), dot(p.xy, toward) * 1.35);
        float field = heaps(p, fine, 6);
        float gaps = 0.52 + 0.05 * smoothstep(0.5, 0.95, d.y);
        float cover = smoothstep(gaps, gaps + 0.085, field);
        if (cover > 0.0) {
            float near1 = heaps(p + vec3(0.0, 0.035, 0.0), fine, 4);
            float near2 = heaps(p + vec3(0.0, 0.16, 0.0), fine, 2);
            float mass = smoothstep(gaps + 0.02, gaps + 0.26, field);
            float light = (field - near1) * 6.0 + (field - near2) * 3.2 - mass * 0.75 + 0.08;
            light = 0.5 + 0.62 * light / (1.0 + abs(light) * 0.9);
            vec3 shade = mix(Secondary.rgb * vec3(1.35, 1.35, 1.14), vec3(0.34, 0.165, 0.33), smoothstep(0.1, 1.0, side));
            vec3 mid = mix(vec3(0.34, 0.225, 0.46), vec3(0.80, 0.33, 0.40), smoothstep(0.1, 0.95, side));
            vec3 lit = mix(vec3(0.60, 0.38, 0.58), mix(Primary.rgb, vec3(1.0, 0.56, 0.30), 0.45), smoothstep(0.15, 0.95, side));
            vec3 c = mix(shade, mid, smoothstep(0.10, 0.52, light));
            c = mix(c, lit, smoothstep(0.46, 0.84, light));
            c += vec3(0.16, 0.15, 0.06) * smoothstep(0.72, 1.0, light) * side * side;
            float thin = 1.0 - mass;
            c += vec3(1.0, 0.60, 0.30) * thin * thin * pow(ball, 6.0) * 0.35;
            c = mix(c, col, 0.80 * smoothstep(0.16, 0.0, d.y));
            col = mix(col, c, cover * (0.80 + 0.18 * mass) * smoothstep(-0.01, 0.07, d.y) * Clock.y);
        }

        // long bars low over the horizon, dark against the light, their lower edges burning
        if (d.y < 0.24) {
            vec2 r = d.xz / max(length(d.xz), 0.2);
            float hold = smoothstep(0.23, 0.10, d.y) * smoothstep(0.005, 0.045, d.y);
            float a = bars(r, d.y, t, 4);
            float cut = 0.585 - 0.07 * hold;
            float cover = smoothstep(cut, cut + 0.11, a) * hold;
            if (cover > 0.0) {
                float under = sat(0.35 + (a - bars(r, d.y - 0.010, t, 2)) * 4.0);
                vec3 c = mix(vec3(0.33, 0.21, 0.42), vec3(0.50, 0.19, 0.31), smoothstep(0.3, 1.0, side));
                c = mix(c, mix(vec3(0.70, 0.42, 0.50), vec3(1.0, 0.58, 0.30), smoothstep(0.4, 1.0, side)), under * (0.35 + 0.45 * pow(ball, 3.0)));
                c = mix(c, Horizon.rgb, 0.12 + 0.6 * smoothstep(0.09, 0.0, d.y));
                c += vec3(1.0, 0.60, 0.22) * ((1.0 - cover) * 0.35 * pow(ball, 6.0) + pow(ball, 70.0) * 0.30);
                col = mix(col, c, cover * 0.88 * Clock.y);
            }
        }
    }
    finish(col, d);
}
