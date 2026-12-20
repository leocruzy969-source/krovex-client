#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Moonlit Night: a great full moon stands between towers of cloud. Their edges glow silver, their bodies are deep blue, and a high sheet
// of small fleecy clouds takes up the light far over your head.

const vec3 MOON = vec3(0.6120, 0.5227, 0.5935);
const float SIZE = 0.128;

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

// One ring of standing clouds. tall = how high it reaches, freq = size of its puffs. rgb = colour, a = cover.
vec4 bank(vec3 d, float freq, float tall, float seed, float t, float near, vec3 deep, vec3 lit) {
    vec3 drift = vec3(t * 0.004, 0.0, -t * 0.003) * freq;
    vec3 p = vec3(d.x, d.y * 1.15, d.z) * freq + seed + drift;
    float big = noise3(p * 0.36) * 0.70 + noise3(p * 0.85 + 5.0) * 0.30;
    float reach = tall * (0.25 + 1.65 * smoothstep(0.30, 0.72, big));
    float away = length(d - MOON);
    reach -= 0.26 * exp(-away * away * 14.0);
    float rise = (reach - d.y) / (0.22 * tall + 0.05);
    if (rise < -1.3) return vec4(0.0);
    float w1 = noise3(p * 0.9) - 0.5;
    float w2 = noise3(p * 0.9 + 31.0) - 0.5;
    vec3 swirl = vec3(w1, w2, w2 - w1);
    vec3 q = p * 1.35 + swirl * 0.45 + vec3(0.0, -t * 0.012, 0.0);
    float k = billow(q, 5);
    float shape = min(rise, 1.5) * 0.30;
    float dens = k * 1.15 + shape;
    float cover = smoothstep(0.400, 0.455, dens);
    if (cover <= 0.0) return vec4(0.0);
    vec3 to = normalize(MOON - d * dot(MOON, d) + vec3(0.0, 0.12, 0.0));
    float k1 = billow(q + to * 0.10, 4);
    float k2 = billow(q + to * 0.34, 2);
    float face = sat(0.40 + (k - k1) * 3.2 + (k - k2) * 1.5);
    float deepness = smoothstep(0.45, 1.0, dens);
    float silver = 1.0 - smoothstep(0.40, 0.56, dens);
    vec3 c = mix(deep, lit, face * (0.35 + 0.65 * face) * (0.62 + 0.95 * near) * (1.15 - 0.45 * deepness));
    c += mix(Secondary.rgb, Primary.rgb, 0.55) * silver * silver * (0.10 + 1.25 * near);
    c = mix(c, Horizon.rgb, 0.75 * exp(-max(d.y, 0.0) * 9.0));
    return vec4(c, cover);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.3;
    vec3 col = gradient(d.y * 1.1, Horizon.rgb, vec3(0.040, 0.085, 0.205), vec3(0.012, 0.030, 0.092));
    if (d.y > -0.07 && power > 0.0) {
        vec3 sky = col;
        float far = length(d - MOON);
        float near = exp(-far * 2.1);
        float clear = smoothstep(0.02, 0.22, d.y);
        // light of the moon in the air
        sky += Secondary.rgb * (exp(-far * 3.0) * 0.34 + exp(-far * 1.1) * 0.07);

        // stars, weaker near the moon
        vec2 s1 = stars(d, 175.0, 0.13, 0.2);
        vec2 s2 = stars(d.zxy, 90.0, 0.10, 0.4);
        vec2 s3 = stars(d, 36.0, 0.06, 0.4);
        vec3 star = vec3(0.82, 0.89, 1.0) * (s1.x * 0.45 + s2.x * 0.85 + s3.x * s3.x * s3.x * 1.5);
        sky += star * clear * (1.0 - sat(near * 1.6)) * smoothstep(SIZE, SIZE + 0.03, far);

        // the moon
        if (far < SIZE * 1.04) {
            vec3 e = normalize(vec3(-MOON.z, 0.0, MOON.x));
            vec2 q = vec2(dot(d, e), dot(d, cross(e, MOON))) / SIZE;
            float r2 = dot(q, q);
            vec3 n = vec3(q, sqrt(max(1.0 - r2, 0.0)));
            vec3 sun = normalize(vec3(0.55, 0.62, 0.55));
            float seas = fbm(n * 1.7 + vec3(3.1, 8.2, 1.4), 4);
            float rough = fbm(n * 9.0 + 30.0, 3);
            float tone = mix(1.0, 0.50, smoothstep(0.44, 0.58, seas + (rough - 0.5) * 0.12));
            vec2 c = craters(n, sun, 3.6, 0.50) + craters(n.yzx, sun.yzx, 6.5, 0.60) * 0.85 + craters(n.zxy, sun.zxy, 12.0, 0.65) * 0.65;
            tone += c.x * 0.26 + c.y * 0.16 + (rough - 0.5) * 0.20;
            tone *= 0.72 + 0.34 * sat(dot(n, sun));
            vec3 face = mix(Secondary.rgb * 0.55, Primary.rgb * vec3(1.0, 0.985, 0.95), sat(tone));
            float edge = 1.0 - smoothstep(0.975, 1.015, sqrt(r2));
            sky = mix(sky, face, edge);
        }
        sky += mix(Secondary.rgb, Primary.rgb, 0.5) * exp(-max(far - SIZE, 0.0) * 15.0) * 0.40 * step(SIZE * 0.98, far);
        // the wide ring that ice in the air makes
        float ring = (far - 0.40) / 0.016;
        sky += Secondary.rgb * exp(-ring * ring) * 0.10 * (0.6 + 0.4 * sin(t * 0.25)) * clear;

        // high fleecy sheet: small clouds in rows, light comes through them
        vec2 f = d.xz / (max(d.y, 0.0) + 0.50) * 1.45;
        vec2 move = vec2(0.010, 0.006) * t;
        float w1 = noise3(vec3(f * 1.0 + move * 0.5, 3.0));
        float w2 = noise3(vec3(f * 1.0 + move * 0.5 + 40.0, 3.0));
        vec2 g = f + move + (vec2(w1, w2) - 0.5) * 0.9;
        float field = fbm(vec3(g * 0.95, 7.0 + t * 0.004), 3);
        float flock = smoothstep(0.42, 0.66, field);
        if (flock > 0.0) {
            vec2 rows = vec2(dot(g, vec2(0.80, 0.60)), dot(g, vec2(-0.60, 0.80)));
            vec3 m = vec3(rows.x * 15.0, rows.y * 10.0, t * 0.02);
            float small = noise3(m) * 0.60 + noise3(m * vec3(2.1, 2.1, 1.0) + 9.0) * 0.28 + noise3(m * vec3(4.4, 4.4, 1.0) + 19.0) * 0.12;
            float fleece = smoothstep(0.62 - 0.34 * flock, 0.92 - 0.16 * flock, small);
            float a = fleece * flock * smoothstep(0.06, 0.32, d.y) * 0.85;
            float core = fleece * fleece;
            vec3 c = mix(vec3(0.105, 0.165, 0.330), mix(Secondary.rgb, Primary.rgb, 0.5) * 1.15, sat(near * 1.5 - 0.05)) * mix(1.15, 0.62, core * 0.8);
            // faint coloured corona where the sheet passes the moon
            vec3 bow = 0.5 + 0.5 * cos((far - SIZE) * 34.0 - vec3(0.0, 1.0, 2.0));
            c += bow * exp(-max(far - SIZE, 0.0) * 9.0) * 0.28;
            sky = mix(sky, c, a * mix(1.0, 0.55, step(far, SIZE)));
        }

        // shooting star now and then
        for (int i = 0; i < 2; i++) {
            float k = float(i);
            float clock = t / (11.0 + k * 3.0) + k * 0.4 + 0.2;
            float s = fract(clock) * (11.0 + k * 3.0) / 1.5;
            if (s > 1.0) continue;
            float lap = mod(floor(clock), 900.0);
            float az = hash2(vec2(lap, k)) * TAU;
            vec3 from = aim(az, 0.75 + 0.3 * hash2(vec2(lap, k + 7.0)));
            vec3 way = normalize(vec3(-sin(az), -0.5, cos(az)));
            way = normalize(way - from * dot(way, from));
            float at = 0.45 * s;
            vec3 head = from * cos(at) + way * sin(at);
            float along = -dot(d, way * cos(at) - from * sin(at));
            float across = dot(d, cross(head, way)) / 0.0022;
            if (dot(d, head) > 0.8 && along > 0.0 && along < 0.2) sky += vec3(0.9, 0.95, 1.0) * exp(-across * across) * (1.0 - along / 0.2) * sin(s * 3.1416) * clear;
        }

        // three rings of standing clouds, far to near
        vec4 b = bank(d, 7.5, 0.17, 11.0, t, near, vec3(0.075, 0.130, 0.270), Secondary.rgb * 0.80);
        sky = mix(sky, b.rgb, b.a * 0.95);
        b = bank(d, 4.2, 0.30, 51.0, t * 1.4, near, vec3(0.040, 0.078, 0.185), Secondary.rgb * 0.72);
        sky = mix(sky, b.rgb, b.a * 0.97);
        sky = mix(sky, Horizon.rgb, 0.85 * exp(-max(d.y, 0.0) * 15.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
