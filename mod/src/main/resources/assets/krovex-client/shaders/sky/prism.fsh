#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Prism: a fresh sky right after rain. The sun stands behind you, one big rainbow with its faint twin stands in the last shower, bright cumulus around it.

const vec3 SUN = vec3(-0.7980, 0.2600, -0.5450);
const float BASE = 0.55;
const float TALL = 2.5;

float hollow;

// the big shape of the clouds: below 0 = air. at = place seen from you, p = the same place in the moving air
float form(vec3 at, vec3 p) {
    float n = noise2(p.xz * 0.19) * 0.64 + noise2(p.xz * 0.47 + 9.0) * 0.36;
    float h = (p.y - BASE) / TALL;
    float r = length(at.xz);
    float f = (n - 0.560 - 0.0008 * r) * 5.2 + 0.14 - 1.15 * h * h - 0.55 * smoothstep(0.55, 0.95, dot(at.xz, vec2(0.8253, 0.5646)) / max(r, 0.01)) - 2.5 * smoothstep(8.5, 5.2, r);
    return min(f, (p.y - BASE) * 1.5);
}

// heads on heads on heads: round bumps with creases between them
float dens(vec3 at, vec3 wind, float t, int octaves) {
    vec3 p = at + wind;
    float f = form(at, p);
    if (f < -0.40) return f;
    vec3 q = p * 1.10 + vec3(0.0, -t * 0.03, 0.0);
    float amp = 0.66;
    float sum = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(q) * 2.0 - 1.0;
        sum += (sqrt(n * n + 0.006) - 0.45) * amp;
        q = TURN * q * 2.31 + 3.3;
        amp *= 0.47;
        if (f + sum < -amp) break;
    }
    hollow = sum;
    return f + sum * smoothstep(-0.22, 0.22, f) * (0.30 + 0.70 * smoothstep(0.0, 0.5, p.y - BASE));
}

// the colours of a rainbow from red (0) to violet (1), soft at both ends
vec3 bow(float x) {
    vec3 c = clamp(vec3(1.35 - abs(x - 0.10) * 3.3, 1.25 - abs(x - 0.42) * 3.4, 1.20 - abs(x - 0.72) * 3.2), 0.0, 1.0);
    c.r += 0.45 * smoothstep(0.72, 0.95, x);
    return c * smoothstep(-0.12, 0.16, x) * smoothstep(1.16, 0.78, x);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x + 3000.0;
    vec3 sun = normalize(SUN);
    float near = max(dot(d, sun), 0.0);
    float down = -dot(d, sun);
    vec3 col = gradient(d.y * 1.15, vec3(0.80, 0.91, 0.99), vec3(0.34, 0.62, 0.95), vec3(0.10, 0.34, 0.78));
    col += vec3(1.0, 0.95, 0.82) * (pow(near, 8.0) * 0.16 + pow(near, 60.0) * 0.20 + pow(near, 700.0) * 0.45);
    col = mix(col, vec3(1.0, 1.0, 0.97), smoothstep(0.99955, 0.99975, near));
    col = mix(col, Horizon.rgb, 0.70 * exp(-max(d.y, 0.0) * 24.0));
    // the shower that is moving away: a pale blue grey veil with soft falling streaks
    float front = smoothstep(0.35, 0.95, dot(d, normalize(vec3(0.8253, 0.10, 0.5646))));
    if (front > 0.0 && d.y > -0.07) {
        float across = dot(d.xz, vec2(-0.5646, 0.8253)) / max(dot(d.xz, vec2(0.8253, 0.5646)), 0.2);
        float fall1 = noise2(vec2(across * 9.0 + d.y * 1.6 + t * 0.010, d.y * 1.4 + t * 0.10)) * 0.6 + noise2(vec2(across * 26.0 + d.y * 4.6 + 7.0, d.y * 2.4 + t * 0.22)) * 0.4;
        float veil = front * smoothstep(0.62, 0.05, d.y) * smoothstep(-0.02, 0.09, d.y);
        col = mix(col, vec3(0.62, 0.74, 0.88), veil * (0.30 + 0.40 * fall1));
    }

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
            float light = l1 * 0.11 + l2 * 0.32 + clamp(l3, -1.2, 0.8) * 0.42 + cave * 1.3 + (h - 0.44) * 0.8;
            light = 0.5 + 0.5 * light / sqrt(1.0 + light * light);
            body = mix(vec3(0.46, 0.60, 0.82) * mix(vec3(1.0), Secondary.rgb / vec3(0.353, 0.561, 0.878), 0.5), vec3(0.76, 0.87, 0.98), smoothstep(0.05, 0.50, light));
            body = mix(body, Primary.rgb * vec3(1.0, 0.99, 0.96), smoothstep(0.50, 0.99, light));
            float far = 1.0 - exp(-max(at - 5.0, 0.0) * 0.030);
            body = mix(body, mix(vec3(0.66, 0.82, 0.96), Horizon.rgb, 0.5), far);
            body = mix(body, Horizon.rgb, 0.92 * smoothstep(0.13, 0.01, d.y));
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
            col = mix(col, vec3(0.96, 0.98, 1.0), veil * 0.55 * (1.0 - front) * Clock.y);
        }
    }
    col = mix(col, body, cover * Clock.y);
    if (down > 0.55) {
        // rainbow: 42 degrees round the point opposite the sun, its faint twin at 51 the other way round, darker sky between
        float angle = acos(clamp(down, -1.0, 1.0)) * 57.29578;
        float show = smoothstep(-0.01, 0.10, d.y) * (0.80 + 0.20 * noise3(d * 3.0 + vec3(t * 0.05, 0.0, 0.0))) * Clock.y;
        float inside = smoothstep(42.0, 39.5, angle) * smoothstep(10.0, 40.0, angle);
        float between = smoothstep(42.2, 43.5, angle) * smoothstep(50.5, 48.5, angle);
        col = mix(col, vec3(0.93, 0.97, 1.0), inside * 0.16 * show * front);
        col *= 1.0 - 0.07 * between * show * front;
        vec3 one = bow((42.9 - angle) / 3.4);
        vec3 two = bow((angle - 49.6) / 4.2);
        col = col * (1.0 - 0.34 * max(one.r, max(one.g, one.b)) * show) + one * vec3(0.44, 0.33, 0.30) * show;
        col = col * (1.0 - 0.14 * max(two.r, max(two.g, two.b)) * show) + two * vec3(0.18, 0.13, 0.12) * show;
    }
    finish(col, d);
}
