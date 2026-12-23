#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Blood Moon: the eclipsed moon hangs huge over black ridges, thin torn clouds drift past its face, red mist lies between the hills.

const vec3 MOON = vec3(0.7431, 0.4350, 0.5085);
const float SIZE = 0.275;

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

// noise3 mixed by hand: the picture filter of a graphics card only knows 256 steps, which shows as stripes in very broad noise
float broad(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 at = ivec2(i.xy) + ivec2(37, 239) * int(mod(i.z, 256.0));
    vec2 a = texelFetch(NoiseSampler, at & 255, 0).rg;
    vec2 b = texelFetch(NoiseSampler, (at + ivec2(1, 0)) & 255, 0).rg;
    vec2 c = texelFetch(NoiseSampler, (at + ivec2(0, 1)) & 255, 0).rg;
    vec2 e = texelFetch(NoiseSampler, (at + ivec2(1, 1)) & 255, 0).rg;
    vec2 v = mix(mix(a, b, f.x), mix(c, e, f.x), f.y);
    return mix(v.x, v.y, f.z);
}

// long flat clouds seen from the side: r = direction on the ground, y = height
float bars(vec2 r, float y, float t, int octaves) {
    float bend = (noise3(vec3(r * 2.4, 27.0)) - 0.5) * 0.07;
    vec3 p = vec3(r * 1.5 + 9.0 + t * vec2(0.006, -0.004), (y + bend) * 17.0);
    float sum = noise3(p) * 0.56;
    float amp = 0.23;
    p = p * vec3(2.9, 2.9, 2.0) + 5.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(p) * 2.0 - 1.0;
        sum += amp * sqrt(n * n + 0.01);
        amp *= 0.56;
        p = p.yxz * vec3(2.2, 2.2, 1.85) + 3.0;
    }
    return sum;
}

