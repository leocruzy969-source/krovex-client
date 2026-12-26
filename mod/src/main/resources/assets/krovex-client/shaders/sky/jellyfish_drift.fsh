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
    float halo = (exp(-off * 360.0) * 0.42 + exp(-off * 110.0) * 0.085) * big * smoothstep(0.42, 0.10, far);
    return (vec3(shine) * mix(vec3(1.0), starTint(rnd.z), 0.35) + starTint(rnd.z) * halo) * wave;
}

// Jellyfish Drift: the night sky is an ocean. Glassy jellyfish as big as clouds hang between the stars, pulse slowly and trail long waving
// threads of light. Every bell is a true round dome: the view ray meets its front and its back wall, so ribs, rim and opening fit together.

const vec3 LAMP = vec3(0.0650, 0.9272, 0.3689);

vec3 gLight;
float gSeen;

// where the jellyfish hang: direction and half the width of the bell in radians; the small far ones first, the big near one last
vec4 place(int i) {
    if (i == 0) return vec4(0.61895, 0.71934, 0.31537, 0.045);
    if (i == 1) return vec4(-0.56244, 0.40674, 0.71989, 0.055);
    if (i == 2) return vec4(0.37440, 0.39073, 0.84092, 0.060);
    if (i == 3) return vec4(0.01952, 0.82904, -0.55885, 0.060);
    if (i == 4) return vec4(-0.84874, 0.46947, -0.24338, 0.070);
    if (i == 5) return vec4(0.87210, 0.43837, 0.21744, 0.075);
    if (i == 6) return vec4(-0.48515, 0.61566, -0.62096, 0.085);
    if (i == 7) return vec4(-0.12905, 0.66913, 0.73185, 0.095);
    if (i == 8) return vec4(0.62325, 0.54464, -0.56118, 0.105);
    if (i == 9) return vec4(-0.61470, 0.76604, 0.18793, 0.120);
    return vec4(0.56472, 0.60182, 0.56472, 0.150);
}

// x = colour (0 = first, 1 = second), y = how far one looks up into the bell, z = how it leans, both in radians
vec3 look(int i) {
    if (i == 0) return vec3(0.90, 0.36, -0.18);
    if (i == 1) return vec3(0.10, 0.22, 0.22);
    if (i == 2) return vec3(0.42, 0.25, -0.24);
    if (i == 3) return vec3(0.82, 0.42, 0.15);
    if (i == 4) return vec3(0.95, 0.24, -0.15);
    if (i == 5) return vec3(0.88, 0.27, 0.24);
    if (i == 6) return vec3(0.08, 0.32, -0.20);
    if (i == 7) return vec3(0.68, 0.34, 0.12);
    if (i == 8) return vec3(0.34, 0.28, -0.12);
    if (i == 9) return vec3(0.02, 0.38, 0.10);
    return vec3(0.05, 0.30, -0.08);
}

// how far a bell is squeezed 0..1 over one beat: quickly together, slowly open again
float squeeze(float x) {
    x = fract(x);
    return x < 0.28 ? smoothstep(0.0, 0.28, x) : 1.0 - smoothstep(0.28, 1.0, x);
}

// (cos, sin) of twice the angle: patterns that repeat around the bell without a seam
vec2 twice(vec2 z) { return vec2(z.x * z.x - z.y * z.y, 2.0 * z.x * z.y); }

