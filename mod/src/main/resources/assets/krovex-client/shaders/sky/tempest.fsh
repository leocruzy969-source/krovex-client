#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Tempest: a slowly turning supercell stands on one side. Its dark plates hang one under the other, the lowest is the wall
// cloud; pale green light shines through under it, rain falls beside it. Its calm grey anvil covers the rest of the sky.

const float FRONT = 0.75;
const mat2 SPIN = mat2(0.80, 0.60, -0.60, 0.80);

float fold(float n) {
    n = n * 2.0 - 1.0;
    return sqrt(n * n + 0.035) - 0.03;
}

// a broken line: how far it is off to the side at the length s
float crack(float s, float seed) {
    float sum = 0.0;
    float size = 1.0;
    for (int i = 0; i < 4; i++) {
        float k = floor(s);
        sum += (mix(hash2(vec2(k, seed)), hash2(vec2(k + 1.0, seed)), s - k) - 0.5) * size;
        s = s * 2.3 + 5.0;
        size *= 0.46;
    }
    return sum;
}

// lightning inside the storm: xy = where, z = how bright
vec3 spark(float seed, float period) {
    float s = Clock.x / period + seed * 0.618;
    float slot = floor(s);
    float age = (s - slot) * period;
    float wave = smoothstep(0.0, 0.25, age) * exp(-age * 1.5) + 0.7 * smoothstep(0.8, 1.1, age) * exp(-max(age - 0.9, 0.0) * 1.4);
    return vec3((hash1(slot * 2.3 + seed * 5.0) - 0.5) * 1.1, 0.16 + 0.50 * hash1(slot * 3.1 + seed * 7.0), wave * Clock.z * step(0.2, hash1(slot * 1.7 + seed * 11.0)));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec2 ahead = vec2(cos(FRONT), sin(FRONT));
    vec2 across = vec2(-ahead.y, ahead.x);
    float side = max(length(d.xz), 0.05);
    vec2 ring = d.xz / side;
    float el = d.y / side;
    float front = 0.5 + 0.5 * dot(ring, ahead);
    float up = max(d.y, 0.0);
    vec3 pale = mix(vec3(0.36, 0.41, 0.42), vec3(0.66, 0.78, 0.68), smoothstep(0.45, 1.0, front));
    pale = mix(pale, Primary.rgb, 0.12) * (1.0 + 0.16 * smoothstep(0.8, 1.0, front));
    vec3 deep = Secondary.rgb * vec3(0.55, 0.72, 0.80);
    vec3 col = mix(pale * 0.35, pale, exp(-up * 4.0));
    if (d.y > -0.07) {
        float x = atan(dot(d.xz, across), dot(d.xz, ahead));
        vec3 f1 = spark(1.0, 6.1);
        vec3 f2 = spark(2.0, 4.3);
        vec2 at = vec2(x, el);
        float glow = f1.z * exp(-dot(at - f1.xy, at - f1.xy) * 8.0) + f2.z * 0.8 * exp(-dot(at - f2.xy, at - f2.xy) * 13.0);
        vec3 blue = vec3(0.62, 0.78, 1.0);

        // the plates of the storm, the lowest first: each one is a wide curved shelf, its smooth bands run round the storm
        vec3 sum = vec3(0.0);
        float open = 1.0;
        vec2 flat1 = d.xz / (up + 0.012);
        float over0 = dot(flat1, across);
        float to0 = dot(flat1, ahead);
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float high = i == 0 ? 0.50 : (i == 1 ? 0.65 : (i == 2 ? 0.86 : 1.16));
            float wide = i == 0 ? 0.72 : (i == 1 ? 1.45 : (i == 2 ? 1.95 : 2.45));
            float squash = i == 0 ? 0.80 : 0.42;
            vec2 q = vec2(over0 * high, to0 * high - 3.0);
            vec2 round1 = vec2((q.x + (i == 0 ? 0.35 : 0.0)) * squash, q.y);
            float rho = length(round1);
            if (rho > wide + 0.45) continue;
            float along = atan(round1.x, 3.2 - round1.y) * 5.0 + t * (0.020 - 0.003 * k);
            float depth = wide - rho;
            float big = noise3(vec3(along * 1.5, depth * 0.9, k * 7.0 + t * 0.012));
            float band = noise3(vec3(along * 0.9 + big, depth * 5.5 + big * 1.6, k * 11.0 + 3.0));
            float fine = noise3(vec3(along * 1.7, depth * 15.0 + big * 3.0, k * 5.0 + 31.0));
            band = mix(0.5, band, smoothstep(0.15, 0.95, rho));
            fine = mix(0.5, fine, smoothstep(0.25, 1.10, rho));
            vec2 w = vec2(along * 1.6, depth * 1.5);
            float b = fold(noise3(vec3(w * 2.6, k * 5.0 + t * 0.02)));
            float c = noise3(vec3(SPIN * w * 7.0, k * 5.0 + 3.0 + t * 0.03));
            float e = noise3(vec3(w * 18.0, k * 5.0 + 9.0));
            float small = b * 0.50 + c * 0.32 + e * 0.18 - 0.47;
            float edge = depth + (big - 0.5) * 0.42 + small * (0.14 + 0.05 * k);
            float a = smoothstep(0.0, i == 3 ? 0.55 : 0.05 + 0.03 * k, edge);
            if (a <= 0.0) continue;
            float rim = exp(-max(edge, 0.0) * (i == 3 ? 2.2 : 5.0)) * smoothstep(0.4, -0.2, q.y);
            float l = (i == 0 ? 0.0 : 0.08) + 0.70 * rim * (i == 3 ? 0.5 : (i == 0 ? 0.25 : 1.0)) + (band - 0.5) * 0.50 + (fine - 0.5) * 0.22 + (i == 0 ? 0.0 : 0.20) * exp(-el * 7.0);
            l = 0.5 * (l + sqrt(l * l + 0.025));
            l = l * (1.0 + small * 1.9) + small * 0.14;
            vec3 body = mix(deep, mix(vec3(0.38, 0.47, 0.47), pale, 0.38), sat(l));
            body += blue * glow * (0.10 + 0.9 * sat(l));
            float gone = smoothstep(0.02, 0.10, up);
            body = mix(body, col * 0.8, smoothstep(0.26, 0.05, el) * (i == 0 ? 0.20 : 0.40));
            sum += open * a * gone * body;
            open *= 1.0 - a * gone;
            if (open < 0.02) break;
        }
        if (open > 0.01) {
            // the anvil: soft and calm
            vec2 p = d.xz / (up + 0.28) * 1.25 + ahead * t * 0.012;
            p += (vec2(noise3(vec3(p * 0.8, t * 0.015)), noise3(vec3(p * 0.8 + 40.0, 9.0 + t * 0.015))) - 0.5) * 0.4;
            float m = noise3(vec3(p * 0.9, 60.0 + t * 0.015));
            float a = fold(noise3(vec3(SPIN * p * 2.1, 71.0 + t * 0.02)));
            float b = fold(noise3(vec3(p * 4.6, 83.0 + t * 0.03)));
            float c = noise3(vec3(SPIN * p * 10.0, 91.0 + t * 0.04));
            vec2 q = p - ahead * 0.2;
            float m2 = noise3(vec3(q * 0.9, 60.0 + t * 0.015));
            float e = noise3(vec3(p * 21.0, 97.0 + t * 0.05));
            float l = 0.40 + (m2 - m) * 1.8 + (0.5 - m) * 0.5 + (a - 0.45) * 0.34 + (b - 0.45) * 0.30 + (c - 0.5) * 0.24 + (e - 0.5) * 0.14;
            vec3 veil = mix(vec3(0.085, 0.105, 0.12), vec3(0.42, 0.485, 0.48), sat(l));
            veil += blue * glow * 0.25;
            veil = mix(veil, col, smoothstep(0.42, 0.04, up) * 0.82);
            sum += open * veil;
        }

        // rain falling beside the base
        if (front > 0.45 && el < 0.40) {
            float lean = x - el * 0.30;
            float curtain = exp(-pow((lean + 0.62) / 0.24, 2.0)) + 0.55 * exp(-pow((lean - 0.66) / 0.13, 2.0));
            float strand = noise3(vec3(lean * 24.0, el * 1.2 + t * 0.4, 3.0)) * 0.55 + noise3(vec3(lean * 66.0, el * 2.0 + t * 0.9, 9.0)) * 0.45;
            sum = mix(sum, vec3(0.19, 0.225, 0.235), sat(curtain * (0.60 + 0.55 * strand)) * smoothstep(0.36, 0.12, el) * 0.88);
        }
        // a thin bolt out of the wall cloud now and then
        if (f1.z > 0.02 && el < 0.13 && abs(x) < 0.6) {
            float slot = floor(t / 6.1 + 0.618);
            float run = 1.0 - el / 0.13;
            float off = abs(x - (hash1(slot * 7.7) - 0.5) * 0.5 - crack(run * 3.0, slot) * 0.06);
            float line = exp(-off * 1300.0) + exp(-off * 260.0) * 0.18 + exp(-off * 40.0) * 0.06;
            sum += vec3(0.80, 0.90, 1.0) * line * min(f1.z * 1.5, 1.0) * step(0.35, hash1(slot * 3.3)) * smoothstep(0.0, 0.2, run) * smoothstep(0.0, 0.03, el);
        }
        col = mix(col, sum, Clock.y);
        col = mix(col, Horizon.rgb, smoothstep(0.085, 0.0, d.y) * 0.9);
    }
    finish(col, d);
}
