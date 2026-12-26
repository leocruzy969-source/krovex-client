#version 330

#moj_import <krovex-client:sky_paint.glsl>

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
    float halo = (exp(-off * 360.0) * 0.42 + exp(-off * 110.0) * 0.085) * big * (1.0 - smoothstep(0.10, 0.42, far));
    return (vec3(shine) * mix(vec3(1.0), starTint(rnd.z), 0.35) + starTint(rnd.z) * halo) * wave;
}

// Shattered Moon: a huge pale moon has broken open. Its upper right side hangs in space in big jagged pieces that would still fit
// together, the molten heart glows between them, and small rocks trail away from the wound in a long bent stream.

const vec3 MOON = vec3(0.6230, 0.5000, 0.6016);
const float SIZE = 0.165;
const vec3 SUN = vec3(-0.22, 0.70, 0.68);
const vec3 RIVER = vec3(-0.1632, 0.3420, 0.9254);
const vec3 BELT = vec3(0.5044, 0.7880, 0.3532);
const mat3 SPIN = mat3(0.80, 0.60, 0.0, -0.60, 0.80, 0.0, 0.0, 0.0, 1.0);
// The frame of the break, in moon radii: x runs out of the body (up to the right), y runs along the break.
const vec2 OUT = vec2(0.8211, 0.5708);

const int COUNT = 14;
// the pieces: x, y = middle when the moon was whole, z = how far it has turned, w = its reach
const vec4 PIECE[COUNT] = vec4[COUNT](
    vec4(0.38, 0.66, 0.06, 0.48), vec4(0.36, 0.16, -0.05, 0.43), vec4(0.34, -0.30, 0.07, 0.43), vec4(0.40, -0.74, -0.10, 0.43),
    vec4(0.50, 0.24, -0.18, 0.37), vec4(0.50, -0.30, 0.18, 0.37), vec4(0.60, 0.40, 0.14, 0.40), vec4(0.62, -0.06, -0.10, 0.41),
    vec4(0.60, -0.50, 0.13, 0.40), vec4(0.74, 0.60, -0.30, 0.38), vec4(0.82, 0.24, 0.22, 0.40), vec4(0.88, -0.22, -0.26, 0.41),
    vec4(0.80, -0.52, 0.34, 0.38), vec4(0.97, 0.06, 0.45, 0.41)
);

const int CRACKS = 5;
// cracks in the body: x = where they leave the break, y = how they lean, z = how long, w = side of the second branch
const vec4 CRACK[CRACKS] = vec4[CRACKS](
    vec4(0.06, 0.30, 0.62, -0.90), vec4(0.33, 0.45, 0.42, 0.80), vec4(-0.20, -0.25, 0.50, 0.90), vec4(-0.50, -0.20, 0.34, -0.80), vec4(0.62, 0.10, 0.28, 0.70)
);

// two random numbers -0.5..0.5 that change in straight pieces, so what is bent by them gets corners
vec2 jag(vec2 p) { return textureLod(NoiseSampler, (p + 0.5) / 256.0, 0.0).rg - 0.5; }

// bends straight cuts into broken rock, the same on both sides of a break, so everything still fits
vec2 crumble(vec2 w) { return w + jag(w * 5.0 + 3.0) * 0.085 + jag(w * 13.0 + 40.0) * 0.034 + jag(w * 31.0 + 90.0) * 0.012; }

float tooth(float x) { return abs(fract(x) - 0.5) * 2.0; }

// where the body ends
float cut(float y) { return 0.10 + 0.13 * tooth(y * 1.15 + 0.30) + 0.07 * tooth(y * 2.90 + 0.10); }

// colour of glowing rock: dark red, orange, nearly white
vec3 hot(float x) {
    vec3 c = mix(Secondary.rgb * vec3(0.46, 0.20, 0.10), Secondary.rgb, smoothstep(0.10, 0.55, x));
    return mix(c, mix(Secondary.rgb, vec3(1.0, 0.98, 0.90), 0.78), smoothstep(0.62, 1.05, x)) * min(x * 1.6, 1.0);
}