// One jellyfish. mid = the middle of its bell, size = half the width of the bell; all lengths in here are in that unit
void jelly(vec3 d, vec3 mid, float size, int i, float t) {
    vec3 side = normalize(vec3(-mid.z, 0.0, mid.x));
    vec2 q = vec2(dot(d, side), dot(d, cross(side, mid))) / (size * dot(d, mid));
    vec3 form = look(i);
    float own = fract(float(i) * 0.618 + 0.17);

    // a slow beat of its own: the bell squeezes, gains a little height and sinks again
    float beat = fract(t / (5.4 + 2.4 * own) + own * 9.0 + 0.6);
    float s = squeeze(beat);
    q -= vec2(0.16 * sin(t * 0.13 + own * 20.0), 0.12 * sin(t * 0.17 + own * 40.0) - 0.08 * cos((beat - 0.1) * TAU));
    float lean = form.z + 0.07 * sin(t * 0.11 + own * 30.0);
    q = vec2(q.x * cos(lean) + q.y * sin(lean), q.y * cos(lean) - q.x * sin(lean));
    if (abs(q.x) > 2.0 || q.y > 2.0 || q.y < -3.6) return;

    vec3 glass = i == 0 ? vec3(1.0, 0.85, 0.58) : mix(Primary.rgb, Secondary.rgb, form.x);
    vec3 heart = form.x < 0.5 ? Secondary.rgb : Primary.rgb;
    vec3 deep = glass * glass;
    vec3 pale = mix(glass, vec3(1.0), 0.45);
    float px = 0.0013 / size;
    float fine = smoothstep(0.045, 0.10, size);
    float solid = 0.0;
    vec3 light = vec3(0.0);

    // the bell: a dome of glass, open below, seen from a little underneath
    float wide = 1.0 - 0.17 * s;
    float high = 0.74 + 0.16 * own + 0.12 * s;
    float n = sin(form.y);
    float c = cos(form.y);
    float cut = 0.13 + 0.10 * s;
    vec2 e = q / vec2(wide, sqrt(high * high * c * c + wide * wide * n * n));
    float r2 = dot(e, e);
    if (r2 < 1.0) {
        float f = sqrt(1.0 - r2);
        float a = n * n / (high * high) + c * c / (wide * wide);
        float go = f / sqrt(a);
        float at = q.y * n * c * (1.0 / (high * high) - 1.0 / (wide * wide)) / a;
        // where the ray goes in and out, in the space of the bell (y = its axis, z = toward us)
        vec3 p1 = vec3(q.x, q.y * c - (at + go) * n, q.y * n + (at + go) * c);
        vec3 p2 = vec3(q.x, q.y * c - (at - go) * n, q.y * n + (at - go) * c);
        vec2 z1 = vec2(p1.z, p1.x) / max(length(p1.xz), 0.001);
        vec2 z2 = vec2(p2.z, p2.x) / max(length(p2.xz), 0.001);
        vec2 m1 = twice(twice(twice(z1)));
        vec2 m2 = twice(twice(twice(z2)));
        // height over the rim, which hangs in sixteen small round lobes
        float h1 = p1.y + cut + 0.055 * abs(m1.y);
        float h2 = p2.y + cut + 0.055 * abs(m2.y);
        float soft = 0.012 + 0.8 * px;
        float on1 = smoothstep(-soft, soft, h1);
        float on2 = smoothstep(-soft, soft, h2);
        float edge = smoothstep(1.0, 1.0 - 2.5 * px, r2);
        float walls = 0.55 * on1 + 0.45 * on2;
        solid = max(on1, on2) * edge;

        // thin glass: the light gathers where one looks along the wall; a second, fainter skin inside
        float shell = (f - sqrt(max(0.885 - r2, 0.0))) * 2.95;
        vec2 e2 = (e + vec2(0.0, 0.05)) / 0.80;
        float r3 = dot(e2, e2);
        float skin = (sqrt(max(1.0 - r3, 0.0)) - sqrt(max(0.80 - r3, 0.0))) * 2.24;
        light += glass * shell * sqrt(shell) * walls * edge * 1.05;
        light += mix(glass, heart, 0.35) * skin * skin * on1 * on2 * 0.13;

        // the body: clouded glass, fine ribs, wide soft marks that rise from the rim, more light toward the rim
        float grain = noise3(p1 * 2.7 + own * 60.0) * 0.6 + noise3(p2 * 6.0 + own * 90.0) * 0.4;
        float rise1 = h1 / (high + cut);
        float rise2 = h2 / (high + cut);
        float ribs = exp(-m1.y * m1.y * 14.0) * on1 * smoothstep(0.95, 0.70, rise1) + 0.5 * exp(-m2.y * m2.y * 14.0) * on2 * smoothstep(0.95, 0.70, rise2);
        float marks = smoothstep(0.30, 0.75, 0.60 + 0.5 * m1.x - 0.85 * rise1) * on1 + 0.6 * smoothstep(0.30, 0.75, 0.60 + 0.5 * m2.x - 0.85 * rise2) * on2;
        float low = exp(-max(h1, 0.0) * 5.0) * on1 + 0.7 * exp(-max(h2, 0.0) * 5.0) * on2;
        light += deep * walls * edge * (0.01 + 0.08 * grain);
        light += glass * ribs * smoothstep(0.0, 0.35, f) * 0.10;
        light += heart * marks * edge * 0.09;
        light += mix(glass, heart, 0.40) * low * edge * 0.13;
        // looking into the opening one sees the light inside
        light += mix(glass, heart, 0.60) * on2 * (1.0 - on1) * edge * 0.12;

        // the rim, with a row of tiny lamps above it
        float hem = exp(-h1 * h1 * 800.0) + 0.65 * exp(-h2 * h2 * 800.0);
        light += pale * hem * edge * 0.42;
        if (fine > 0.0) {
            vec2 b1 = twice(twice(m1));
            vec2 b2 = twice(twice(m2));
            float y1 = h1 - 0.085;
            float y2 = h2 - 0.085;
            float lamps = smoothstep(0.30, 0.95, b1.x) * exp(-y1 * y1 * 1700.0) * smoothstep(0.10, 0.50, z1.x);
            lamps += 0.6 * smoothstep(0.30, 0.95, b2.x) * exp(-y2 * y2 * 1700.0) * smoothstep(0.10, 0.50, -z2.x);
            light += pale * lamps * fine * 0.45;
        }

        // the four-leaf organ lies flat in the middle, a warm heart of light around it
        float beatLight = 0.85 + 0.35 * s;
        light += heart * exp(-(q.x * q.x + (q.y - 0.20) * (q.y - 0.20) * 1.5) * 5.0) * 0.10 * beatLight * edge;
        vec2 o = vec2(q.x, (q.y - 0.36 * high * c) / n);
        if (dot(o, o) < 0.65) {
            float ca = cos(0.35 + own);
            float sa = sin(0.35 + own);
            vec2 g = vec2(o.x * ca + o.y * sa, o.y * ca - o.x * sa);
            vec2 b = abs(g) - 0.25;
            float l = max(length(b), 0.001);
            vec2 w = b / l;
            // the rings are seen at a slant: divide by the slope, so the line is equally thick everywhere
            vec2 w2 = w * sign(g);
            float slant = max(length(vec2(w2.x * ca - w2.y * sa, (w2.x * sa + w2.y * ca) / n)), 0.1);
            float line = max(0.017, 1.1 * px);
            float off = abs(l - 0.17) / slant / line;
            float leaf = exp(-off * off) * (1.0 - 0.75 * smoothstep(0.35, 0.95, -dot(w, vec2(0.7071))));
            light += heart * (leaf * 0.58 + smoothstep(0.18, 0.02, l) * 0.15) * beatLight;
        }

        // a soft gleam on the upper right, where the light comes from
        vec3 face = normalize(vec3(p1.x / (wide * wide), p1.y / (high * high), p1.z / (wide * wide)));
        float gleam = max(dot(face, vec3(0.399, 0.619, 0.677)), 0.0);
        light += vec3(0.86, 0.95, 1.0) * on1 * edge * (pow(gleam, 60.0) * 0.34 + pow(gleam, 5.0) * 0.045);
    }

    // its light in the water around it
    float far = length(q - vec2(0.0, 0.15));
    light += deep * 0.12 * (1.0 - 0.6 * solid) * exp(-max(far - 0.85, 0.0) * 2.8) * smoothstep(2.0, 1.2, far);

    // four frilly arms from the middle, half see-through, their torn hems brighter
    float hang = 0.10 - q.y;
    float arms = 0.0;
    if (hang > 0.0 && hang < 2.2 && abs(q.x) < 1.0) {
        for (int j = 0; j < 4; j++) {
            float k = float(j);
            float reach = 1.5 + 0.6 * fract(own * 5.0 + k * 0.43);
            float u = hang / reach;
            if (u > 1.0) continue;
            float wave = hang * 1.9 - t * 0.42 + own * 40.0 + k * 0.8;
            float x = (k - 1.5) * (0.075 + 0.085 * hang) + 0.085 * hang * sin(wave);
            float broad = 0.105 * (1.0 - 0.62 * u) * (0.72 + 0.28 * sin(hang * 6.5 + k * 2.1 - t * 0.35));
            float v = (q.x - x) / broad;
            if (abs(v) > 2.25) continue;
            float fold = noise3(vec3(v * 1.3 + k * 7.0, hang * 5.0 - t * 0.22, own * 50.0 + k * 3.0));
            float lace = noise3(vec3(v * 3.0 + 5.0, hang * 13.0 - t * 0.30, own * 70.0 + k * 9.0));
            float z = abs(v) + (fold - 0.5) * 1.35 + (lace - 0.5) * 0.75 * fine;
            float cloth = smoothstep(1.05, 0.45, z);
            float thin = max(0.16, 0.9 * px / broad);
            float hem = exp(-(z - 0.78) * (z - 0.78) / (thin * thin));
            float fade = (1.0 - u * u) * smoothstep(0.0, 0.22, hang);
            arms += (cloth * (0.10 + 0.34 * fold) + hem * 0.48) * fade;
            solid = max(solid, cloth * fade * 0.9);
        }
    }
    light += mix(heart, heart * heart, 0.25) * arms;

    // fine threads from the rim; the lower a part hangs, the later it follows the beat
    int count = size > 0.10 ? 13 : 9;
    float rim = wide * sqrt(1.0 - cut * cut / (high * high));
    float threads = 0.0;
    for (int j = 0; j < 13; j++) {
        if (j >= count) break;
        float k = float(j);
        float a = (k + 0.5 + 0.35 * sin(k * 5.1 + own * 9.0)) * TAU / float(count);
        float down = rim * cos(a) * n - cut * c - q.y;
        float reach = 1.9 + 1.2 * fract(k * 0.71 + own * 3.0);
        if (down < 0.0 || down > reach) continue;
        float u = down / reach;
        float root = sin(a) * rim / wide * (1.0 - 0.17 * squeeze(beat - down * 0.22)) * (1.0 - 0.10 * down);
        float amp = 0.09 * down;
        float thin = max(0.0120 - 0.0055 * u, 0.95 * px);
        if (abs(q.x - root) > amp * 1.4 + thin * 18.0) continue;
        float wave = down * 2.2 - t * 0.55 + own * 40.0 + root * 0.8 + 0.6 * sin(k * 3.7);
        float x = root + amp * (sin(wave) + 0.35 * sin(wave * 2.1 + k));
        float slope = 0.09 * sin(wave) + amp * (2.2 * cos(wave) + 1.6 * cos(wave * 2.1 + k));
        float off2 = (q.x - x) * (q.x - x) / (1.0 + slope * slope);
        float line = exp(-off2 / (thin * thin)) * 0.46 + exp(-off2 / (thin * thin * 34.0)) * 0.10;
        // tiny beads on it, and a light that runs down after each beat
        float bead = (fract(down * 5.3 + k * 0.37) - 0.5) / 5.3;
        line += exp(-(off2 + bead * bead) / (thin * thin * 5.0)) * 0.50 * fine;
        float run = down + 0.6 - fract(beat + 0.15) * (reach + 1.2);
        threads += line * (1.0 - u) * (0.80 + 1.1 * exp(-run * run * 16.0)) * smoothstep(0.0, 0.05, down) * sqrt(0.012 / max(thin, 0.012));
    }
    light += mix(glass, vec3(1.0), 0.25) * threads;

    light *= 0.66 + 0.34 * smoothstep(0.045, 0.12, size);
    // what is behind shows through a little darker
    gLight = gLight * (1.0 - 0.50 * solid) + light;
    gSeen *= 1.0 - 0.42 * solid;
}

