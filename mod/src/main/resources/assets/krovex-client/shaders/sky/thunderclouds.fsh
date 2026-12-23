#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Storm: heavy layers of thundercloud, the nearest one dark and torn, pouches hanging from the one above it. Rain falls far off,
// lightning lights the cloud from inside and now and then a thin forked bolt goes down to the horizon.

const vec2 FRONT = vec2(0.80, 0.60);
const mat2 SPIN = mat2(0.80, 0.60, -0.60, 0.80);

float fold(float n) {
    n = n * 2.0 - 1.0;
    return sqrt(n * n + 0.02) - 0.03;
}

// One sheet of cloud seen from below. x = how thick it is here (0 and less = open), y = how much light it shows 0..1,
// z = its small puffs, about -0.3..0.3
vec3 sheet(vec2 w, float t, float seed, float need) {
    float m = noise3(vec3(w * 0.9, seed + 3.0 + t * 0.02));
    float a = fold(noise3(vec3(SPIN * w * 2.0, seed + 11.0 + t * 0.03)));
    float b = fold(noise3(vec3(w * 4.3 + 3.0, seed + 23.0 + t * 0.045)));
    float c = fold(noise3(vec3(SPIN * w * 9.1, seed + 31.0 + t * 0.06)));
    float e = noise3(vec3(w * 19.7, seed + 47.0 + t * 0.08));
    float small = b * 0.40 + c * 0.33 + e * 0.27;
    float n = m * 0.58 + a * 0.20 + small * 0.30;
    vec2 q = w + FRONT * 0.20;
    float n2 = noise3(vec3(q * 0.9, seed + 3.0 + t * 0.02)) * 0.58 + fold(noise3(vec3(SPIN * q * 2.0, seed + 11.0 + t * 0.03))) * 0.20;
    float thick = n - need;
    float through = exp(-max(thick, 0.0) * 5.5);
    return vec3(thick, through * 0.66 + (m * 0.58 + a * 0.20 - n2) * 2.1 + 0.06, small - 0.42);
}

// one lightning cell: direction in xyz, strength in w
vec4 flash(float seed, float period) {
    float s = Clock.x / period + seed * 0.618;
    float slot = floor(s);
    float age = (s - slot) * period;
    float go = step(0.25, hash1(slot * 1.7 + seed * 11.0));
    float az = TAU * hash1(slot * 2.3 + seed * 5.0);
    float el = 0.16 + 0.40 * hash1(slot * 3.1 + seed * 7.0);
    float wave = smoothstep(0.0, 0.18, age) * exp(-age * 2.2) + 0.6 * smoothstep(0.6, 0.85, age) * exp(-max(age - 0.7, 0.0) * 2.0);
    return vec4(normalize(vec3(cos(az), el, sin(az))), wave * go * Clock.z);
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

// a forked bolt from the cloud to the horizon, at the direction of a flash
float bolt(vec3 d, vec4 f, float seed) {
    if (f.w < 0.02) return 0.0;
    vec2 to = normalize(f.xz);
    float x = dot(d.xz, vec2(-to.y, to.x));
    if (abs(x) > 0.30 || dot(d.xz, to) < 0.4) return 0.0;
    float top = 0.34;
    float run = (top - d.y) / top;
    if (run < 0.0 || run > 1.1) return 0.0;
    float path = crack(run * 4.0, seed) * 0.085 + (hash1(seed + 4.0) - 0.5) * 0.10 * run;
    float off = abs(x - path);
    float sum = exp(-off * 1500.0) * 1.1 + exp(-off * 300.0) * 0.20 + exp(-off * 45.0) * 0.07;
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float from = 0.12 + 0.18 * k + 0.12 * hash1(seed + k * 3.1);
        float len = (run - from) / (0.20 + 0.22 * hash1(seed + k * 5.7));
        if (len < 0.0 || len > 1.0) continue;
        float way = hash1(seed + k * 7.3) > 0.5 ? 1.0 : -1.0;
        float start = crack(from * 4.0, seed) * 0.085 + (hash1(seed + 4.0) - 0.5) * 0.10 * from;
        float side = start + way * len * (0.050 + 0.055 * hash1(seed + k)) + (crack(len * 3.0, seed + k * 9.0 + 2.0) - crack(0.0, seed + k * 9.0 + 2.0)) * 0.030;
        float o = abs(x - side);
        sum += (exp(-o * 2200.0) * 0.65 + exp(-o * 300.0) * 0.07) * (1.0 - len * len);
    }
    return sum * smoothstep(0.0, 0.10, run) * smoothstep(0.0, 0.03, d.y);
}

