#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Ribbon sky: long silky bands of high cloud catch pink and violet light above a sea of lavender cumulus, a soft glow low in front of you.

const vec3 SUN = vec3(0.7750, 0.2400, 0.5850);
const float BASE = 0.45;
const float TALL = 2.5;

float hollow;

// the big shape of the clouds: below 0 = air. at = place seen from you, p = the same place in the moving air
float form(vec3 at, vec3 p) {
    float n = noise2(p.xz * 0.19) * 0.64 + noise2(p.xz * 0.47 + 9.0) * 0.36;
    float h = (p.y - BASE) / TALL;
    float r = length(at.xz);
    float f = (n - 0.515) * 5.2 + 0.12 - 1.15 * h * h - 0.9 * pow(max(dot(at.xz, vec2(0.7982, 0.6025)) / max(r, 0.01), 0.0), 16.0) - 2.5 * smoothstep(8.5, 5.2, r);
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
        sum += (sqrt(n * n + 0.008) - 0.45) * amp;
        q = TURN * q * 2.31 + 3.3;
        amp *= 0.47;
        if (f + sum < -amp) break;
    }
    hollow = sum;
    return f + sum * smoothstep(-0.22, 0.22, f) * (0.30 + 0.70 * smoothstep(0.0, 0.5, p.y - BASE));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x + 5000.0;
    vec3 sun = normalize(SUN);
    float near = max(dot(d, sun), 0.0);
    float side = smoothstep(-0.8, 1.0, dot(d, sun));
    float up = max(d.y, 0.0);
    vec3 col = gradient(up * 1.15, mix(vec3(0.76, 0.50, 0.80), vec3(1.0, 0.70, 0.84), side), mix(vec3(0.52, 0.38, 0.80), vec3(0.68, 0.44, 0.84), side), vec3(0.27, 0.20, 0.62));
    float away = length(d - sun);
    col = mix(col, vec3(1.0, 0.82, 0.88), exp(-away * 2.6) * 0.75);
    col += vec3(1.0, 0.80, 0.80) * exp(-away * 9.0) * 0.28;
    col = mix(col, Horizon.rgb, 0.75 * exp(-up * 22.0));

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
        cover = smoothstep(-0.0070, -0.0005, best) * smoothstep(46.0, 30.0, at) * smoothstep(0.012, 0.060, d.y);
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
            float light = l1 * 0.09 + l2 * 0.34 + clamp(l3, -1.2, 0.8) * 0.40 + cave * 0.9 + (h - 0.36) * 0.9 + 0.25 * back * smoothstep(-0.0005, -0.0060, best);
            light = 0.5 + 0.5 * light / sqrt(1.0 + light * light);
            body = mix(Secondary.rgb * vec3(0.80, 1.05, 0.96), vec3(0.80, 0.58, 0.90), smoothstep(0.05, 0.50, light));
            body = mix(body, mix(Primary.rgb * vec3(1.0, 0.90, 0.99), vec3(1.0, 0.87, 0.91), side), smoothstep(0.45, 0.92, light));
            float far = 1.0 - exp(-max(at - 5.0, 0.0) * 0.032);
            body = mix(body, mix(col, Horizon.rgb, 0.3), far);
            body = mix(body, mix(Horizon.rgb, col, 0.5), 0.85 * smoothstep(0.11, 0.0, d.y));
        }
    }
    if (cover < 0.99 && d.y > 0.09) {
        // silk: a few long bands on a flat high layer, soft bodies with fine threads that bend together
        vec2 c = d.xz / (d.y + 0.26);
        vec3 q = vec3(dot(c, vec2(0.93, 0.37)), dot(c, vec2(-0.37, 0.93)), 6.0) + vec3(t * 0.011, 0.0, t * 0.004);
        q.y += 0.75 * (noise3(vec3(q.x * 0.55, q.y * 0.30, q.z)) - 0.5) + 0.30 * sin(q.x * 0.9 + t * 0.016);
        q.xy += (vec2(noise3(q * vec3(0.9, 1.2, 1.0)), noise3(q * vec3(0.9, 1.2, 1.0) + 31.0)) - 0.5) * 0.45;
        float band = noise3(q * vec3(0.30, 1.35, 0.6) + 15.0) * 0.70 + noise3(q * vec3(0.75, 2.9, 1.0) + 4.0) * 0.30;
        float silk = smoothstep(0.47, 0.76, band);
        if (silk > 0.0) {
            float hair = noise3(q * vec3(0.9, 5.0, 1.0)) * 0.42 + noise3(q * vec3(1.7, 13.0, 1.0) + 7.0) * 0.30 + noise3(q * vec3(3.4, 31.0, 1.0)) * 0.18 + noise3(q * vec3(7.0, 72.0, 1.0)) * 0.10;
            silk *= (0.35 + 0.85 * smoothstep(0.28, 0.74, hair)) * smoothstep(0.09, 0.36, d.y);
            vec3 tint = mix(vec3(0.80, 0.62, 0.97), vec3(1.0, 0.72, 0.87), smoothstep(0.30, 0.80, side + 0.5 * (hair - 0.5)));
            tint = mix(tint, vec3(1.0, 0.91, 0.95), smoothstep(0.60, 1.20, silk) * 0.8);
            col = mix(col, tint, silk / (0.45 + silk) * 0.86 * Clock.y);
        }
    }
    col = mix(col, body, cover * Clock.y);

    finish(col, d);
}