// sparks of plankton that rise slowly, round and faded out before their cell ends. x = light, y = a random number for the colour
vec2 plankton(vec3 d, float scale, float rise, float share, float tight) {
    vec3 p = d * scale;
    p.y -= mod(rise, 1024.0);
    vec3 cell = floor(p);
    vec3 id = mod(cell, 1024.0);
    vec3 rnd = hash33(id + 5.0);
    if (rnd.x > share) return vec2(0.0);
    vec3 off = p - cell - 0.3 - 0.4 * hash33(id + 19.7);
    float shine = max(exp(-dot(off, off) * tight) - 0.02, 0.0);
    return vec2(shine * (0.60 + 0.40 * sin(Clock.x * (0.8 + 1.4 * rnd.z) + rnd.y * 40.0)), rnd.y);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.5;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.043, 0.122, 0.298), vec3(0.020, 0.039, 0.149));
    if (d.y > -0.08 && power > 0.0) {
        vec3 sky = col;
        float up = max(d.y, 0.0);
        float clear = smoothstep(0.0, 0.2, d.y);
        float to = dot(d, LAMP);
        vec3 water = mix(vec3(0.10, 0.34, 0.85), Primary.rgb, 0.30);

        // the water: slow clouds of deeper and more violet blue
        vec3 w = d * vec3(1.8, 2.6, 1.8) + vec3(t * 0.006, -t * 0.005, 4.0);
        float murk = noise3(w) * 0.64 + noise3(w * 2.3 + 9.0) * 0.36;
        sky = mix(sky, sky * vec3(1.9, 0.72, 1.15), smoothstep(0.42, 0.78, murk) * 0.8 * clear);
        sky *= 1.0 + (murk - 0.5) * 0.5 * clear;

        // stars far above the surface
        vec3 cq = cube(d);
        gLight = starDust(d, cq, 210.0, 0.22, 0.00110, 5.0, 0.0) * 0.65;
        gLight += starDust(d, cq, 84.0, 0.22, 0.00145, 5.5, 0.35) * 1.15;
        gLight += starBright(d, cq, 14.0, 0.15) * 0.9;
        gLight *= clear;

        // light from above: a wide glow and soft slanted beams that all come from one place up on the right
        gLight += water * exp((to - 1.0) * 5.0) * 0.09;
        float reach = smoothstep(0.97, 0.78, to) * exp((to - 1.0) * 1.6) * smoothstep(0.02, 0.30, d.y);
        if (reach > 0.01) {
            vec3 e1 = normalize(vec3(-LAMP.z, 0.0, LAMP.x));
            vec2 fan = vec2(dot(d, e1), dot(d, cross(LAMP, e1)));
            fan /= max(length(fan), 0.02);
            float ray = noise3(vec3(fan * 2.6, 5.0 + t * 0.020)) * 0.55 + noise3(vec3(fan * 6.5, 25.0 - t * 0.030)) * 0.30 + noise3(vec3(fan * 15.0, 45.0 + t * 0.040)) * 0.15;
            gLight += water * smoothstep(0.42, 0.80, ray) * reach * 0.22;
        }

        // a faint moving net of light high up
        float high = smoothstep(0.30, 0.85, d.y);
        if (high > 0.0) {
            vec2 p = d.xz / (d.y + 0.30) * 5.0;
            float a = noise3(vec3(p + t * vec2(0.040, 0.025), t * 0.10));
            float b = noise3(vec3(p.yx * 1.9 - t * vec2(0.030, 0.045), 30.0 + t * 0.13));
            float net = 1.0 - abs(a * 1.3 + b * 0.7 - 1.0);
            net *= net;
            net *= net;
            gLight += water * net * net * high * 0.15;
        }

        // the jellyfish, far to near
        gSeen = 1.0;
        for (int i = 0; i < 11; i++) {
            vec4 at = place(i);
            if (dot(d, at.xyz) > 1.0 - 8.0 * at.w * at.w) jelly(d, at.xyz, at.w, i, t);
        }

        // plankton: tiny sparks, and a few close ones out of focus
        vec2 a = plankton(d, 38.0, t * 0.22, 0.30, 70.0);
        vec2 b = plankton(d, 14.0, t * 0.07, 0.24, 45.0);
        gLight += mix(mix(Primary.rgb, vec3(0.85, 1.0, 0.90), a.y), Secondary.rgb, step(0.76, a.y)) * a.x * clear * 0.60;
        gLight += water * b.x * clear * 0.09;

        gLight = 1.0 - exp(-gLight * 1.3);
        sky *= gSeen;
        sky += gLight * (1.0 - sky);
        sky = mix(sky, Horizon.rgb, 0.8 * exp(-up * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
