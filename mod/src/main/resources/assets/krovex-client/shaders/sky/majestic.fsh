#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Majestic clouds: a mountain range of cumulonimbus, cream in the sun and steel blue in the shade, cirrus far above.

const vec3 SUN = vec3(0.62, 0.46, -0.587);
const float BASE = 0.45;
const float TALL = 4.1;

float hollow;

// the big shape of the clouds: below 0 = air. at = place seen from you, p = the same place in the moving air
float form(vec3 at, vec3 p) {
    float n = noise2(p.xz * 0.17 + 71.0) * 0.64 + noise2(p.xz * 0.47 + 9.0) * 0.36;
    float h = (p.y - BASE) / TALL;
    float r = length(at.xz);
    float f = (n - 0.468 + 0.0012 * r) * 6.0 + 0.10 - 0.55 * max(h, 0.0) / (max(h, 0.0) + 0.12) - 1.30 * h * h - 2.5 * smoothstep(9.5, 6.0, r);
    return min(f, (p.y - BASE) * 1.5);
}

// heads on heads on heads: round bumps with creases between them
float dens(vec3 at, vec3 wind, float t, int octaves) {
    vec3 p = at + wind;
    float f = form(at, p);
    if (f < -0.40) return f;
    vec3 q = p * 1.05 + vec3(0.0, -t * 0.03, 0.0);
    float amp = 0.70;
    float sum = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(q) * 2.0 - 1.0;
        sum += (sqrt(n * n + 0.006) - 0.45) * amp;
        q = TURN * q * 2.31 + 3.3;
        amp *= 0.46;
        if (f + sum < -amp) break;
    }
    hollow = sum;
    return f + sum * smoothstep(-0.24, 0.24, f) * (0.30 + 0.70 * smoothstep(0.0, 0.5, p.y - BASE));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x + 3000.0;
    vec3 sun = normalize(SUN);
    float near = max(dot(d, sun), 0.0);
    vec3 col = gradient(d.y * 1.2, vec3(0.62, 0.86, 0.95), vec3(0.13, 0.43, 0.75), vec3(0.035, 0.17, 0.43));
    col += vec3(1.0, 0.95, 0.82) * (pow(near, 8.0) * 0.10 + pow(near, 60.0) * 0.16 + pow(near, 700.0) * 0.45);
    col = mix(col, vec3(1.0, 1.0, 0.97), smoothstep(0.99955, 0.99975, near));

    vec3 body = vec3(0.0);
    float cover = 0.0;
    if (d.y > 0.012 && d.y < 0.70) {
        vec3 wind = vec3(t * 0.022, 0.0, t * 0.010);
        float r = max(6.6, (BASE - 0.1) / d.y);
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
        cover = smoothstep(-0.0060, -0.0005, best) * smoothstep(46.0, 30.0, at) * smoothstep(0.012, 0.060, d.y);
        if (cover > 0.0) {
            vec3 p = d * at;
            int fine = at < 9.0 ? 5 : 4;
            float f0 = dens(p, wind, t, fine);
            float cave = hollow;
            float l1 = (f0 - dens(p + sun * 0.05, wind, t, fine)) / 0.05;
            float l2 = (f0 - dens(p + sun * 0.30, wind, t, 2)) / 0.30;
            float l3 = -form(p + sun * 1.2, p + sun * 1.2 + wind);
            float h = sat((p.y - BASE) / TALL);
            float light = l1 * 0.09 + l2 * 0.36 + clamp(l3, -1.2, 0.8) * 0.40 + cave * 1.1 + (h - 0.40) * 0.8;
            light = 0.5 + 0.5 * light / sqrt(1.0 + light * light);
            body = mix(Secondary.rgb * vec3(0.80, 0.90, 1.12), vec3(0.62, 0.74, 0.88), smoothstep(0.05, 0.52, light));
            body = mix(body, Primary.rgb * vec3(1.0, 1.01, 1.08), smoothstep(0.50, 0.96, light));
            float far = 1.0 - exp(-max(at - 6.0, 0.0) * 0.022);
            body = mix(body, mix(vec3(0.42, 0.68, 0.90), Horizon.rgb, 0.45), far * 0.85);
            body = mix(body, mix(vec3(0.62, 0.86, 0.95), Horizon.rgb, 0.6), 0.92 * smoothstep(0.13, 0.0, d.y));
        }
    }
    if (cover < 0.99 && d.y > 0.10) {
        // thin high ice clouds on a flat layer
        vec2 c = d.xz / (d.y + 0.22);
        vec3 q = vec3(dot(c, vec2(0.86, 0.51)) * 0.75, dot(c, vec2(-0.51, 0.86)) * 0.9, 3.0) + vec3(t * 0.006, 0.0, t * 0.003);
        float big = noise3(q * 0.9 + 12.0) * 0.7 + noise3(q * 2.1 + 5.0) * 0.3;
        if (big > 0.46) {
            q += (vec3(noise3(q * 1.3), noise3(q * 1.3 + 31.0), 0.5) - 0.5) * 0.65;
            float hair = noise3(q * vec3(1.4, 5.0, 1.0)) * 0.38 + noise3(q * vec3(3.1, 13.0, 1.0) + 7.0) * 0.30 + noise3(q * vec3(6.0, 31.0, 1.0)) * 0.20 + noise3(q * vec3(13.0, 70.0, 1.0)) * 0.12;
            float veil = smoothstep(0.46, 0.46 + 0.29, big) * smoothstep(0.30, 0.80, hair) * smoothstep(0.12, 0.45, d.y);
            col = mix(col, vec3(0.95, 0.98, 1.0), veil * 0.72 * Clock.y);
        }
    }
    col = mix(col, body, cover * Clock.y);

    finish(col, d);
}
