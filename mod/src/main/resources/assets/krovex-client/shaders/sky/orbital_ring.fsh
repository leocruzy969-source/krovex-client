#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Orbital Ring: a colossal hoop world stands on the horizon and arches over the view. The view ray really meets the inside of a wide
// hoop (radius 1), so land, sea and clouds bend away as they should. Day on the right, night with town lights on the left.

// Even cells over the whole sky (a cube with bent faces), so every star is round and never cut. xy = place on the face -1..1, z = face
vec3 cube(vec3 d) {
    vec3 a = abs(d);
    vec3 q;
    if (a.x >= a.y && a.x >= a.z) q = vec3(d.y / a.x, d.z / a.x, d.x > 0.0 ? 0.0 : 1.0);
    else if (a.y >= a.z) q = vec3(d.x / a.y, d.z / a.y, d.y > 0.0 ? 2.0 : 3.0);
    else q = vec3(d.x / a.z, d.y / a.z, d.z > 0.0 ? 4.0 : 5.0);
    q.xy = atan(q.xy) * 1.2732395;
    return q;
}

vec3 uncube(vec3 q) {
    vec2 u = tan(q.xy * 0.7853982);
    float s = mod(q.z, 2.0) < 0.5 ? 1.0 : -1.0;
    return normalize(q.z < 1.5 ? vec3(s, u.x, u.y) : q.z < 3.5 ? vec3(u.x, s, u.y) : vec3(u.x, u.y, s));
}

vec3 starTint(float k) {
    vec3 c = mix(vec3(0.62, 0.77, 1.0), vec3(1.0, 0.98, 0.95), smoothstep(0.05, 0.50, k));
    return mix(c, vec3(1.0, 0.70, 0.44), smoothstep(0.62, 1.0, k));
}

