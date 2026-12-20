#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Blood Moon: an enormous eclipsed moon hangs low behind torn black clouds, black jagged peaks stand all around, bats are out.

const vec3 MOON = vec3(0.7431, 0.4350, 0.5085);
const float SIZE = 0.275;

// Cauliflower noise: round bumps with sharp creases between them, bumps on bumps. 0..1
float billow(vec3 p, int octaves) {
    float sum = 0.0;
    float amp = 0.5;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(p) * 2.0 - 1.0;
        sum += amp * sqrt(n * n + 0.004);
        total += amp;
        p = TURN * p * 2.13 + 5.3;
        amp *= 0.52;
    }
    return sum / total;
}

// One size of craters on the ball n, lit from the side "sun". x = light and shade, y = bright dust around fresh ones
vec2 craters(vec3 n, vec3 sun, float scale, float amount) {
    vec3 p = n * scale;
    vec3 cell = floor(p);
    vec3 rnd = hash33(cell + scale);
    if (rnd.x > amount) return vec2(0.0);
    vec3 mid = normalize(cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.35);
    vec3 off = (n - mid) * scale;
    float size = 0.16 + 0.22 * rnd.y;
    float r = length(off) / size;
    if (r > 1.9) return vec2(0.0);
    float side = dot(off, sun) / (size * max(r, 0.05));
    float bowl = smoothstep(0.0, 0.75, r) * (1.0 - smoothstep(0.80, 1.0, r));
    float wall = smoothstep(0.85, 1.02, r) * (1.0 - smoothstep(1.05, 1.5, r));
    return vec2(side * (wall * 0.7 - bowl), (wall * 0.6 + (1.0 - smoothstep(0.4, 0.9, r)) * 0.2) * rnd.z);
}

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 sheet(vec3 d, vec3 c, float az) {
    vec3 e = vec3(-sin(az), 0.0, cos(az));
    return vec2(dot(d, e), dot(d, cross(e, c))) / max(dot(d, c), 0.05);
}

// a bat against the sky: 1 inside. p in half wing spans
float bat(vec2 p, float flap, float soft) {
    float x = abs(p.x);
    if (x > 1.1 || abs(p.y) > 1.0) return 0.0;
    float top = flap * x * (1.25 - 0.55 * x) + 0.10 * sin(min(x, 1.0) * 3.14);
    float deep = 0.34 * (1.0 - x) + 0.10 * abs(sin(x * 8.6)) * (1.0 - x * 0.6);
    float wing = smoothstep(-soft, soft, top - p.y) * smoothstep(-soft, soft, p.y - top + deep) * (1.0 - smoothstep(1.0 - soft, 1.0 + soft, x));
    float body = 1.0 - smoothstep(0.8, 1.2, length(p * vec2(9.5, 3.8)));
    return max(wing, body);
}

// height of a chain of peaks in the direction d
float peaks(vec3 d, float freq, float seed) {
    vec3 p = vec3(d.x, 0.0, d.z) / max(length(d.xz), 0.2) * freq + seed;
    float a = 1.0 - abs(noise3(p) * 2.0 - 1.0);
    float b = 1.0 - abs(noise3(p * 2.3 + 11.0) * 2.0 - 1.0);
    float c = 1.0 - abs(noise3(p * 5.1 + 23.0) * 2.0 - 1.0);
    float e = noise3(p * 12.0 + 31.0);
    float f = noise3(p * 27.0 + 47.0);
    return a * a * a * 0.62 + b * b * 0.30 + c * 0.13 * a + e * 0.06 + f * 0.03;
}

