#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Rainfall: wet grey layers of cloud with torn scraps drifting under them, pale light low down, veils of rain far off and
// thin slanted rain at three depths.

const vec2 PALE = vec2(0.82, 0.57);
const mat2 SPIN = mat2(0.80, 0.60, -0.60, 0.80);

float fold(float n) {
    n = n * 2.0 - 1.0;
    return sqrt(n * n + 0.035) - 0.03;
}

// One sheet of cloud seen from below. x = how thick it is here (0 and less = open), y = how much light it shows 0..1,
// z = its small puffs, about -0.3..0.3
vec3 sheet(vec2 w, float t, float seed, float need) {
    float m = noise3(vec3(w * 0.9, seed + 3.0 + t * 0.02));
    float a = fold(noise3(vec3(SPIN * w * 2.0, seed + 11.0 + t * 0.03)));
    float b = fold(noise3(vec3(w * 4.3 + 3.0, seed + 23.0 + t * 0.045)));
    float c = noise3(vec3(SPIN * w * 9.1, seed + 31.0 + t * 0.06));
    float e = noise3(vec3(w * 19.7, seed + 47.0 + t * 0.08));
    float small = b * 0.40 + c * 0.32 + e * 0.28;
    float n = m * 0.58 + a * 0.20 + small * 0.28;
    vec2 q = w + PALE * 0.22;
    float n2 = noise3(vec3(q * 0.9, seed + 3.0 + t * 0.02)) * 0.58 + fold(noise3(vec3(SPIN * q * 2.0, seed + 11.0 + t * 0.03))) * 0.20;
    float thick = n - need;
    return vec3(thick, exp(-max(thick, 0.0) * 4.5) * 0.70 + (m * 0.58 + a * 0.20 - n2) * 2.0 + 0.10, small - 0.48);
}

// thin falling drops on a tall cylinder; columns = how many around you
float drops(float around, float tall, float columns, float speed, float seed) {
    float x = (around + tall * 0.022) * columns;
    float column = mod(floor(x), columns);
    float r = hash2(vec2(column, seed));
    float y = tall * columns * 0.022 + Clock.x * speed * (0.85 + 0.3 * r) + r * 37.0;
    float k = hash2(vec2(column + seed * 7.0, mod(floor(y), 4096.0)));
    if (k > 0.55) return 0.0;
    float fx = abs(fract(x) - 0.2 - 0.6 * fract(k * 37.0));
    float fy = fract(y);
    float tail = smoothstep(0.04, 0.20, fy) * (1.0 - smoothstep(0.20, 0.60 + 0.6 * k, fy));
    return (1.0 - smoothstep(0.012, 0.075, fx)) * tail * (0.55 + 0.45 * r);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.190, 0.235, 0.315), vec3(0.095, 0.120, 0.170));
    if (d.y > -0.07) {
        float side = max(length(d.xz), 0.05);
        vec2 ring = d.xz / side;
        float up = max(d.y, 0.0);
        float bright = 0.5 + 0.5 * dot(ring, PALE);
        vec3 lit = mix(Primary.rgb, Horizon.rgb, 0.22);
        vec3 dark = mix(Secondary.rgb, vec3(0.13, 0.16, 0.215), 0.5);
        vec3 pale = mix(Horizon.rgb * 1.15, Primary.rgb, 0.12 + 0.30 * bright * bright);
        vec3 back = mix(mix(dark, lit, 0.45), pale, exp(-up * 5.0));

        vec2 dir = d.xz / (up + 0.26) * 1.35;
        dir += (vec2(noise3(vec3(dir * 0.8, t * 0.02)), noise3(vec3(dir * 0.8 + 40.0, 9.0 + t * 0.02))) - 0.5) * 0.36;
        float heavy = smoothstep(0.28, 0.72, noise3(vec3(dir * 0.62 + t * 0.008, 90.0 + t * 0.010)));
        float reach = 4.0 * (0.17 - up) + (noise3(vec3(ring * 2.3, 28.0 + t * 0.012)) - 0.5) * 1.2;
        vec3 sum = vec3(0.0);
        float open = 1.0;
        for (int i = 0; i < 3; i++) {
            float k = float(i);
            vec2 p = dir * (0.85 + 0.38 * k) + vec2(t * 0.030, t * 0.017) * (1.0 - 0.28 * k);
            float need = i == 2 ? 0.24 : 0.62 - 0.18 * k - 0.14 * heavy + 0.34 * smoothstep(0.0, 0.8, reach - 0.2 * k);
            vec3 s = sheet(p, t, 7.0 + k * 13.0, need);
            float a = i == 2 ? 1.0 : smoothstep(0.0, 0.085 + 0.04 * k, s.x);
            if (a <= 0.0) continue;
            float l = s.y + 0.06 * k + 0.06 - 0.24 * heavy;
            s.z *= smoothstep(-0.02, 0.22, up);
            l = 0.5 * (l + sqrt(l * l + 0.04));
            l = l * (1.0 + s.z * 1.7) + s.z * 0.22;
            l = l > 0.5 ? 0.5 + (l - 0.5) / (1.0 + 1.1 * (l - 0.5)) : max(l, 0.0);
            vec3 c = mix(dark, lit * (0.78 + 0.08 * k), l);
            c = mix(c, back, smoothstep(0.34, 0.02, up) * (0.42 + 0.16 * k));
            sum += open * a * c;
            open *= 1.0 - a;
            if (open < 0.03) break;
        }

        // veils of rain far off, hanging from the clouds
        if (up < 0.45) {
            float lean = up * 0.42;
            vec2 r = ring + vec2(-ring.y, ring.x) * lean;
            float where = smoothstep(0.36, 0.74, noise3(vec3(r * 2.1 + 3.0 + t * 0.010, 4.0 + t * 0.012)));
            float strand = noise3(vec3(r * 11.0, up * 1.3 + t * 0.22)) * 0.55 + noise3(vec3(r * 37.0, up * 2.0 + t * 0.7)) * 0.45;
            float veil = where * (0.55 + 0.75 * (strand - 0.15)) * smoothstep(0.45, 0.12, up);
            sum = mix(sum, mix(dark, Horizon.rgb, 0.68), sat(veil) * 0.72);
            // light mist low down
            sum = mix(sum, pale, exp(-up * 13.0) * 0.35 * (1.0 - where * 0.6));
        }
        col = mix(col, sum, Clock.y);
        col = mix(col, Horizon.rgb, smoothstep(0.08, 0.0, d.y) * 0.85);

        // rain close to you; gone before it could gather overhead
        if (d.y < 0.66) {
            float around = atan(d.z, d.x) / TAU + 0.5;
            float tall = log((1.0 + d.y) / side);
            float rain = drops(around, tall, 130.0, 1.55, 1.0) * 0.30;
            rain += drops(around, tall, 270.0, 1.75, 2.0) * 0.24;
            rain += drops(around, tall, 520.0, 1.95, 3.0) * 0.18;
            col = mix(col, Primary.rgb, sat(rain) * (1.0 - smoothstep(0.26, 0.66, d.y)) * smoothstep(-0.06, 0.06, d.y) * Clock.y);
        }
    }
    finish(col, d);
}