// n = cells along a face, amount = share of cells with a star, size = radius in radians, steep = how few of them are bright
vec3 starDust(vec3 d, vec3 q, float n, float amount, float size, float steep, float twinkle) {
    vec2 cell = floor((q.xy * 0.5 + 0.5) * n);
    vec3 rnd = hash33(vec3(cell + 3.0, q.z * 31.0 + n));
    if (rnd.x > amount) return vec3(0.0);
    vec2 mid = (cell + 0.32 + 0.36 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / n * 2.0 - 1.0;
    float off = length(d - uncube(vec3(mid, q.z)));
    float s = size * (0.80 + 0.55 * rnd.y * rnd.y);
    float shine = exp(-off * off / (s * s)) * (0.10 + 0.90 * pow(rnd.y, steep));
    shine *= 1.0 - twinkle * (0.5 + 0.5 * sin(Clock.x * (1.2 + 2.6 * rnd.z) + rnd.y * 40.0));
    return starTint(rnd.z) * shine;
}

// a few bright stars with a small soft glow
vec3 starBright(vec3 d, vec3 q, float n, float amount) {
    vec2 cell = floor((q.xy * 0.5 + 0.5) * n);
    vec3 rnd = hash33(vec3(cell + 11.0, q.z * 37.0 + n));
    if (rnd.x > amount) return vec3(0.0);
    vec2 mid = (cell + 0.36 + 0.28 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / n * 2.0 - 1.0;
    float off = length(d - uncube(vec3(mid, q.z)));
    float big = 0.25 + 0.75 * rnd.y * rnd.y;
    float wave = 0.88 + 0.12 * sin(Clock.x * (1.0 + 1.6 * rnd.z) + rnd.y * 50.0);
    float far = off * n;
    float shine = exp(-off * off * 330000.0 / (0.6 + big)) * 1.5 * (0.45 + 0.55 * big);
    float halo = (exp(-off * 360.0) * 0.42 + exp(-off * 110.0) * 0.085) * big * smoothstep(0.42, 0.10, far);
    return (vec3(shine) * mix(vec3(1.0), starTint(rnd.z), 0.35) + starTint(rnd.z) * halo) * wave;
}

// the axes of the hoop: through it, to the right, up
const vec3 AHEAD = vec3(0.7544, 0.1736, 0.6330);
const vec3 RIGHT = vec3(-0.6428, 0.0, 0.7660);
const vec3 ABOVE = vec3(-0.1330, 0.9848, -0.1116);
// where the eye stands beside its middle line, and how far in front of it
const vec2 EYE = vec2(0.16, -0.12);
const float AWAY = 1.64;
// half the width of the hoop, and how thick its wall is
const float WIDE = 0.32;
const float WALL = 0.05;
// to the sun (behind you, under the horizon): in the axes of the hoop, and in the world
const vec3 SUN = vec3(-0.6209, -0.3505, -0.7010);
const vec3 LIGHT = vec3(-0.0831, -0.4669, -0.8802);
// a second world behind you
const vec3 WORLD = vec3(-0.8002, 0.4695, -0.3732);

// Height of the ground: x = here, y = a small step toward the sun. rough 0..1 turns soft hills into sharp ridges
vec2 land(vec3 a, vec3 move, float rough) {
    vec3 b = a + move;
    vec2 sum = vec2(0.0);
    float amp = 0.516;
    for (int i = 0; i < 5; i++) {
        vec2 n = vec2(noise3(a), noise3(b));
        if (i > 0) n = mix(n, 1.0 - abs(n * 2.0 - 1.0), rough);
        sum += amp * n;
        amp *= 0.5;
        a = TURN * a * 2.03 + 7.1;
        b = TURN * b * 2.03 + 7.1;
    }
    return sum;
}

// town lights: one small point in each cell, as many of them as the town is dense
float lamps(vec2 at, float cell, float size, float town, float seed) {
    vec2 g = at / cell;
    vec2 id = floor(g);
    float rnd = hash2(id + seed);
    vec2 o = (g - id - 0.30 - 0.40 * vec2(fract(rnd * 57.31), fract(rnd * 191.17))) * cell / size;
    return max(exp(-dot(o, o)) - 0.08, 0.0) * smoothstep(rnd, rnd + 0.12, town) * (0.30 + 0.70 * fract(rnd * 37.7));
}

// The inside of the hoop. p = place on the circle, v = place across it, mu = how straight we look at it, px = size of a pixel there
vec3 ground(vec2 p, float v, float mu, float px, float t) {
    // height of the sun; where it is low the other side of the hoop throws its shadow
    float low = -dot(p, SUN.xy);
    float over = low - (v + WIDE) * 0.3626;
    float open = smoothstep(-0.03, 0.13, over);
    float day = (1.0 - exp(-3.6 * max(low, 0.0))) * open;
    vec3 warm = mix(vec3(1.0, 0.50, 0.28), vec3(1.0, 0.985, 0.96), smoothstep(0.02, 0.32, low));
    vec3 toSun = vec3(SUN.xy + p * low, SUN.z);
    vec3 q = vec3(p, v);

    // sea and land, mountains along both edges, high in some places and low in others
    float rim = smoothstep(0.56, 0.97, abs(v) / WIDE) * (0.50 + 0.75 * smoothstep(0.25, 0.75, noise3(vec3(p * 3.0, v * 2.0 + 20.0))));
    vec2 h = land(TURN * q * 5.0 + vec3(3.0, 1.0, 8.0), TURN * toSun * 0.06, min(rim, 1.0) * 0.8);
    // half land, half water, but an ocean where the sun glitters
    vec2 at = vec2(atan(p.x, p.y), v);
    vec2 glint = (at - vec2(0.73, -0.02)) / vec2(0.34, 0.15);
    float high = h.x + rim * 0.19 - 0.50 - 0.10 * exp(-dot(glint, glint) * 0.35);
    float shore = smoothstep(-0.005, 0.005, high);
    vec3 c = Primary.rgb * mix(mix(vec3(0.30, 0.74, 0.66), vec3(0.08, 0.36, 0.56), smoothstep(0.0, 0.045, -high)), vec3(0.04, 0.20, 0.42), smoothstep(0.035, 0.17, -high));
    if (shore < 1.0) c += vec3(1.0, 0.95, 0.86) * exp(-dot(glint, glint)) * (0.10 + 0.55 * smoothstep(0.35, 0.80, noise3(q * vec3(55.0, 55.0, 80.0) + vec3(0.0, t * 0.1, 0.0))));
    if (shore > 0.0) {
        float wet = noise3(q * 2.6 + 40.0) * 0.65 + noise3(q * 9.0 + 60.0) * 0.35;
        vec3 soil = mix(vec3(0.64, 0.52, 0.32), vec3(0.31, 0.43, 0.17), smoothstep(0.34, 0.52, wet));
        soil = mix(soil, vec3(0.09, 0.23, 0.11), smoothstep(0.48, 0.66, wet) * smoothstep(0.015, 0.05, high));
        soil = mix(vec3(0.82, 0.73, 0.54), soil, smoothstep(0.004, 0.020, high));
        soil = mix(soil, vec3(0.42, 0.36, 0.31), smoothstep(0.12, 0.18, high));
        soil = mix(soil, vec3(0.93, 0.96, 1.0), smoothstep(0.215, 0.265, high));
        c = mix(c, soil * clamp(1.0 + (h.x - h.y) * 11.0, 0.45, 1.55), shore);
    }

    // clouds drift along the hoop and throw a shadow next to them
    float cs = cos(t * 0.0012);
    float sn = sin(t * 0.0012);
    vec3 g = vec3(p.x * cs - p.y * sn, p.x * sn + p.y * cs, v);
    // one great storm turns the clouds around its eye
    float eye = 0.0;
    vec2 o = vec2(atan(g.x, g.y) - 0.26, v + 0.02);
    float r = length(o);
    if (r < 0.17) {
        float turn = 3.8 * exp(-r / 0.048) * smoothstep(0.17, 0.09, r);
        vec2 z = vec2(o.x * cos(turn) - o.y * sin(turn), o.x * sin(turn) + o.y * cos(turn)) - o;
        g += vec3(g.y * z.x, -g.x * z.x, z.y);
        eye = 0.17 * exp(-r * r * 170.0) * smoothstep(0.17, 0.10, r) - 0.55 * exp(-r * r * 9000.0);
    }
    vec2 bend = vec2(noise3(g * 3.6 + 11.0), noise3(g * 3.6 + 47.0)) - 0.5;
    vec3 k = g * 6.4 + vec3(bend, bend.x + bend.y) * 2.4 + vec3(0.0, 0.0, t * 0.002);
    float field = (noise3(g * 1.9 + 70.0) - 0.5) * 0.24 + eye;
    float n1 = fbm(k, 5) + field;
    // the way to the sun, turned like the clouds
    float n2 = fbm(k + vec3(toSun.x * cs - toSun.y * sn, toSun.x * sn + toSun.y * cs, toSun.z) * 0.18, 3) + field;
    float cloud = smoothstep(0.50, 0.70, n1);
    float shadow = smoothstep(0.52, 0.74, n2);
    float puff = 0.74 + 0.30 * sat(0.5 + (n1 - n2) * 3.0);
    float dayUp = (1.0 - exp(-3.6 * max(low + 0.04, 0.0))) * smoothstep(-0.06, 0.11, over);
    vec3 white = vec3(0.97, 0.98, 1.0) * puff;
    // the bright half of the hoop gives the night half a little blue light
    vec3 dim = mix(c, white, cloud * 0.92) * vec3(0.060, 0.088, 0.150) + vec3(0.003, 0.007, 0.018);
    c = mix(c * warm * day * (1.0 - 0.45 * shadow), white * warm * dayUp, cloud * 0.92);

    // the air: blue by day, rose where the sun goes down, thicker at flat angles and toward the far edge
    vec3 air = mix(vec3(0.60, 0.28, 0.24), Primary.rgb * vec3(0.50, 0.70, 0.95), smoothstep(0.0, 0.28, low));
    air *= (1.0 - exp(-2.6 * max(low + 0.05, 0.0))) * (0.30 + 0.55 * open);
    c = mix(c, air, 1.0 - exp(-0.085 / mu) + 0.20 * smoothstep(0.10, WIDE, v));
    c += dim;

    // towns light up at night, most of them along the coasts
    float lamp = 1.0 - smoothstep(0.03, 0.20, low * open);
    if (lamp > 0.0 && shore > 0.0) {
        float town = noise3(q * 7.0 + 90.0) * 0.62 + noise3(q * 19.0 + 30.0) * 0.38 + 0.14 * exp(-abs(high - 0.03) * 14.0);
        float wide = smoothstep(0.40, 0.75, town) * shore * smoothstep(0.18, 0.11, high);
        town = smoothstep(0.48, 0.80, town) * shore * smoothstep(0.18, 0.11, high);
        float line = (noise3(q * 12.0 + 17.0) - 0.5) / (0.02 + px * 14.0);
        float glow = lamps(mat2(0.88, 0.47, -0.47, 0.88) * at, 0.020, max(0.0034, px * 0.8), town, 3.0) * 0.95;
        glow += lamps(mat2(0.77, -0.64, 0.64, 0.77) * at, 0.034, max(0.0046, px * 1.1), town, 41.0) * 1.35;
        glow += town * town * 0.18 + exp(-line * line) * wide * 0.12;
        c += Secondary.rgb * 1.15 * (1.0 - exp(-glow)) * lamp * (1.0 - 0.75 * cloud);
    }
    return c;
}

// The wall at the near edge: plates, rows of windows, slow running lights. ang = place along it, u = 0 at its inner edge, 1 at the outer
vec3 metal(float ang, float low, float u, float t) {
    float light = 0.13 + 0.87 * smoothstep(-0.45, 0.50, low);
    vec2 big = vec2(ang * 9.0, u * 2.0);
    vec2 id = floor(big);
    vec2 gap = 0.5 - abs(big - id - 0.5);
    float seam = min(gap.x / 9.0, gap.y * WALL * 0.5);
    float tone = 0.72 + 0.26 * hash2(id + 5.0) + 0.16 * hash2(floor(vec2(ang * 38.0, u * 6.0)) + 9.0);
    vec3 c = vec3(0.47, 0.52, 0.60) * tone * light * (0.55 + 0.45 * smoothstep(0.0008, 0.0040, seam));
    // a bright lip on the inside, a dark groove in the middle
    c += vec3(0.34, 0.40, 0.46) * light * exp(-u * u * 150.0);
    c *= 1.0 - 0.50 * exp(-(u - 0.5) * (u - 0.5) * 300.0);
    c *= 1.0 - 0.55 * smoothstep(0.86, 1.0, u);
    // windows in two rows, some plates have none
    float row = u < 0.5 ? 0.27 : 0.75;
    float x = ang * 81.0;
    float n = floor(x);
    float rnd = hash2(vec2(n, row * 100.0));
    float y = (u - row) * WALL / 0.0030;
    x = (x - n - 0.5) / 0.27;
    float win = exp(-x * x - y * y) * step(rnd, 0.62) * step(0.25, hash2(id + 17.0));
    c = mix(c, mix(Secondary.rgb, vec3(1.0, 0.95, 0.86), 0.30) * (0.55 + 0.45 * fract(rnd * 23.7)), win * (1.0 - 0.45 * light));
    // lights that run along the groove
    float s = (fract(ang * 9.0 / TAU - t * 0.012) - 0.5) * TAU / 9.0;
    y = (u - 0.5) * WALL / 0.0042;
    return c + Primary.rgb * (exp(-s * s / 0.000030) * 1.2 + exp(-abs(s) / 0.022) * 0.28) * exp(-y * y);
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

// a small far moon in the same sunlight: rgb = colour, w = cover
vec4 moon(vec3 d, vec3 at, float size, vec3 hue, float seed) {
    vec3 off = d - at;
    if (dot(off, off) > size * size * 1.3) return vec4(0.0);
    vec3 e1 = normalize(vec3(-at.z, 0.0, at.x));
    vec3 e2 = cross(e1, at);
    vec2 q = vec2(dot(d, e1), dot(d, e2)) / size;
    float r2 = dot(q, q);
    vec3 n = normalize(e1 * q.x + e2 * q.y - at * sqrt(max(1.0 - r2, 0.0)));
    vec2 c = craters(n, LIGHT, 2.3, 0.65) + craters(n.yzx, LIGHT.yzx, 4.3, 0.60) * 0.8;
    float tone = 0.84 + 1.1 * (fbm(n * 2.3 + seed, 3) - 0.5) + 0.35 * c.y;
    float day = smoothstep(-0.04, 0.80, dot(n, LIGHT) + 0.22 * c.x);
    float w = 0.0012 / size;
    return vec4(hue * tone * day + vec3(0.010, 0.018, 0.034), smoothstep(1.0 + w, 1.0 - w, sqrt(r2)));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.031, 0.078, 0.188), vec3(0.012, 0.020, 0.059));

    if (d.y > -0.08 && power > 0.0) {
        vec3 sky = col;
        float up = max(d.y, 0.0);

        // where the ray passes the near and the far edge of the hoop: inside below 1, outside above 1
        float ahead = dot(d, AHEAD);
        vec2 e = vec2(dot(d, RIGHT), dot(d, ABOVE));
        float cover = 0.0;
        vec3 hoop = vec3(0.0);
        vec3 shine = vec3(0.0);
        if (ahead > 0.15) {
            float t0 = (AWAY - WIDE) / ahead;
            float t1 = (AWAY + WIDE) / ahead;
            vec2 a = EYE + e * t0;
            vec2 b = EYE + e * t1;
            float ra = length(a);
            float rb = length(b);
            float wa = 0.0013 * t0 / ahead;
            float wb = 0.0013 * t1 / ahead;
            a /= max(ra, 0.001);
            b /= max(rb, 0.001);
            // a mountain line stands on the far edge
            float peaks = 0.0;
            if (abs(rb - 0.985) < 0.05) {
                float m = noise3(vec3(b * 24.0, 7.0));
                peaks = 0.003 + 0.020 * (noise3(vec3(b * 9.0, 3.0)) * 0.45 + (1.0 - abs(m * 2.0 - 1.0)) * 0.38 + noise3(vec3(b * 62.0, 11.0)) * 0.17);
            }
            // low docks stand on the outer edge of the wall
            float ang = ra > 0.5 ? atan(a.x, a.y) : 0.0;
            float some = hash1(floor(ang * 23.0) + 80.0);
            float dock = (0.006 + 0.018 * (some - 0.55)) * step(0.55, some) * smoothstep(0.42, 0.36, abs(fract(ang * 23.0) - 0.5));
            float outside = ra - 1.0 - WALL - dock;
            float inside = 1.0 - peaks - rb;
            cover = smoothstep(wb, -wb, inside) * smoothstep(wa, -wa, outside);
            float wall = smoothstep(1.0 - wa, 1.0 + wa, ra);
            if (cover > 0.0) {
                if (wall < 1.0) {
                    float square = max(dot(e, e), 0.00001);
                    float half1 = dot(EYE, e);
                    float at = min((sqrt(max(half1 * half1 - square * (dot(EYE, EYE) - 1.0), 0.0)) - half1) / square, t1);
                    vec2 p = normalize(EYE + e * at);
                    float mu = max(dot(e, p), 0.25);
                    hoop = ground(p, clamp(at * ahead - AWAY, -WIDE, WIDE), mu, 0.0013 * at / mu, t);
                }
                if (wall > 0.0) hoop = mix(hoop, metal(ang, -dot(a, SUN.xy), (ra - 1.0) / WALL, t), wall);
            }
            // thin blue air behind the far edge, and the light of the whole hoop in the eye
            float dayB = smoothstep(-0.08, 0.50, -dot(b, SUN.xy));
            float gap = max(1.0 - rb, 0.0);
            float within = step(0.0, 1.0 - rb);
            shine = Primary.rgb * vec3(0.60, 0.85, 1.0) * within * (exp(-gap * 62.0) * 0.72 + exp(-gap * 18.0) * 0.12) * (0.10 + 0.90 * dayB);
            shine += Primary.rgb * (exp(-max(outside, 0.0) * 4.5) * step(0.0, outside) + exp(-gap * 4.5) * within) * (0.012 + 0.060 * dayB);
        }

        if (cover < 1.0) {
            // a soft blue green veil of gas, drawn out in one direction like silk
            vec3 g = d * 2.3 - vec3(0.30, 0.52, -0.80) * dot(d, vec3(0.30, 0.52, -0.80)) * 1.55 + vec3(5.0, 2.0 + t * 0.004, 9.0);
            vec3 bend = vec3(noise3(g * 1.3), noise3(g * 1.3 + 21.0), noise3(g * 1.3 + 43.0)) - 0.5;
            float n1 = fbm(g * 1.25 + bend * 1.1, 5);
            float n2 = fbm(g * 3.4 + bend * 2.6 + 30.0, 4);
            float veil = smoothstep(0.42, 0.80, n1) * (0.30 + 0.70 * smoothstep(0.30, 0.72, n2));
            vec3 light = mix(Primary.rgb * vec3(0.085, 0.37, 0.37), vec3(0.125, 0.17, 0.56), smoothstep(0.36, 0.64, noise3(d * 1.8 + 9.0))) * veil;

            vec3 cq = cube(d);
            vec3 star = starDust(d, cq, 210.0, 0.24 + 0.22 * veil, 0.00110, 5.0, 0.0) * 0.80;
            star += starDust(d, cq, 84.0, 0.24, 0.00145, 5.5, 0.35) * 1.25;
            star += starBright(d, cq, 14.0, 0.19);
            light += star * smoothstep(0.02, 0.22, d.y) + shine;
            light = 1.0 - exp(-light * 1.3);
            sky += light * (1.0 - sky);

            // a far moon seen through the hoop
            vec4 m = moon(d, vec3(0.8585, 0.4067, 0.3125), 0.021, vec3(0.86, 0.88, 0.92), 3.0);
            sky = mix(sky, m.rgb, m.a);

            // the teal world behind you, lit from below by the hidden sun, and its own moon
            if (dot(d, WORLD) > 0.93) {
                vec3 e1 = vec3(0.4226, 0.0, -0.9063);
                vec3 e2 = vec3(0.4255, 0.8829, 0.1984);
                vec2 z = vec2(dot(d, e1), dot(d, e2)) / 0.160;
                float r = length(z);
                vec3 n = normalize(e1 * z.x + e2 * z.y - WORLD * sqrt(max(1.0 - r * r, 0.0)));
                float sun = dot(n, LIGHT);
                sky += Primary.rgb * exp(-max(r - 1.0, 0.0) * 15.0) * smoothstep(-0.25, 0.75, sun) * 0.34 * (1.0 - sky);
                if (r < 1.02) {
                    // soft belts of cloud that lean, bent by slow eddies
                    vec3 s = vec3(dot(n, vec3(0.80, 0.0, -0.60)), dot(n, vec3(0.18, 0.95, 0.24)), dot(n, vec3(0.57, -0.30, 0.76)));
                    float w = noise3(vec3(s.x * 2.2 + t * 0.003, s.y * 4.5, s.z * 2.2) + 15.0) - 0.5;
                    float belts = fbm(vec3(s.x * 1.8 + t * 0.003, s.y * 8.0 + w * 2.4, s.z * 1.8) + 33.0, 4);
                    float day = 0.5 * (sun + sqrt(sun * sun + 0.012));
                    vec3 ball = mix(Primary.rgb * vec3(0.16, 0.52, 0.56), Primary.rgb * vec3(0.72, 0.96, 0.92), smoothstep(0.32, 0.70, belts)) * (1.0 - exp(-day * 2.4));
                    float edge = 1.0 - sqrt(max(1.0 - r * r, 0.0));
                    ball += Primary.rgb * edge * edge * edge * smoothstep(-0.25, 0.70, sun) * 0.44 + vec3(0.008, 0.024, 0.044);
                    sky = mix(sky, ball, smoothstep(1.009, 0.991, r));
                }
                m = moon(d, vec3(-0.5694, 0.6157, -0.5447), 0.013, vec3(0.92, 0.86, 0.80), 31.0);
                sky = mix(sky, m.rgb, m.a);
            }
        }
        sky = mix(sky, hoop, cover);

        // the feet of the hoop stand in slow mist, daylight in it on the right, a little gold on the left
        float level = max(length(d.xz), 0.05);
        vec2 ring = d.xz / level;
        float mist = 0.0;
        if (up < 0.24) {
            float n = noise3(vec3(ring * 3.2 + t * vec2(0.010, -0.006), up * 9.0)) * 0.6 + noise3(vec3(ring * 7.5 - t * vec2(0.013, 0.008), up * 20.0 + 5.0)) * 0.4;
            mist = sat(1.10 * exp(-up * up * 120.0) * (0.50 + 1.0 * n)) * smoothstep(0.24, 0.12, up);
        }
        vec3 fog = Horizon.rgb + Primary.rgb * 0.085 * exp((dot(ring, vec2(0.309, 0.951)) - 1.0) * 9.0) + Secondary.rgb * 0.060 * exp((dot(ring, vec2(1.0, 0.0)) - 1.0) * 12.0);
        sky = mix(sky, fog, mist);
        sky = mix(sky, Horizon.rgb, 0.70 * exp(-up * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
