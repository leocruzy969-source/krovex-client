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

// Galaxy: a grand spiral hangs in front of you, seen at a slant. Its disc is a real plane in space that the view ray meets.
// Warm old stars in the middle, blue arms with young star clusters and small pink gas clouds, dust lanes on the inner side of the arms.

const vec3 MAIN = vec3(0.6402, 0.6133, 0.4625);

// light of the disc at place q (1 = its edge), hide = how much of the sky behind it covers
vec3 spiral(vec2 q, float turn, out float hide, out float dustOut) {
    hide = 0.0;
    dustOut = 0.0;
    float r = length(q);
    if (r > 1.45) return vec3(0.0);
    float cs = cos(turn);
    float sn = sin(turn);
    vec2 g = vec2(q.x * cs - q.y * sn, q.x * sn + q.y * cs);
    float rr = max(r, 0.015);
    float lr = log(rr);
    // the plane bends a little, so no arm is a perfect curve
    vec2 bend = vec2(noise2(g * 3.1 + 11.0), noise2(g * 3.1 + 51.0)) - 0.5;
    float wind = lr * 2.75 + (bend.x + bend.y * 0.6) * 0.85 * smoothstep(0.05, 0.4, r);
    float ca = cos(wind);
    float sa = sin(wind);
    vec2 w = vec2(g.x * ca - g.y * sa, g.x * sa + g.y * ca) / rr;
    // noise along the arms (long feathers) and noise in the plane (clouds of stars)
    float a1 = noise3(vec3(w * 2.3, lr * 3.4 + 4.0));
    float a2 = noise3(vec3(w * 5.2, lr * 7.5 + 24.0));
    float a3 = noise3(vec3(w * 11.0, lr * 15.0 + 44.0));
    float a4 = noise3(vec3(w * 23.0, lr * 31.0 + 64.0));
    float p1 = noise2(g * 9.0 + 130.0);
    float p2 = noise2(g * 21.0 + 30.0);
    float p3 = noise2(g * 47.0 + 70.0);
    float p4 = noise2(g * 103.0 + 17.0);
    float cloud = a1 * 0.24 + a2 * 0.24 + p1 * 0.16 + p2 * 0.15 + p3 * 0.12 + p4 * 0.09;

    float c2 = w.x * w.x - w.y * w.y;
    float s2 = 2.0 * w.x * w.y;
    float c4 = c2 * c2 - s2 * s2;
    float main2 = exp((c2 - 1.0) * 2.3);
    float side = exp((c4 - 1.0) * 1.7) * smoothstep(0.24, 0.55, r) * 0.42;
    float arm = main2 + side * (1.0 - main2);
    // the inner edge of an arm is where the gas piles up
    float cEdge = c2 * 0.55 + s2 * 0.835;
    float edge = exp((cEdge - 1.0) * 7.0);

    float rim = smoothstep(1.18, 0.55, r + (a1 - 0.5) * 0.40 + (p1 - 0.5) * 0.20);
    float disc = exp(-r * 5.2);
    float young = (arm + 0.10) * exp(-r * 1.20) * smoothstep(0.05, 0.28, r) * rim;

    vec3 old = Primary.rgb * vec3(1.0, 0.90, 0.80);
    vec3 col = old * vec3(1.0, 0.88, 0.70) * disc * (0.50 + 0.35 * cloud) * rim;
    col += mix(vec3(0.34, 0.44, 0.95), old, exp(-r * 5.0)) * exp(-r * 2.0) * rim * 0.12;
    float lump = smoothstep(0.28, 0.76, cloud);
    vec3 blue = mix(vec3(0.20, 0.36, 1.0), vec3(0.46, 0.62, 1.0), lump);
    blue = mix(blue, vec3(0.62, 0.50, 1.0), smoothstep(0.45, 0.75, bend.x + 0.5) * 0.45);
    col += blue * young * (0.50 + 1.50 * lump * lump);
    // clusters of young stars: small bright grains
    float group = smoothstep(0.42, 0.78, p2 * 0.5 + a2 * 0.5);
    for (int i = 0; i < 2; i++) {
        vec2 k = i == 0 ? vec2(g.x * 0.80 + g.y * 0.60, g.y * 0.80 - g.x * 0.60) * 60.0 : vec2(g.x * 0.29 - g.y * 0.957, g.y * 0.29 + g.x * 0.957) * 122.0;
        vec2 kc = floor(k);
        float kr = hash2(kc + 9.0);
        vec2 o = k - kc - 0.17 - 0.66 * vec2(fract(kr * 57.31), fract(kr * 191.17));
        float l2 = dot(o, o);
        float big = fract(kr * 37.7);
        col += mix(vec3(0.60, 0.78, 1.0), vec3(1.0, 0.96, 0.92), fract(kr * 11.3)) * exp(-l2 * 75.0) * big * big * big * group * young * (i == 0 ? 8.5 : 5.0);
    }

    // dust: thin dark threads that follow the arms, thick on their inner edge
    float th1 = 1.0 - abs(a2 * 2.0 - 1.0);
    float th2 = 1.0 - abs(a3 * 2.0 - 1.0);
    float th3 = 1.0 - abs(a4 * 2.0 - 1.0);
    float thread = th1 * 0.46 + th2 * 0.36 + mix(0.5, th3, smoothstep(0.10, 0.45, r)) * 0.18;
    thread = mix(thread, thread * 0.55 + (1.0 - abs(p2 * 2.0 - 1.0)) * 0.28 + p1 * 0.14, smoothstep(0.35, 0.85, r) * 0.75);
    float zone = smoothstep(0.045, 0.12, r) * smoothstep(1.05, 0.50, r);
    float dust = (edge * (0.35 + 1.25 * smoothstep(0.30, 0.78, thread)) + smoothstep(0.60, 0.92, thread) * 0.60 * (0.25 + arm)) * zone;
    dustOut = dust;
    col *= exp(-dust * vec3(1.35, 1.75, 2.15));

    // small pink gas clouds strung along the dust edge
    vec2 h = g * 19.0;
    vec2 hc = floor(h);
    float hr = hash2(hc + 5.0);
    float want = edge * 0.55 + main2 * 0.28;
    want = smoothstep(hr, hr + 0.10, want * 0.66 * rim) * smoothstep(0.14, 0.20, r);
    if (want > 0.0) {
        vec2 f = h - hc;
        want *= smoothstep(0.0, 0.16, min(min(f.x, f.y), min(1.0 - f.x, 1.0 - f.y)));
        vec2 o = f - 0.35 - 0.3 * vec2(fract(hr * 57.31), fract(hr * 191.17));
        float sz = 0.5 + 0.5 * fract(hr * 37.7);
        float l = length(o + (vec2(p3, p2) - 0.5) * 0.22);
        col += (vec3(1.0, 0.24, 0.42) * exp(-l * l * 30.0 / sz) * (0.55 + 0.9 * p3) + vec3(1.0, 0.72, 0.80) * exp(-l * l * 300.0) * 0.8) * exp(-r * 0.9) * 0.95 * sz * want;
    }
    hide = sat(disc * 1.2 + young * (0.3 + lump) * 0.9 + dust * exp(-r * 1.5) * 0.8);
    return col;
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y * 1.1, Horizon.rgb, vec3(0.014, 0.019, 0.056), vec3(0.005, 0.007, 0.024));
    if (d.y > -0.06 && power > 0.0) {
        vec3 light = vec3(0.0);
        float hide = 0.0;
        // very faint coloured gas behind everything
        vec3 gp = d * 2.3 + vec3(4.0, t * 0.005, 0.0);
        float n = fbm(gp + (vec3(noise3(gp * 1.2 + 9.0), noise3(gp * 1.2 + 39.0), 0.5) - 0.5) * 1.6, 4);
        float m = noise3(d * 1.7 + 40.0);
        float veil = smoothstep(0.42, 0.86, n);
        light += mix(vec3(0.030, 0.060, 0.170), vec3(0.120, 0.045, 0.145), smoothstep(0.35, 0.72, m)) * veil * 0.95;

        // the big one
        vec3 e1 = normalize(vec3(-MAIN.z, 0.0, MAIN.x));
        vec3 e2 = cross(e1, MAIN);
        vec3 lean = normalize(e2 * 0.86 + e1 * 0.40);
        vec3 up = normalize(lean * 0.80 - MAIN * 0.60);
        vec3 ex = normalize(cross(up, MAIN));
        vec3 ez = cross(ex, up);
        const float FAR = 1.42;
        float down = dot(d, up);
        float c = dot(d, MAIN);
        if (c > 0.35) {
            float turn = -t * 0.016;
            float hitAt = dot(MAIN * FAR, up) / (abs(down) < 0.0001 ? 0.0001 : down);
            float dust = 0.0;
            vec3 disc = vec3(0.0);
            if (hitAt > 0.0 && hitAt < 6.0) {
                vec3 hit = d * hitAt - MAIN * FAR;
                disc = spiral(vec2(dot(hit, ex), dot(hit, ez)), turn, hide, dust);
            }
            // the ball of old stars in the middle stands out of the disc, half of it behind the dust
            vec3 near = d * (c * FAR) - MAIN * FAR;
            float h = dot(near, up);
            float b = sqrt(max(dot(near, near) - h * h, 0.0) + h * h * 1.9);
            vec3 ball = vec3(1.0, 0.70, 0.38) * (exp(-b * 11.0) * 1.7 + exp(-b * 4.4) * 0.13) + vec3(1.0, 0.90, 0.72) * (exp(-b * 34.0) * 2.4 + exp(-b * b * 1500.0) * 1.5);
            light += disc * 1.95 + ball * mix(1.0, exp(-dust * 1.3), 0.55);
            hide = max(hide, sat(exp(-b * 8.0) * 1.6));
            // soft light around the whole disc
            light += vec3(0.16, 0.20, 0.42) * exp(-b * 2.6) * 0.30;
        }

        // the one seen from the edge, on the other side
        vec3 c2 = normalize(vec3(-0.80, 0.47, -0.42));
        if (dot(d, c2) > 0.88) {
            vec3 f1 = normalize(vec3(-c2.z, 0.0, c2.x));
            vec3 f2 = cross(f1, c2);
            vec2 q = vec2(dot(d, f1), dot(d, f2)) / dot(d, c2);
            q = vec2(q.x * 0.91 - q.y * 0.42, q.x * 0.42 + q.y * 0.91);
            float nn = fbm(vec3(q.x * 26.0, q.y * 70.0, 5.0), 4);
            float x = abs(q.x);
            float thin = exp(-abs(q.y) * (62.0 + x * 60.0)) * smoothstep(0.38, 0.10, x + (nn - 0.5) * 0.12) * exp(-x * 2.6);
            float bulb = exp(-length(q * vec2(1.0, 1.75)) * 19.0);
            float lane = exp(-pow(abs(q.y + 0.004 + (nn - 0.5) * 0.012) * 165.0, 2.0)) * smoothstep(0.34, 0.16, x);
            vec3 g = mix(vec3(0.52, 0.58, 1.0), vec3(1.0, 0.78, 0.55), exp(-x * 9.0)) * thin * (0.50 + 0.95 * nn) * 1.5;
            g += vec3(1.0, 0.82, 0.60) * (bulb * 1.35 + exp(-length(q) * 7.0) * 0.10);
            g *= 1.0 - lane * vec3(0.80, 0.88, 0.93) * (0.55 + 0.6 * nn);
            light += g;
            hide = max(hide, sat(thin + bulb + lane * 0.7));
        }

        // a few faint far galaxies, each a small leaning disc
        vec3 q = cube(d);
        vec2 cell = floor((q.xy * 0.5 + 0.5) * 9.0);
        vec3 rnd = hash33(vec3(cell + 2.0, q.z * 7.0));
        if (rnd.x < 0.34) {
            vec3 mid = uncube(vec3((cell + 0.4 + 0.2 * rnd.yz) / 9.0 * 2.0 - 1.0, q.z));
            vec3 e = normalize(vec3(-mid.z, 0.0, mid.x) + vec3(0.0001, 0.0, 0.0));
            vec2 z = vec2(dot(d, e), dot(d, cross(mid, e)));
            float a = rnd.y * TAU;
            z = vec2(z.x * cos(a) - z.y * sin(a), z.x * sin(a) + z.y * cos(a));
            float size = 0.0045 + 0.0085 * rnd.z * rnd.z;
            float r = length(z * vec2(1.0, 1.3 + 2.4 * fract(rnd.y * 7.0))) / size;
            float g = (exp(-r * 1.5) * 0.55 + exp(-r * r * 7.0) * 0.8) * smoothstep(5.0, 3.0, r);
            light += g * 0.42 * mix(vec3(0.62, 0.72, 1.0), vec3(1.0, 0.78, 0.58), rnd.z) * (1.0 - hide) * smoothstep(0.05, 0.2, d.y);
        }

        // our own stars in front
        vec3 star = starDust(d, q, 200.0, 0.30, 0.00110, 6.0, 0.0) * 0.85 * (1.0 - 0.75 * hide);
        star += starDust(d, q, 80.0, 0.20, 0.00145, 7.0, 0.35) * 1.3 * (1.0 - 0.4 * hide);
        star += starBright(d, q, 13.0, 0.20) * (1.0 - 0.7 * hide);
        // supernovae: now and then a star swells up and fades
        for (int i = 0; i < 3; i++) {
            float k = float(i);
            float clock = t / 13.0 + k * 0.33;
            float s = fract(clock);
            float lap = mod(floor(clock), 900.0);
            float az = (k + 0.2 + 0.6 * hash2(vec2(lap, k))) * TAU / 3.0;
            float el = 0.35 + 0.65 * hash2(vec2(lap, k + 5.0));
            float r = length(d - vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)));
            if (r > 0.10) continue;
            float on = smoothstep(0.0, 0.07, s) * exp(-s * 4.5) * smoothstep(1.0, 0.8, s);
            star += on * (vec3(1.0, 0.96, 0.90) * exp(-r * r * 200000.0) * 1.6 + vec3(0.65, 0.78, 1.0) * exp(-r * 130.0) * 0.45);
        }
        light += star * smoothstep(0.0, 0.16, d.y);
        light *= smoothstep(-0.02, 0.22, d.y);
        light = 1.0 - exp(-light * 1.30);
        col += light * power * (1.0 - col);
    }
    finish(col, d);
}
