#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Pastel dawn: the sun has just come up between banks of soft cloud, gold rims toward it, lavender shade away from it, rose feathers high above.

const vec3 SUN = vec3(0.7766, 0.1987, 0.5978);
const float BASE = 0.45;
const float TALL = 2.6;

float hollow;

// the big shape of the clouds: below 0 = air. at = place seen from you, p = the same place in the moving air
float form(vec3 at, vec3 p) {
    float n = noise2(p.xz * 0.19) * 0.64 + noise2(p.xz * 0.47 + 9.0) * 0.36;
    float h = (p.y - BASE) / TALL;
    float r = length(at.xz);
    float f = (n - 0.540 - 0.0008 * r) * 5.2 + 0.12 - 1.15 * h * h - 1.6 * pow(max(dot(at.xz, vec2(0.7925, 0.6100)) / max(r, 0.01), 0.0), 40.0) - 2.5 * smoothstep(8.5, 5.2, r);
    return min(f, (p.y - BASE) * 1.5);
}

// heads on heads on heads: round bumps with creases between them
float dens(vec3 at, vec3 wind, float t, int octaves) {
    vec3 p = at + wind;
    float f = form(at, p);
    if (f < -0.40) return f;
    vec3 q = p * 1.05 + vec3(0.0, -t * 0.03, 0.0);
    float amp = 0.68;
    float sum = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(q) * 2.0 - 1.0;
        sum += (sqrt(n * n + 0.009) - 0.45) * amp;
        q = TURN * q * 2.31 + 3.3;
        amp *= 0.47;
        if (f + sum < -amp) break;
    }
    hollow = sum;
    return f + sum * smoothstep(-0.22, 0.22, f) * (0.30 + 0.70 * smoothstep(0.0, 0.5, p.y - BASE));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x + 4030.0;
    vec3 sun = normalize(SUN);
    float near = max(dot(d, sun), 0.0);
    float side = smoothstep(-0.7, 1.0, dot(d, sun));
    float up = max(d.y, 0.0);
    vec3 warm = gradient(up * 1.15, vec3(1.0, 0.86, 0.68), vec3(1.0, 0.70, 0.68), vec3(0.50, 0.60, 0.90));
    vec3 cool = gradient(up * 1.35, vec3(1.0, 0.77, 0.77), vec3(0.75, 0.66, 0.91), vec3(0.40, 0.56, 0.89));
    vec3 col = mix(cool, warm, side);
    float away = length(d - sun);
    col = mix(col, vec3(1.0, 0.90, 0.72), exp(-away * 3.0) * 0.80);
    col += vec3(1.0, 0.86, 0.62) * exp(-away * 12.0) * 0.40;
    col = mix(col, vec3(1.0, 0.985, 0.92), smoothstep(0.046, 0.040, away));

    vec3 body = vec3(0.0);
    float cover = 0.0;
    if (d.y > 0.012 && d.y < 0.60) {
        vec3 wind = vec3(t * 0.022, 0.0, t * 0.010);
        float r = max(5.6, (BASE - 0.1) / d.y);
        float end = min((BASE + TALL * 1.22) / d.y, 46.0);
        float best = -9.0;
        float at = r;
        float r1 = r;
        float r2 = r;
        float f1 = -9.0;
        float f2 = -9.0;
        for (int i = 0; i < 28; i++) {
            if (r > end) break;
            float f = dens(d * r, wind, t, r < 11.0 ? 3 : 2);
            if (f > 0.0) { at = f1 < -8.0 ? r : r - (r - r1) * f / (f - f1); best = 0.0; break; }
            if (f / r > best) { best = f / r; at = r; }
            if (f1 > f2 && f1 > f && f2 > -8.0) {
                // the ray only brushes a cloud here: where between the steps was it closest
                float u = (f1 - f2) / (r1 - r2);
                float v = (f - f1) / (r - r1);
                float k = 2.0 * (v - u) / (r - r2);
                float x = -(u * (r - r1) + v * (r1 - r2)) / (r - r2) / min(k, -0.0001);
                float peak = min((f1 - 0.5 * k * x * x) / r1, -0.0004);
                if (peak > best) { best = peak; at = r1 + clamp(x, r2 - r1, r - r1); }
            }
            r2 = r1;
            f2 = f1;
            r1 = r;
            f1 = f;
            r += max(f < -0.40 ? -f * 0.95 : -f * 0.55, (0.055 + 0.0075 * r) * (0.7 + 0.10 * float(i)));
        }
        cover = smoothstep(-0.0080, -0.0005, best) * smoothstep(46.0, 30.0, at) * smoothstep(0.012, 0.060, d.y);
        if (cover > 0.0) {
            vec3 p = d * at;
            int fine = at < 9.0 ? 5 : 4;
            float f0 = dens(p, wind, t, fine);
            float cave = hollow;
            float l1 = (f0 - dens(p + sun * 0.05, wind, t, fine)) / 0.05;
            float l2 = (f0 - dens(p + sun * 0.30, wind, t, 2)) / 0.30;
            float l3 = -form(p + sun * 1.2, p + sun * 1.2 + wind);
            float h = sat((p.y - BASE) / TALL);
            float back = smoothstep(0.2, 1.0, dot(d, sun));
            float thin = smoothstep(0.35, -0.10, dens(p + d * 0.30, wind, t, 2)) + smoothstep(-0.0005, -0.0060, best);
            float light = l1 * 0.09 + l2 * 0.34 + clamp(l3, -1.2, 0.8) * 0.40 + cave * 0.9 + (h - 0.40) * 0.8 + thin * 0.32 * back;
            light = 0.5 + 0.5 * light / sqrt(1.0 + light * light);
            vec3 dark = mix(Secondary.rgb * vec3(0.90, 0.86, 0.96), vec3(0.80, 0.56, 0.70), back * 0.8);
            vec3 soft = mix(vec3(0.98, 0.76, 0.82), Primary.rgb * vec3(1.0, 0.93, 1.04), side);
            body = mix(dark, soft, smoothstep(0.05, 0.50, light));
            body = mix(body, mix(vec3(1.0, 0.89, 0.86), vec3(1.0, 0.94, 0.80), side), smoothstep(0.45, 0.90, light));
            body += vec3(0.20, 0.13, 0.04) * min(thin, 1.0) * back * back;
            float far = 1.0 - exp(-max(at - 5.0, 0.0) * 0.030);
            body = mix(body, mix(col, Horizon.rgb, 0.4), far);
            body = mix(body, mix(Horizon.rgb, vec3(1.0, 0.86, 0.70), side * 0.6), 0.85 * smoothstep(0.10, 0.0, d.y));
        }
    }
    if (cover < 0.99 && d.y > 0.10) {
        // thin high ice clouds on a flat layer
        vec2 c = d.xz / (d.y + 0.22);
        vec3 q = vec3(dot(c, vec2(0.86, 0.51)) * 0.75, dot(c, vec2(-0.51, 0.86)) * 0.9, 3.0) + vec3(t * 0.006, 0.0, t * 0.003);
        float big = noise3(q * 0.9 + 12.0) * 0.7 + noise3(q * 2.1 + 5.0) * 0.3;
        if (big > 0.42) {
            q += (vec3(noise3(q * 1.3), noise3(q * 1.3 + 31.0), 0.5) - 0.5) * 0.65;
            float hair = noise3(q * vec3(1.4, 5.0, 1.0)) * 0.38 + noise3(q * vec3(3.1, 13.0, 1.0) + 7.0) * 0.30 + noise3(q * vec3(6.0, 31.0, 1.0)) * 0.20 + noise3(q * vec3(13.0, 70.0, 1.0)) * 0.12;
            float veil = smoothstep(0.42, 0.42 + 0.29, big) * smoothstep(0.30, 0.80, hair) * smoothstep(0.12, 0.45, d.y);
            col = mix(col, mix(vec3(1.0, 0.80, 0.88), vec3(1.0, 0.92, 0.82), side), veil * 0.85 * Clock.y);
        }
    }
    col = mix(col, body, cover * Clock.y);

    finish(col, d);
}