// torn strips of cloud in front of the red light. rgb = colour, a = cover
vec4 torn(vec3 d, float freq, float low, float high, float gap, float seed, float t, float near) {
    if (d.y > high + 0.25) return vec4(0.0);
    vec3 p = vec3(d.x, d.y * 2.6, d.z) * freq + seed + vec3(t * 0.010, 0.0, -t * 0.007) * freq;
    float s1 = noise3(p * 1.1) - 0.5;
    float s2 = noise3(p * 1.1 + 31.0) - 0.5;
    vec3 w = vec3(s1, s2, s2 - s1);
    float big = noise3(p * 0.45 + 3.0) * 0.6 + noise3(p * 1.05 + 9.0) * 0.4;
    float hold = smoothstep(low - 0.14, low + 0.05, d.y) * smoothstep(high + 0.22, high - 0.12, d.y);
    float room = big - gap - (1.0 - hold) * 0.35;
    if (room < -0.20) return vec4(0.0);
    vec3 q = p * 1.9 + w * vec3(1.3, 0.6, 1.3);
    float k = billow(q, 5);
    float dens = room * 1.5 + k * 0.62;
    float cover = smoothstep(0.20, 0.31, dens);
    if (cover <= 0.0) return vec4(0.0);
    vec3 to = normalize(MOON - d * dot(MOON, d) + vec3(0.0, 0.05, 0.0));
    float face = sat(0.36 + (k - billow(q + to * 0.14, 3)) * 3.0 + (k - billow(q + to * 0.45, 1)) * 1.1);
    float thin = 1.0 - smoothstep(0.20, 0.50, dens);
    vec3 body = mix(vec3(0.020, 0.003, 0.006), Secondary.rgb * 0.62, face * (0.56 + 0.46 * near));
    body += mix(Primary.rgb, vec3(1.0, 0.46, 0.22), 0.4) * thin * thin * (0.40 + 0.85 * near * near) * (0.4 + 0.8 * face);
    return vec4(body, cover);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.35;
    vec3 col = gradient(d.y * 1.15, Horizon.rgb, vec3(0.105, 0.016, 0.026), vec3(0.026, 0.005, 0.011));
    if (d.y > -0.07 && power > 0.0) {
        vec3 sky = col;
        float far = length(d - MOON);
        float out2 = max(far - SIZE, 0.0);
        float near = exp(-out2 * 2.0);
        sky += Secondary.rgb * exp(-out2 * 2.3) * 0.62 + Primary.rgb * exp(-out2 * 8.0) * 0.26 * (0.92 + 0.08 * sin(t * 0.5));

        // dim stars
        vec2 s1 = stars(d, 150.0, 0.10, 0.3);
        vec2 s2 = stars(d.zxy, 62.0, 0.08, 0.4);
        sky += (s1.x * 0.35 + s2.x * 0.75) * vec3(1.0, 0.62, 0.52) * smoothstep(0.12, 0.4, d.y) * step(SIZE, far) * (1.0 - near);

        if (far < SIZE * 1.03) {
            vec3 e = normalize(vec3(-MOON.z, 0.0, MOON.x));
            vec2 q = vec2(dot(d, e), dot(d, cross(e, MOON))) / SIZE;
            float r2 = dot(q, q);
            vec3 n = vec3(q, sqrt(max(1.0 - r2, 0.0)));
            vec3 sun = normalize(vec3(-0.62, 0.58, 0.52));
            float seas = fbm(n * 1.6 + vec3(13.1, 2.2, 5.4), 4);
            float rough = fbm(n * 8.0 + 30.0, 4);
            float grain = fbm(n * 30.0 + 60.0, 2);
            float tone = mix(0.92, 0.40, smoothstep(0.44, 0.60, seas + (rough - 0.5) * 0.16));
            vec2 c = craters(n, sun, 2.6, 0.55) + craters(n.yzx, sun.yzx, 4.6, 0.60) * 0.9 + craters(n.zxy, sun.zxy, 8.5, 0.65) * 0.75 + craters(n, sun, 16.0, 0.65) * 0.55;
            tone += c.x * 0.30 + c.y * 0.20 + (rough - 0.5) * 0.34 + (grain - 0.5) * 0.16;
            // the shadow of the world leaves one side brighter
            float shade = 0.44 + 0.80 * smoothstep(-0.75, 0.95, dot(q, normalize(vec2(-0.60, 0.80))));
            tone = max(tone, 0.02) * shade;
            vec3 dark = Secondary.rgb * 0.42;
            vec3 red = Primary.rgb * vec3(0.92, 0.72, 0.72);
            vec3 face = mix(dark, red, sat(tone * 1.12));
            face = mix(face, vec3(1.0, 0.66, 0.44), smoothstep(0.80, 1.35, tone) * 0.70);
            face *= 0.72 + 0.28 * n.z;
            sky = mix(sky, face, 1.0 - smoothstep(0.985, 1.005, sqrt(r2)));
        }

        // high red strata over the whole sky, lit from the moon
        vec2 f = d.xz / (max(d.y, 0.0) + 0.42);
        vec3 p = vec3(f.x * 1.5 + t * 0.010, t * 0.006, f.y * 1.5 - t * 0.006);
        float wob = noise3(p * 1.2 + 5.0);
        p += vec3(wob, 0.0, noise3(p * 1.2 + 25.0)) * 0.9;
        float v = fbm(p * vec3(1.0, 1.0, 2.1), 5);
        vec2 to2 = MOON.xz / (MOON.y + 0.42) - f;
        to2 = to2 / max(length(to2), 0.1) * 0.16;
        float v2 = fbm((p + vec3(to2.x, 0.0, to2.y)) * vec3(1.0, 1.0, 2.1), 3);
        float veil = smoothstep(0.40, 0.70, v) * smoothstep(0.08, 0.30, d.y) * smoothstep(SIZE * 0.95, SIZE * 1.5, far);
        vec3 vc = mix(vec3(0.055, 0.008, 0.014), Secondary.rgb * 0.85, sat(0.42 + (v - v2) * 3.4) * (0.55 + 0.65 * near));
        sky = mix(sky, vc, veil * 0.82);

        // bats: one flight crosses the moon, others pass the other sides
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float s = fract(t / (17.0 + k * 1.5) + k * 0.37 + 0.40);
            float way = mod(k, 2.0) < 0.5 ? 1.0 : -1.0;
            float az = 0.75 + k * 1.5708 + way * (s - 0.5) * 1.9;
            float el = 0.50 + 0.10 * sin(s * 6.28 + k * 2.0) * step(0.5, k) + 0.5 * (s - 0.5) * (s - 0.5);
            vec3 c = aim(az, el);
            if (dot(d, c) < 0.955) continue;
            float show = smoothstep(0.0, 0.10, s) * (1.0 - smoothstep(0.90, 1.0, s));
            vec2 q = sheet(d, c, az);
            for (int j = 0; j < 7; j++) {
                float n = float(j) + k * 7.0;
                vec2 at = vec2(hash1(n + 2.0) - 0.5, hash1(n + 40.0) - 0.5) * vec2(0.38, 0.22);
                at += 0.016 * vec2(sin(t * 1.1 + n * 2.0), sin(t * 1.7 + n * 3.0));
                float size = 0.021 + 0.017 * hash1(n + 80.0);
                vec2 b = (q - at) / size;
                if (dot(b, b) > 2.0) continue;
                float tip = 0.18 * sin(t * 0.9 + n);
                b = vec2(b.x + b.y * tip, b.y - b.x * tip);
                float flap = 0.10 + 0.55 * sin(t * (8.0 + 2.0 * hash1(n)) + n * 2.4);
                float a = bat(b, flap, 0.0011 / size) * show * 0.94;
                sky = mix(sky, vec3(0.040, 0.004, 0.008), a);
            }
        }

        // torn clouds, the near ones cross the face of the moon
        vec4 b = torn(d, 2.6, 0.14, 0.42, 0.47, 17.0, t, near);
        sky = mix(sky, b.rgb, b.a * 0.97);
        b = torn(d, 4.6, 0.10, 0.24, 0.40, 41.0, t * 1.5, near);
        sky = mix(sky, b.rgb, b.a * 0.97);

        // mist behind and between the peaks
        float low = max(d.y, 0.0);
        if (d.y < 0.45) {
            vec3 g = vec3(d.x * 3.0, d.y * 8.0, d.z * 3.0);
            float mist = fbm(g + vec3(t * 0.05, -t * 0.015, -t * 0.04), 3);
            float glow = exp(-length(vec2(1.0 - dot(normalize(d.xz + 0.0001), normalize(MOON.xz)), 0.0)) * 2.4);
            float h1 = 0.030 + 0.190 * peaks(d, 3.4, 5.0);
            float h2 = 0.016 + 0.150 * peaks(d, 5.2, 57.0);
            float a1 = smoothstep(-0.0012, 0.0012, h1 - d.y);
            float a2 = smoothstep(-0.0012, 0.0012, h2 - d.y);
            sky += mix(Secondary.rgb, Primary.rgb, 0.25) * exp(-low * 11.0) * (0.24 + 0.35 * glow) * (0.5 + mist) * (1.0 - a1);
            float melt = smoothstep(0.048, -0.006, d.y);
            vec3 c1 = mix(vec3(0.098, 0.014, 0.020), vec3(0.210, 0.026, 0.028), glow) * (0.80 + 0.40 * mist);
            c1 = mix(c1, Horizon.rgb, melt);
            sky = mix(sky, c1, a1);
            vec3 c2 = mix(vec3(0.014, 0.002, 0.005), Horizon.rgb, melt * melt);
            sky = mix(sky, c2, a2);
        }

        // embers rise
        vec3 m = d * 13.0;
        m.y -= t * 0.26;
        m.x += 0.35 * sin(t * 0.5 + d.y * 6.0);
        vec3 cell = floor(m);
        vec3 rnd = hash33(mod(cell, 1024.0));
        if (rnd.x < 0.07) {
            float r = length(m - cell - 0.35 - 0.3 * rnd);
            float glow = 0.55 + 0.45 * sin(t * (1.5 + rnd.y) + rnd.z * 20.0);
            sky += glow * (exp(-r * r * 520.0) * vec3(1.0, 0.66, 0.36) + exp(-r * 15.0) * (1.0 - smoothstep(0.2, 0.34, r)) * 0.22 * Primary.rgb) * (1.0 - smoothstep(0.28, 0.66, d.y)) * smoothstep(0.0, 0.08, d.y);
        }
        col = mix(col, sky, power);
    }
    finish(col, d);
}