void main() {
    vec3 d = normalize(skyPos);
    vec3 lit = Primary.rgb * vec3(0.90, 0.96, 1.04);
    vec3 dark = Secondary.rgb;
    float t = Clock.x;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.13, 0.16, 0.235), vec3(0.06, 0.075, 0.12));
    if (d.y > -0.07) {
        float side = max(length(d.xz), 0.05);
        vec2 ring = d.xz / side;
        float up = max(d.y, 0.0);
        float seed = floor(t / 5.3 + 0.618);
        vec4 f1 = flash(1.0, 5.3);
        vec4 f2 = flash(2.0, 7.9);
        float glow = f1.w * exp(-9.0 * (1.0 - dot(d, f1.xyz))) + f2.w * exp(-15.0 * (1.0 - dot(d, f2.xyz)));
        float open1 = 0.5 + 0.5 * dot(ring, FRONT);

        // behind it all: a pale lit cloud ceiling, brightest low down on one side
        vec3 pale = mix(vec3(0.30, 0.36, 0.48), lit, 0.25 + 0.45 * open1);
        vec3 back = mix(vec3(0.15, 0.185, 0.27), pale, exp(-up * 4.5));
        vec2 dir = d.xz / (up + 0.30) * 1.45;
        float reach = 4.0 * (0.17 - up) + (noise3(vec3(ring * 2.3, 8.0 + t * 0.012)) - 0.5) * 1.4;
        dir += (vec2(noise3(vec3(dir * 0.8, t * 0.02)), noise3(vec3(dir * 0.8 + 40.0, 9.0 + t * 0.02))) - 0.5) * 0.36;
        // big heavy masses and lighter fields between them
        float heavy = smoothstep(0.30, 0.72, noise3(vec3(dir * 0.55 + t * 0.006, 50.0 + t * 0.010)));
        vec3 sum = vec3(0.0);
        float open = 1.0;
        for (int i = 0; i < 3; i++) {
            float k = float(i);
            vec2 p = dir * (0.85 + 0.38 * k) + vec2(t * 0.022, t * 0.013) * (1.0 - 0.2 * k);
            // the storm ends some way off: pale sky shows below its edge
            float need = i == 2 ? 0.27 : 0.62 - 0.17 * k - 0.16 * heavy + 0.34 * smoothstep(0.0, 0.8, reach - 0.25 * k);
            vec3 s = sheet(p, t, k * 13.0, need);
            float a = i == 2 ? 1.0 : smoothstep(0.0, 0.07 + 0.03 * k, s.x);
            if (a <= 0.0) continue;
            float l = s.y + 0.05 * k + 0.12 - (i == 2 ? 0.16 : 0.26) * heavy;
            l = 0.5 * (l + sqrt(l * l + 0.04));
            s.z *= smoothstep(-0.02, 0.22, up);
            l = l * (1.0 + s.z * (i == 1 ? 1.9 : 1.5)) + s.z * 0.26;
            l = l > 0.5 ? 0.5 + (l - 0.5) / (1.0 + 2.6 * (l - 0.5)) : max(l, 0.0);
            vec3 c = i == 2 ? mix(back * 0.42, mix(back, lit, 0.35), l) : mix(dark * 0.75, lit * (0.66 + 0.12 * k), l * (0.40 + 0.60 * l));
            c += lit * glow * (0.12 + 0.95 * l / (0.65 + l)) * (i == 2 ? 0.55 : 0.60 + 0.20 * k);
            // the farther, the more air in front of it
            c = mix(c, back, smoothstep(0.26, 0.02, up) * (0.45 + 0.15 * k));
            sum += open * a * c;
            open *= 1.0 - a;
            if (open < 0.06) break;
        }
        vec3 all = sum / max(1.0 - (open < 0.06 ? open : 0.0), 0.5);

        // rain far off
        if (up < 0.34) {
            float lean = up * 0.35;
            float where = smoothstep(0.42, 0.72, noise3(vec3(ring * 1.7 + 3.0, 4.0 + t * 0.010)) + 0.10 * open1);
            float strand = noise3(vec3((ring + vec2(-ring.y, ring.x) * lean) * 13.0, up * 1.5 + t * 0.25)) * 0.6 + noise3(vec3((ring + vec2(-ring.y, ring.x) * lean) * 34.0, up * 2.0 + t * 0.6)) * 0.4;
            all = mix(all, mix(dark, Horizon.rgb, 0.62), where * (0.62 + 0.38 * smoothstep(0.25, 0.75, strand)) * smoothstep(0.30, 0.08, up) * 0.85);
        }
        all += vec3(0.80, 0.88, 1.0) * bolt(d, f1, seed) * min(f1.w * 1.7, 1.0) * step(0.40, hash1(seed * 3.3));
        col = mix(col, all, Clock.y);
        col = mix(col, Horizon.rgb, smoothstep(0.09, 0.0, d.y) * 0.85);
    }
    finish(col, d);
}
