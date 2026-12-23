#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Squall: a near black line of storm cloud rolls in, bank behind bank, the bright silver sky breaks open behind and above it,
// grey sheets of rain hang under it.

const float FRONT = 0.75;
const mat2 SPIN = mat2(0.80, 0.60, -0.60, 0.80);

float fold(float n) {
    n = n * 2.0 - 1.0;
    return sqrt(n * n + 0.035) - 0.03;
}

// One sheet of cloud seen from below. x = how thick it is here (0 and less = open), y = how much light it shows 0..1,
// z = its small puffs, about -0.3..0.3
vec3 sheet(vec2 w, vec2 sun, float t, float seed, float need) {
    float m = noise3(vec3(w * 0.9, seed + 3.0 + t * 0.02));
    float a = fold(noise3(vec3(SPIN * w * 2.0, seed + 11.0 + t * 0.03)));
    float b = fold(noise3(vec3(w * 4.3 + 3.0, seed + 23.0 + t * 0.045)));
    float c = noise3(vec3(SPIN * w * 9.1, seed + 31.0 + t * 0.06));
    float e = noise3(vec3(w * 19.7, seed + 47.0 + t * 0.08));
    float small = b * 0.40 + c * 0.34 + e * 0.26;
    float n = m * 0.58 + a * 0.20 + small * 0.28;
    vec2 q = w + sun * 0.20;
    float n2 = noise3(vec3(q * 0.9, seed + 3.0 + t * 0.02)) * 0.58 + fold(noise3(vec3(SPIN * q * 2.0, seed + 11.0 + t * 0.03))) * 0.20;
    float thick = n - need;
    return vec3(thick, exp(-max(thick, 0.0) * 5.5) * 0.72 + (m * 0.58 + a * 0.20 - n2) * 2.2, small - 0.47);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec2 ahead = vec2(cos(FRONT), sin(FRONT));
    float side = max(length(d.xz), 0.05);
    vec2 ring = d.xz / side;
    float el = d.y / side;
    float up = max(d.y, 0.0);
    float front = 0.5 + 0.5 * dot(ring, ahead);
    vec3 silver = Primary.rgb;
    vec3 black = Secondary.rgb * vec3(0.62, 0.64, 0.68);
    vec3 col = mix(vec3(0.20, 0.235, 0.29), silver * 0.80, exp(-up * 3.0) * (0.35 + 0.65 * front));
    if (d.y > -0.07) {
        vec3 sum = vec3(0.0);
        float open = 1.0;

        // the line of storm: long shelves lying across the view, the lowest first, each one reaching farther toward you above it
        vec2 flat1 = d.xz / (up + 0.012);
        float over0 = dot(flat1, vec2(-ahead.y, ahead.x));
        float to0 = dot(flat1, ahead);
        for (int i = 0; i < 3; i++) {
            float k = float(i);
            float high = i == 0 ? 0.36 : (i == 1 ? 0.60 : 1.0);
            float to = to0 * high;
            float over = over0 * high;
            float near = (i == 0 ? 1.10 : (i == 1 ? 0.92 : 0.86)) + 0.050 * over * over;
            float far = i == 0 ? 3.6 : (i == 1 ? 5.2 : 7.0);
            if (to < near - 0.45 || to > far + 0.5) continue;
            vec2 p = vec2(over + t * (0.020 - 0.004 * k), to - t * 0.004);
            float big = noise3(vec3(p.x * 0.8, p.y * 1.1, k * 7.0 + t * 0.012));
            float band = noise3(vec3(p.x * 0.55 + big * 1.2, p.y * 3.4 + big * 2.2, k * 11.0 + 3.0 + t * 0.015));
            float b = fold(noise3(vec3(p * vec2(2.6, 4.2), k * 5.0 + t * 0.03)));
            float c = noise3(vec3(SPIN * p * 9.0, k * 5.0 + 3.0 + t * 0.05));
            float e = noise3(vec3(p * 21.0, k * 5.0 + 9.0));
            float g = noise3(vec3(SPIN * p * 44.0, k * 5.0 + 2.0));
            float small = b * 0.50 + c * 0.29 + e * 0.14 + g * 0.07 - 0.46;
            float edge = to - near + (big - 0.5) * 0.55 + small * 0.34;
            float a = smoothstep(0.0, 0.060 + 0.03 * k, edge) * smoothstep(far, far * 0.62, to) * smoothstep(0.62, 0.80, front);
            if (a <= 0.0) continue;
            float rim = exp(-max(edge, 0.0) * (7.0 - k)) * step(to, near + 1.4);
            float l = 0.06 + 0.72 * rim + (band - 0.5) * 0.52 + (big - 0.5) * 0.20;
            l = 0.5 * (l + sqrt(l * l + 0.02));
            l = l * (1.0 + small * 1.7) + small * 0.12;
            vec3 body = mix(black, silver * vec3(0.90, 0.96, 1.04) * 0.74, sat(l) * (0.45 + 0.55 * sat(l)));
            body = mix(body, vec3(0.24, 0.275, 0.335), smoothstep(0.24, 0.05, up) * 0.35);
            sum += open * a * body;
            open *= 1.0 - a;
            if (open < 0.03) break;
        }

        // the silver ceiling behind it
        if (open > 0.01) {
            float shine = front * front * smoothstep(0.95, 0.35, up);
            vec2 p = d.xz / (up + 0.26) * 1.45 - ahead * t * 0.024;
            p += (vec2(noise3(vec3(p * 0.8, t * 0.02)), noise3(vec3(p * 0.8 + 40.0, 9.0 + t * 0.02))) - 0.5) * 0.36;
            vec3 deck = vec3(0.0);
            float left = 1.0;
            for (int i = 0; i < 3; i++) {
                float k = float(i);
                vec3 s = sheet(p * (0.80 + 0.30 * k) + ahead * t * 0.008 * k, ahead, t, 60.0 + k * 17.0, i == 2 ? 0.24 : 0.58 - 0.09 * k + 0.05 * shine);
                float a = i == 2 ? 1.0 : smoothstep(0.0, 0.055 + 0.03 * k, s.x);
                if (a <= 0.0) continue;
                float l = s.y * (0.62 + 0.60 * shine) + 0.10 * k + (i == 2 ? 0.26 : 0.10) * shine;
                s.z *= 0.35 + 0.65 * smoothstep(0.0, 0.30, up);
                l = 0.5 * (l + sqrt(l * l + 0.03));
                l = l * (1.0 + s.z * 1.55) + s.z * 0.12;
                l = l > 0.75 ? 0.75 + (l - 0.75) / (1.0 + 1.5 * (l - 0.75)) : max(l, 0.0);
                vec3 c = mix(vec3(0.052, 0.062, 0.082), silver * vec3(0.93, 0.97, 1.03) * (0.72 + 0.14 * k), l);
                c = mix(c, col, smoothstep(0.36, 0.03, up) * (0.34 + 0.18 * k));
                deck += left * a * c;
                left *= 1.0 - a;
                if (left < 0.03) break;
            }
            sum += open * deck;
        }

        // sheets of rain below the line
        if (el < 0.24) {
            float lean = el * 0.50;
            vec2 r = ring + vec2(-ring.y, ring.x) * lean;
            float under = smoothstep(0.20, 0.07, el) * smoothstep(0.25, 0.60, front);
            float wide = noise3(vec3(r * 1.9 + 3.0, 4.0 + t * 0.03));
            float strand = noise3(vec3(r * 15.0, el * 1.5 + t * 0.25)) * 0.55 + noise3(vec3(r * 47.0, el * 2.0 + t * 0.8)) * 0.45;
            vec3 light = mix(vec3(0.26, 0.30, 0.36), silver * 0.70, front * front * 0.75);
            vec3 rain = mix(light, vec3(0.135, 0.155, 0.19), sat(0.35 + 0.6 * smoothstep(0.25, 0.75, wide) + (strand - 0.5) * 0.55));
            sum = mix(sum, rain, under * 0.94);
        }
        col = mix(col, sum, Clock.y);
        col = mix(col, Horizon.rgb, smoothstep(0.07, 0.0, d.y) * 0.9);
    }
    finish(col, d);
}