// height of a mountain range in the direction r on the ground, about 0..1
float ridge(vec2 r, float freq, float seed) {
    vec3 p = vec3(r * freq, seed);
    float a = broad(p);
    float b = 1.0 - abs(broad(p * 2.1 + 11.0) * 2.0 - 1.0);
    float c = 1.0 - abs(noise3(p * 4.7 + 23.0) * 2.0 - 1.0);
    float e = 1.0 - abs(noise3(p * 10.3 + 31.0) * 2.0 - 1.0);
    float f = noise3(p * 23.0 + 47.0);
    return a * a * 0.55 + b * (0.15 + 0.35 * a) * 0.80 + c * 0.14 * a + e * 0.065 + f * 0.022;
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

// one dark plain of the moon: soft round patch at c with radius r
float plain(vec2 q, vec2 c, vec2 r) {
    vec2 o = (q - c) / r;
    return exp(-dot(o, o) * 1.05);
}

// a fresh crater: bright spot with a halo of dust
float fresh(vec2 q, vec2 c, float r) {
    float s = length(q - c) / r;
    return exp(-s * s * 5.0) * 0.6 + exp(-s * 1.7) * 0.35;
}

// the face of the full moon in the red light of an eclipse, q = -1..1 over the disc
vec3 moon(vec2 q, vec3 red, vec3 wine) {
    float r2 = dot(q, q);
    vec3 n = vec3(q, sqrt(max(1.0 - r2, 0.0)));
    float rough = fbm(n * 6.0 + 30.0, 5);
    float grain = fbm(n * 27.0 + 60.0, 2);
    vec2 w = q + (vec2(noise3(n * 3.1 + 4.0), noise3(n * 3.1 + 44.0)) - 0.5) * 0.17 + (vec2(noise3(n * 8.3 + 14.0), noise3(n * 8.3 + 54.0)) - 0.5) * 0.07;
    float sea = plain(w, vec2(-0.24, 0.52), vec2(0.33, 0.29));
    sea += plain(w, vec2(0.27, 0.46), vec2(0.20, 0.19)) * 0.95;
    sea += plain(w, vec2(0.46, 0.15), vec2(0.25, 0.20));
    sea += plain(w, vec2(0.795, 0.29), vec2(0.085, 0.125));
    sea += plain(w, vec2(0.72, -0.08), vec2(0.14, 0.21)) * 0.85;
    sea += plain(w, vec2(0.53, -0.26), vec2(0.11, 0.11)) * 0.80;
    sea += plain(w, vec2(-0.66, 0.22), vec2(0.24, 0.45)) * 0.90;
    sea += plain(w, vec2(-0.40, -0.10), vec2(0.27, 0.17)) * 0.75;
    sea += plain(w, vec2(-0.24, -0.34), vec2(0.23, 0.17)) * 0.85;
    sea += plain(w, vec2(-0.57, -0.40), vec2(0.13, 0.13)) * 0.90;
    sea += plain(w, vec2(0.05, 0.80), vec2(0.48, 0.060)) * 0.55;
    sea = smoothstep(0.30, 0.78, sea + (rough - 0.5) * 0.75);
    float tone = mix(0.90, 0.43, sea);
    tone += (rough - 0.5) * mix(0.46, 0.26, sea) + (grain - 0.5) * 0.16;

    // craters on the bright land, bright dust round the fresh ones
    vec3 sun = normalize(vec3(-0.62, 0.58, 0.52));
    vec2 c = craters(n, sun, 6.3, 0.50) * 0.8 + craters(n.zxy, sun.zxy, 11.0, 0.55) * 0.7;
    tone += (c.x * 0.17 + c.y * 0.09) * (1.0 - sea * 0.75);
    vec2 o = q - vec2(-0.13, -0.68);
    float s = max(length(o), 0.02);
    vec2 a = o / s;
    float ray = smoothstep(0.50, 0.80, noise3(vec3(a * 4.2, 3.0)) * 0.6 + noise3(vec3(a * 9.7, 8.0)) * 0.4);
    tone += ray * exp(-s * 2.6) * 0.22 * smoothstep(0.05, 0.14, s);
    tone += fresh(q, vec2(-0.13, -0.68), 0.075) * 0.75 + fresh(q, vec2(-0.33, 0.17), 0.085) * 0.60 + fresh(q, vec2(-0.60, 0.14), 0.050) * 0.55 + fresh(q, vec2(-0.66, 0.39), 0.040) * 0.75;

    // the shadow of the world leaves one side brighter
    float shade = 0.50 + 0.72 * smoothstep(-0.85, 0.95, dot(q, vec2(-0.60, 0.80)));
    tone = max(tone, 0.02) * shade;
    vec3 face = mix(wine * 0.40, red * vec3(0.93, 0.76, 0.72), sat(tone * 1.12));
    face = mix(face, vec3(1.0, 0.70, 0.48), smoothstep(0.74, 1.30, tone) * 0.75);
    return face * (0.66 + 0.34 * sqrt(n.z));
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

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 red = Primary.rgb;
    vec3 wine = Secondary.rgb;
    float h = max(d.y, 0.0);
    float away = length(d - MOON);
    float side = 0.5 + 0.5 * dot(d, MOON);
    vec3 col = gradient(h * 1.15, Horizon.rgb, vec3(0.115, 0.018, 0.030), vec3(0.030, 0.008, 0.016));

    if (d.y > -0.07 && power > 0.0) {
        vec3 sky = col;
        float out2 = max(away - SIZE, 0.0);
        float near = exp(-out2 * 2.0);
        float breathe = 0.95 + 0.05 * sin(t * 0.5);
        sky += (wine * exp(-out2 * 2.4) * 0.42 + mix(red, wine, 0.35) * exp(-out2 * 9.0) * 0.30) * breathe;
        sky += wine * exp(-h * 7.0) * 0.22 * side;

        // stars, dim and reddish
        float clear = smoothstep(0.12, 0.45, d.y) * smoothstep(SIZE + 0.02, SIZE + 0.55, away);
        if (clear > 0.0) {
            vec2 s1 = stars(d, 150.0, 0.12, 0.3);
            vec2 s2 = stars(d.zxy, 62.0, 0.08, 0.4);
            sky += (s1.x * 0.45 + s2.x * 0.80) * vec3(1.0, 0.74, 0.66) * clear;
        }

        if (away < SIZE * 1.03) {
            vec3 e = normalize(vec3(-MOON.z, 0.0, MOON.x));
            vec2 q = vec2(dot(d, e), dot(d, cross(e, MOON))) / SIZE;
            sky = mix(sky, moon(q, red, wine), 1.0 - smoothstep(0.988, 1.004, length(q)));
        }

        vec2 toward = normalize(MOON.xz);
        vec2 across = vec2(-toward.y, toward.x);

        // torn clouds under the stars, some of them drift over the face of the moon
        if (d.y > 0.05) {
            float fine = smoothstep(0.05, 0.30, d.y);
            vec2 f = d.xz / (h + 0.24) * 0.74;
            vec3 p = vec3(f.x + t * 0.014, f.y - t * 0.009, 181.0 + t * 0.010);
            p.xy += (vec2(noise3(p * 1.4 + 11.0), noise3(p * 1.4 + 41.0)) - 0.5) * 0.45;
            p.xy = vec2(dot(p.xy, across) * 0.80, dot(p.xy, toward) * 1.75);
            float field = heaps(p, fine, 5);
            float gaps = 0.445 + 0.100 * smoothstep(SIZE + 0.12, SIZE - 0.10, away);
            float cover = smoothstep(gaps, gaps + 0.10, field) * smoothstep(0.05, 0.18, d.y);
            if (cover > 0.0) {
                float near1 = heaps(p + vec3(0.0, 0.035, 0.0), fine, 3);
                float near2 = heaps(p + vec3(0.0, 0.16, 0.0), fine, 1);
                float mass = smoothstep(gaps + 0.02, gaps + 0.24, field);
                float light = (field - near1) * 6.0 + (field - near2) * 3.0 - mass * 0.45 + 0.05;
                light = 0.5 + 0.62 * light / (1.0 + abs(light) * 0.9);
                vec3 c = mix(vec3(0.030, 0.007, 0.012), wine * mix(0.24, 0.52, near), smoothstep(0.12, 0.62, light));
                c = mix(c, mix(wine * 0.55, mix(red, vec3(1.0, 0.50, 0.32), 0.45), near), smoothstep(0.50, 0.92, light) * (0.30 + 0.60 * near));
                float front = smoothstep(SIZE + 0.03, SIZE - 0.04, away);
                c *= 1.0 - 0.66 * front;
                float thin = 1.0 - mass;
                c += mix(wine, red, 0.6) * thin * thin * exp(-out2 * 5.0) * (0.50 - 0.28 * front);
                sky = mix(sky, c, cover * (0.80 + 0.16 * mass));
            }
        }

        // bats: a small flight passes the moon, another one the far side
        for (int i = 0; i < 2; i++) {
            float k = float(i);
            float s = fract(t / (52.0 + k * 9.0) + k * 0.37 + 0.12);
            float way = i == 0 ? 1.0 : -1.0;
            float az = 0.72 + k * 3.0 + way * (s - 0.5) * 2.0;
            float el = 0.50 + 0.05 * sin(s * TAU + k * 2.0) + 0.5 * (s - 0.5) * (s - 0.5);
            vec3 c = aim(az, el);
            if (dot(d, c) < 0.965) continue;
            float show = smoothstep(0.0, 0.10, s) * (1.0 - smoothstep(0.90, 1.0, s));
            vec2 q = sheet(d, c, az);
            for (int j = 0; j < 6; j++) {
                float n = float(j) + k * 7.0;
                vec2 at = vec2(hash1(n + 2.0) - 0.5, hash1(n + 40.0) - 0.5) * vec2(0.34, 0.17);
                at += 0.012 * vec2(sin(t * 0.9 + n * 2.0), sin(t * 1.4 + n * 3.0));
                float size = 0.012 + 0.010 * hash1(n + 80.0);
                vec2 b = (q - at) / size;
                if (dot(b, b) > 2.0) continue;
                float tip = 0.18 * sin(t * 0.8 + n);
                b = vec2(b.x + b.y * tip, b.y - b.x * tip);
                float flap = 0.10 + 0.55 * sin(t * (9.0 + 2.0 * hash1(n)) + n * 2.4);
                sky = mix(sky, vec3(0.045, 0.006, 0.010), bat(b, flap, 0.0011 / size) * show * 0.92);
            }
        }

        float len = max(length(d.xz), 0.1);
        vec2 ring = d.xz / len;
        float el = d.y / len;
        float glow = pow(sat(dot(ring, toward) * 0.5 + 0.5), 5.0);

        // long thin strips low over the ridge
        if (d.y < 0.34) {
            float hold = smoothstep(0.34, 0.18, d.y) * smoothstep(0.02, 0.09, d.y);
            float a = bars(ring, d.y, t * 0.8, 4);
            float cut = 0.625 - 0.080 * hold;
            float cover = smoothstep(cut, cut + 0.12, a) * hold;
            if (cover > 0.0) {
                float lit = sat(0.40 + (a - bars(ring, d.y + 0.012, t * 0.8, 2)) * 4.0);
                vec3 c = mix(vec3(0.045, 0.008, 0.014), mix(wine * 0.60, mix(red, vec3(1.0, 0.45, 0.28), 0.4), glow * near), lit * lit * (0.40 + 0.60 * glow));
                sky = mix(sky, c, cover * 0.88);
            }
        }

        // the ridges: a hazy one far away, a black one in front
        if (el < 0.32) {
            float h1 = 0.036 + 0.180 * ridge(ring, 2.6, 31.0);
            float h2 = 0.006 + 0.150 * ridge(ring, 4.1, 64.0);
            float mist = noise3(vec3(ring * 2.5 + t * vec2(0.012, -0.008), el * 14.0)) * 0.6 + noise3(vec3(ring * 6.0 - t * vec2(0.016, 0.010), el * 26.0 + 9.0)) * 0.4;
            sky += mix(wine, red, 0.25) * exp(-max(el - 0.02, 0.0) * 13.0) * (0.10 + 0.34 * glow) * (0.45 + mist);
            vec3 c1 = mix(vec3(0.090, 0.014, 0.022), vec3(0.235, 0.034, 0.040), glow);
            c1 = mix(c1, mix(Horizon.rgb, vec3(0.42, 0.065, 0.060), glow * 0.7), smoothstep(h1, h1 * 0.2, el) * (0.55 + 0.50 * mist));
            sky = mix(sky, c1, smoothstep(0.0011, -0.0011, el - h1));
            vec3 c2 = mix(vec3(0.018, 0.004, 0.008), Horizon.rgb * 0.70, smoothstep(h2 * 0.9, 0.0, el) * (0.30 + 0.60 * mist));
            sky = mix(sky, c2, smoothstep(0.0011, -0.0011, el - h2));
            sky = mix(sky, Horizon.rgb, smoothstep(0.050, 0.0, el) * 0.9);
        }
        col = mix(col, sky, power);
    }
    finish(col, d);
}