// xy = way from z to the glowing line in the break, z = how strong its heat is here
vec3 heart(vec2 z) {
    vec2 to = vec2(0.30, clamp(z.y, -0.40, 0.44)) - z;
    float len = length(to);
    return vec3(to / (len + 0.001), exp(-len * len * 1.7) * (0.35 + 0.65 * exp(-z.y * z.y * 1.5)));
}

// One size of craters on the ball n. Their cells lie flat on the disc, so none is cut. x = light and shade, y = bright dust round them
vec2 craters(vec3 n, vec3 sun, float scale, float amount) {
    vec2 cell = floor(n.xy * scale);
    vec3 rnd = hash33(vec3(cell + 40.0, scale));
    if (rnd.x > amount) return vec2(0.0);
    vec2 mid = (cell + 0.34 + 0.32 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / scale;
    float m2 = dot(mid, mid);
    if (m2 > 0.97) return vec2(0.0);
    vec3 off = (n - vec3(mid, sqrt(1.0 - m2))) * scale;
    float size = 0.08 + 0.13 * rnd.y;
    float r = length(off) / size;
    if (r > 1.6) return vec2(0.0);
    float side = dot(off, sun) / (size * max(r, 0.05));
    float bowl = smoothstep(0.0, 0.75, r) * (1.0 - smoothstep(0.80, 1.0, r));
    float wall = smoothstep(0.85, 1.02, r) * (1.0 - smoothstep(1.05, 1.5, r));
    return vec2(side * (wall * 0.7 - bowl), (wall * 0.6 + (1.0 - smoothstep(0.4, 0.9, r)) * 0.2) * rnd.z);
}

// one dark plain: a soft patch at c with the radii r
float plain(vec2 p, vec2 c, vec2 r) {
    vec2 o = (p - c) / r;
    return exp(-dot(o, o) * 1.05);
}

// The face of the moon at p (right, up). loose = 1 for a piece that has left its place, lift = how it leans toward the light
vec3 ground(vec2 p, vec3 sun, float loose, float lift) {
    float r2 = min(dot(p, p), 0.999);
    vec3 n = vec3(p, sqrt(1.0 - r2));
    // everything gets narrower toward the edge of the ball
    vec2 g = p * (1.0 + 0.17 * r2 + 0.30 * r2 * r2 * r2);
    float rough = noise2(g * 7.0 + 30.0) * 0.50 + noise2(g * 15.0 + 60.0) * 0.30 + noise2(g * 33.0 + 90.0) * 0.20;
    vec2 w = g + jag(g * 3.1 + 4.0) * 0.17 + jag(g * 8.3 + 14.0) * 0.07;
    float sea = plain(w, vec2(-0.38, 0.42), vec2(0.34, 0.27)) + plain(w, vec2(0.05, 0.34), vec2(0.22, 0.19)) * 0.95;
    sea += plain(w, vec2(-0.72, 0.02), vec2(0.18, 0.34)) * 0.90 + plain(w, vec2(-0.27, -0.10), vec2(0.27, 0.17)) * 0.85;
    sea += plain(w, vec2(0.24, -0.26), vec2(0.20, 0.17)) * 0.90 + plain(w, vec2(0.66, 0.42), vec2(0.24, 0.18));
    sea += plain(w, vec2(0.72, -0.18), vec2(0.18, 0.20)) * 0.85 + plain(w, vec2(0.20, 0.95), vec2(0.24, 0.12)) * 0.80;
    sea = smoothstep(0.30, 0.80, sea + (rough - 0.5) * 0.70);
    float tone = mix(0.90, 0.47, sea) + (rough - 0.5) * mix(0.50, 0.26, sea);

    // a fresh crater whose bright dust lies in long rays over the land
    vec2 o = g - vec2(-0.42, -0.36);
    float s = max(length(o), 0.02);
    vec2 way = o / s;
    float ray = smoothstep(0.48, 0.80, noise2(way * 4.2 + 30.0) * 0.6 + noise2(way * 9.7 + 60.0) * 0.4);
    tone += ray * exp(-s * 2.6) * 0.26 * smoothstep(0.05, 0.14, s) + exp(-s * s * 420.0) * 0.30 + exp(-s * 17.0) * 0.16;

    float mu = mix(dot(n, sun), 0.55, 0.45 * loose) + lift;
    vec2 c = craters(n, sun, 2.4, 0.52) + craters(SPIN * n, SPIN * sun, 4.9, 0.58) * 0.85 + craters(SPIN * SPIN * n, SPIN * SPIN * sun, 9.7, 0.62) * 0.65;
    tone += (c.x * mix(0.55, 0.20, sat(mu)) + c.y * 0.16) * (1.0 - 0.60 * sea);
    tone = max(tone, 0.04) * smoothstep(-0.06, 0.50, mu) * (0.74 + 0.26 * sat(mu));
    return mix(vec3(0.025, 0.048, 0.112), Primary.rgb * vec3(0.98, 0.97, 0.95), sat(tone));
}

// Side j of the piece with the middle home: xy = the way out through it, z = how far inside of it w lies (b = the same place, bent)
vec3 border(vec2 home, int j, vec2 w, vec2 b) {
    if (j < COUNT) {
        vec2 n = PIECE[j].xy - home;
        float len = length(n);
        n /= len;
        return vec3(n, 0.5 * len - dot(b - home, n) - 0.012);
    }
    if (j == COUNT) {
        float len = max(length(w), 0.001);
        return vec3(w / len, 1.0 - len);
    }
    return vec3(-1.0, 0.0, b.x - cut(b.y) - 0.02);
}

// The side that has burst: every piece is moved and turned back to where it was, there its shape is what lies nearest to its middle.
// rgb = colour times cover, a = cover
vec4 broken(vec2 z, float t, float pulse) {
    vec4 walls = vec4(0.0);
    vec4 top = vec4(0.0);
    float front = 2.0;
    vec3 warm = heart(z);
    float spread = 1.0 + 0.05 * sin(t * 0.125);
    for (int i = 0; i < COUNT; i++) {
        vec4 one = PIECE[i];
        float id = float(i);
        float far = sat((one.x - 0.30) / 0.65);
        vec2 at = one.xy + vec2(0.18 + 0.62 * far * sqrt(far), one.y * (0.07 + 0.50 * one.x)) * spread;
        at += 0.010 * vec2(sin(t * 0.31 + id * 2.4), cos(t * 0.27 + id * 1.7));
        vec2 o = z - at;
        if (dot(o, o) > one.w * one.w) continue;
        float turn = one.z + 0.025 * sin(t * 0.21 + id * 1.9);
        float cs = cos(turn);
        float sn = sin(turn);
        vec2 w = one.xy + vec2(o.x * cs + o.y * sn, o.y * cs - o.x * sn);
        vec2 b = crumble(w);
        // the back of a piece is seen nearer to the heart, that shows its broken sides
        vec2 pull = normalize(vec2(0.30, 0.02) - at) * (0.055 + 0.050 * far) + vec2(-0.012, -0.033);
        pull = vec2(pull.x * cs + pull.y * sn, pull.y * cs - pull.x * sn);

        // gap = how far inside the front face, lo..hi = the depths at which this pixel is inside the rock
        float gap = 9.0;
        float lo = 0.0;
        float hi = 1.0;
        vec2 side = vec2(0.0);
        vec2 seen = vec2(0.0);
        for (int j = 0; j < COUNT + 2; j++) {
            if (j == i) continue;
            vec3 k = border(one.xy, j, w, b);
            float g = dot(k.xy, pull);
            if (k.z + max(g, 0.0) < -0.006) { gap = -9.0; break; }
            if (k.z < gap) { gap = k.z; side = k.xy; }
            if (g > 0.0) {
                if (-k.z > lo * g) { lo = -k.z / g; seen = k.xy; }
            } else if (g < 0.0) hi = min(hi, -k.z / g);
        }
        if (gap < -5.0) continue;

        float face = smoothstep(-0.005, 0.005, gap);
        float solid = smoothstep(0.0, 0.12, hi - lo);
        if (face < 1.0 && solid > 0.0 && lo < front) {
            front = lo;
            vec2 n = lo > 0.0 ? seen : side;
            float vein = noise2(vec2(dot(b, vec2(-n.y, n.x)) * 24.0 + id * 9.0, lo * 2.5 + 3.0));
            n = vec2(n.x * cs - n.y * sn, n.x * sn + n.y * cs);
            float x = sat(dot(n, warm.xy) * 1.2) * warm.z * pulse * (0.35 + 0.90 * vein);
            vec3 rock = vec3(0.060, 0.070, 0.105) * (0.55 + 0.90 * vein) + hot(x);
            walls = vec4(mix(walls.rgb, rock, solid), 1.0 - (1.0 - walls.a) * (1.0 - solid));
        }
        if (face > 0.0) {
            // edges toward the light shine, the others fall into shade, those that look at the heart are burnt and glow
            vec2 sunny = vec2(SUN.x * cs + SUN.y * sn, SUN.y * cs - SUN.x * sn);
            vec2 day = vec2(dot(sunny, OUT), dot(sunny, vec2(-OUT.y, OUT.x)));
            vec2 fire = vec2(warm.x * cs + warm.y * sn, warm.y * cs - warm.x * sn);
            float x = 0.0;
            float burnt = 0.0;
            float shine = 0.0;
            for (int j = 0; j < COUNT + 2; j++) {
                if (j == i) continue;
                vec3 k = border(one.xy, j, w, b);
                float in1 = max(k.z, 0.0);
                float to = sat(dot(k.xy, fire));
                x = max(x, to * (exp(-in1 * 50.0) * 0.80 + exp(-in1 * 14.0) * 0.30));
                burnt = max(burnt, to * exp(-in1 * 8.0));
                float edge = dot(k.xy, day);
                shine += max(edge, 0.0) * exp(-in1 * 70.0) * 0.55 - max(-edge, 0.0) * exp(-in1 * 30.0) * 0.45;
            }
            x *= warm.z * pulse;
            // some lean toward the light, some away from it
            float lift = 0.14 * sin(id * 2.7 + 1.0);
            vec3 stone = ground(OUT * w.x + vec2(-OUT.y, OUT.x) * w.y, vec3(sunny, SUN.z), 1.0, lift);
            stone *= max(1.0 + shine, 0.3) * (1.0 - 0.50 * burnt * warm.z) * (0.96 + 1.3 * lift);
            stone = stone * (1.0 - 0.75 * sat(x * 1.3)) + hot(x);
            if (face >= 1.0) return vec4(stone, 1.0);
            top = vec4(stone, face);
        }
    }
    return vec4(mix(walls.rgb, top.rgb, top.a), 1.0 - (1.0 - walls.a) * (1.0 - top.a));
}

// What is left of the moon, with its glowing wound. rgb = colour times cover, a = cover
vec4 body(vec2 q, vec2 z, float pulse) {
    vec2 b = crumble(z);
    float deep = cut(b.y) - b.x;
    float thick = 0.034 + 0.030 * tooth(b.y * 4.1 + 0.30);
    float cover = smoothstep(-0.005, 0.005, deep + thick) * smoothstep(-0.006, 0.006, 1.0 - length(q));
    if (cover <= 0.0) return vec4(0.0);
    float y = z.y - 0.02;
    float heat = exp(-y * y * 4.0) * pulse;
    float face = smoothstep(-0.005, 0.005, deep);
    vec3 col = vec3(0.0);
    if (face < 1.0) {
        float vein = noise2(vec2(b.y * 24.0, deep * 18.0 + 7.0));
        col = vec3(0.060, 0.070, 0.105) * (0.55 + 0.90 * vein) + hot(heat * (0.32 + 0.85 * vein));
    }
    if (face > 0.0) {
        float x = heat * (exp(-deep * 55.0) * 0.75 + exp(-deep * 14.0) * 0.35);
        // cracks run from the break into the rock and die out
        for (int i = 0; i < CRACKS; i++) {
            vec4 k = CRACK[i];
            float s = max(deep, 0.0) / k.z;
            if (s > 1.0) continue;
            float id = float(i);
            float way = k.x + k.y * deep + 0.055 * (tooth(deep * 4.3 + id * 0.37) - tooth(id * 0.37)) + 0.014 * (tooth(deep * 11.7 + id * 0.71) - tooth(id * 0.71));
            float off = abs(b.y - way);
            if (s > 0.35) off = min(off, abs(b.y - way - k.w * (deep - 0.35 * k.z)));
            float wide = 0.008 + 0.006 * (1.0 - s);
            x += (0.35 + 0.65 * heat) * (1.0 - s) * (exp(-off * off / (wide * wide)) * 0.80 + exp(-off * 28.0) * 0.16);
        }
        vec3 stone = ground(q, SUN, 0.0, 0.0) * (1.0 - 0.60 * heat * exp(-max(deep, 0.0) * 9.0));
        col = mix(col, stone * (1.0 - 0.75 * sat(x * 1.3)) + hot(x), face);
    }
    return vec4(col * cover, cover);
}

// a small uneven rock: x = cover, y = the light that falls on it. o = way from its middle, soft = half a pixel
vec2 lump(vec2 o, float size, float seed, float soft) {
    float r = length(o);
    float rim = size * (1.0 + jag(o / max(r, 0.00001) * 1.9 + seed * 60.0).x * 0.75);
    float cover = 1.0 - smoothstep(rim - soft, rim + soft, r);
    if (cover <= 0.0) return vec2(0.0);
    // the bigger ones have broken faces, on the small ones they would only flicker
    float face = jag(o / size * 1.3 + seed * 90.0).y * smoothstep(3.0, 8.0, size / soft);
    return vec2(cover, sat(0.36 + 0.95 * dot(o, SUN.xy) / rim + 0.6 * face));
}

// the middle line of the stream of rocks (q = right, up) and how crowded it is at the distance v from that line
float bow(float x) { return 0.234 + 0.66 * x - 0.30 * x * x; }

float crowd(float x, float v) {
    float wide = mix(0.46, 0.14, smoothstep(1.0, 2.3, x));
    return exp(-v * v / (wide * wide)) * smoothstep(0.40, 0.95, x) * (1.0 - smoothstep(2.2, 3.3, x));
}

// One size of small rocks in the stream. rgb = colour times cover, a = cover
vec4 rubble(vec2 q, float scale, float amount, float least, float most, float run) {
    vec2 cell = floor(vec2(q.x - run, q.y - bow(q.x)) * scale);
    vec3 rnd = hash33(vec3(mod(cell.x, 97.0), cell.y + 50.0, scale));
    vec2 mid = (cell + 0.36 + 0.28 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / scale + vec2(run, 0.0);
    float show = smoothstep(0.0, 0.15, amount * crowd(mid.x, mid.y) - rnd.x);
    if (show <= 0.0) return vec4(0.0);
    vec2 o = q - vec2(mid.x, bow(mid.x) + mid.y);
    float size = mix(least, most, rnd.y * rnd.y) / scale * (0.5 + 0.5 * show);
    vec2 rock = lump(o, size, rnd.z, 0.0045);
    if (rock.x <= 0.0) return vec4(0.0);
    vec3 col = mix(vec3(0.035, 0.050, 0.095), Primary.rgb * 0.74, rock.y * (0.65 + 0.45 * rnd.z));
    // the side that looks at the heart is warm
    vec2 to = vec2(0.235, 0.188) - q;
    float len = length(to);
    col += Secondary.rgb * sat(dot(o, to) / (size * (len + 0.001))) * exp(-len * len * 0.9) * 0.95;
    return vec4(min(col, 1.0), 1.0) * rock.x * show;
}

// far rocks of a belt that spans the other side of the sky
vec4 pebbles(vec3 d, vec3 q, float n, float amount, float size) {
    vec2 cell = floor((q.xy * 0.5 + 0.5) * n);
    vec3 rnd = hash33(vec3(cell + 5.0, q.z * 41.0 + n));
    vec3 mid = uncube(vec3((cell + 0.34 + 0.32 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / n * 2.0 - 1.0, q.z));
    float off = dot(mid, BELT);
    float show = smoothstep(0.0, 0.15, amount * exp(-off * off * 420.0) - rnd.x);
    if (show <= 0.0) return vec4(0.0);
    vec3 right = normalize(vec3(-mid.z, 0.0, mid.x));
    vec2 rock = lump(vec2(dot(d, right), dot(d, cross(right, mid))), size * (0.45 + 0.55 * rnd.y * rnd.y), rnd.z, 0.0008);
    return vec4(mix(vec3(0.030, 0.050, 0.110), Primary.rgb * 0.70, rock.y * (0.55 + 0.45 * rnd.z)), 1.0) * rock.x * show;
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.039, 0.094, 0.220), vec3(0.012, 0.027, 0.086));

    if (d.y > -0.08 && power > 0.0) {
        vec3 sky = col;
        float c = dot(d, MOON);
        float near = smoothstep(0.30, 0.60, c);
        float pulse = 1.0 + 0.08 * sin(t * 0.785);
        vec3 right = normalize(vec3(-MOON.z, 0.0, MOON.x));
        vec2 q = vec2(dot(d, right), dot(d, cross(right, MOON))) / SIZE;
        vec2 z = vec2(dot(q, OUT), dot(q, vec2(-OUT.y, OUT.x)));
        float trail = near > 0.0 ? crowd(q.x, q.y - bow(q.x)) : 0.0;

        // solid things from front to back: the pieces, the body, the small rocks
        vec4 solid = vec4(0.0);
        if (near > 0.0) {
            if (z.x > 0.2 && z.x < 2.0 && abs(z.y) < 1.35) solid = broken(z, t, pulse);
            if (solid.a < 0.99 && dot(q, q) < 1.02) solid += (1.0 - solid.a) * body(q, z, pulse);
            if (solid.a < 0.99 && trail > 0.004) {
                solid += (1.0 - solid.a) * rubble(q, 2.8, 0.60, 0.075, 0.165, t * 0.0082);
                solid += (1.0 - solid.a) * rubble(q, 5.2, 0.62, 0.075, 0.165, t * 0.0074);
                solid += (1.0 - solid.a) * rubble(q, 10.0, 0.66, 0.080, 0.165, t * 0.0065);
                solid += (1.0 - solid.a) * rubble(q, 19.0, 0.62, 0.110, 0.165, t * 0.0055);
            }
        }

        if (solid.a < 0.995) {
            // blue gas, brighter along a river of stars that climbs left of the moon and passes high behind you
            vec3 light = vec3(0.0);
            vec3 g = d * 2.2 + 0.30 * sin(d.yzx * 4.1 + vec3(1.0, 4.0, 2.0)) + vec3(21.0, t * 0.005, 5.0);
            float off = dot(d, RIVER) + 0.05 * sin(g.x * 2.0);
            float river = exp(-off * off * 14.0);
            float neb = fbm(g, 4);
            float fine = fbm(g * 2.7 + 33.0, 3);
            float still = noise3(d * 1.9 + 7.0);
            vec3 gas = mix(vec3(0.040, 0.105, 0.275), vec3(0.120, 0.110, 0.300), smoothstep(0.35, 0.68, still));
            light += gas * smoothstep(0.32, 0.80, neb) * (0.25 + 0.85 * river) * (0.45 + 0.95 * fine) * (1.0 - 0.60 * river * smoothstep(0.50, 0.68, fine));

            // the number of stars follows only what stands still, with the moving gas they would switch on and off
            vec3 cq = cube(d);
            vec3 star = starDust(d, cq, 230.0, 0.18 + 0.60 * river * still, 0.00108, 4.0, 0.0) * 0.75;
            star += starDust(d, cq, 88.0, 0.22 + 0.12 * river, 0.00145, 5.0, 0.30) * 1.25;
            star += starBright(d, cq, 15.0, 0.20);
            light += star * smoothstep(0.0, 0.18, d.y);

            float glow = 0.0;
            if (near > 0.0) {
                // the shine of what is left of the moon: strong on its day side, weak below its night side and between the pieces.
                // Then dust along the stream
                float out1 = length(vec2(max(length(q) - 1.0, 0.0), max(z.x - 0.2, 0.0) * 0.6));
                float day = 0.60 + 0.40 * dot(q, vec2(-0.30, 0.954)) / max(length(q), 0.6);
                light += Primary.rgb * vec3(0.30, 0.50, 0.95) * (exp(-out1 * 2.6) * 0.12 + exp(-out1 * 0.8) * 0.10) * day * near;
                if (trail > 0.004) light += Primary.rgb * vec3(0.36, 0.52, 0.86) * trail * (0.02 + 0.11 * noise2(vec2(q.x * 3.0 - t * 0.012, (q.y - bow(q.x)) * 7.0 + 20.0)));
                // the heart, and the soft shafts of light that leave it between the pieces
                vec2 fan = z - vec2(0.30, 0.02);
                float len = max(length(fan), 0.01);
                vec2 p = fan / vec2(0.17, 0.60);
                glow = 1.05 * exp(-dot(p, p) * 0.9) + 0.45 * exp(-len * len * 3.0);
                fan /= len;
                if (len < 3.0 && fan.x > -0.1) {
                    float ray = noise2(fan * 4.5 + vec2(20.0, t * 0.020)) * 0.6 + noise2(fan * 11.0 + vec2(60.0, -t * 0.030)) * 0.4;
                    glow += smoothstep(0.40, 0.78, ray) * exp(-len * 1.6) * smoothstep(-0.1, 0.5, fan.x) * smoothstep(0.1, 0.45, len) * (1.0 - smoothstep(2.0, 3.0, len)) * 0.65;
                }
                glow *= pulse;
            }
            light = 1.0 - exp(-light * 1.3);
            sky += light * (1.0 - sky);

            // the belt of far rocks behind you, with a breath of dust
            float lane = dot(d, BELT);
            if (abs(lane) < 0.16) {
                float haze = exp(-lane * lane * 420.0) * smoothstep(0.03, 0.25, d.y);
                sky += Primary.rgb * vec3(0.30, 0.42, 0.70) * haze * (0.05 + 0.16 * noise3(d * vec3(9.0) + 3.0)) * (1.0 - sky);
                vec4 rock = pebbles(d, cq, 34.0, 0.50, 0.0060);
                rock += (1.0 - rock.a) * pebbles(d, cq, 82.0, 0.52, 0.0027);
                rock *= smoothstep(0.02, 0.16, d.y);
                sky = sky * (1.0 - rock.a) + rock.rgb;
            }
            // the heart, seen through the gaps. It hides the blue of the night, so that its light stays orange and does not turn violet
            if (glow > 0.002) sky = sky * exp(-glow * 3.2) + hot(glow);
            sky = sky * (1.0 - solid.a) + solid.rgb;
        } else {
            sky = solid.rgb;
        }

        // its warm light in front of everything
        if (near > 0.0) {
            float len = length(z - vec2(0.30, clamp(z.y, -0.40, 0.44)));
            sky += Secondary.rgb * vec3(1.0, 0.76, 0.66) * (exp(-len * 6.5) * 0.22 + exp(-len * 1.9) * 0.07) * pulse * near * (1.0 - sky);
        }
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-max(d.y, 0.0) * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
