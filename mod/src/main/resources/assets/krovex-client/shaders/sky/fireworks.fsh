#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Fireworks: a great festival night. Rockets climb from behind the hills and open into huge round flowers of fire that hang, sink, glitter
// and go out while the next ones open. Their light glows on the drifting smoke, and a town shines at the foot of the hills.

// fire = everything that burns, glow = light that falls on the smoke, haze = the lit smoke round the sparks
vec3 gFire;
vec3 gGlow;
vec3 gHaze;

// 18 places stand round the sky, high and low in turn. Each fires once in a round, neighbours one after the other
const float ROUND = 6.6666667;
const float CLIMB = 1.3;
const vec2 TOWN = vec2(0.829, 0.559);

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

// rolling hills round the sky, 0..1
float hills(vec2 ring, float size, float seed) {
    vec3 p = vec3(ring * size, seed);
    return noise3(p) * 0.60 + noise3(p * 2.3 + 5.0) * 0.27 + noise3(p * 5.7 + 9.0) * 0.10 + noise3(p * 19.0 + 2.0) * 0.03;
}

// what burns in the sparks: 0 gold, 1 rose, 2 jade, 3 blue, 4 violet, 5 silver. Deep colours, bright places get paler by themselves
vec3 dye(int k) {
    vec3 c = Primary.rgb;
    if (k == 1) c = Secondary.rgb;
    if (k == 2) c = vec3(0.34, 1.0, 0.70);
    if (k == 3) c = vec3(0.34, 0.60, 1.0);
    if (k == 4) c = mix(Secondary.rgb, vec3(0.46, 0.42, 1.15), 0.65);
    if (k == 5) c = vec3(0.88, 0.92, 1.0);
    return c * mix(vec3(1.0), c, 0.75);
}

// Kinds of flowers: 0 ring, 1 willow, 2 chrysanthemum, 3 peony, 4 palm
// x = arms round the rim, y = how far they sag, z = how fast they fly out, w = how soon the tails go out
vec4 shape(int kind) {
    if (kind == 1) return vec4(24.0, 0.40, 1.7, 0.28);
    if (kind == 2) return vec4(28.0, 0.10, 2.3, 0.50);
    if (kind == 3) return vec4(31.0, 0.07, 2.5, 2.20);
    if (kind == 4) return vec4(9.0, 0.26, 2.0, 0.42);
    return vec4(30.0, 0.06, 2.6, 2.60);
}

// x = half width of an arm in radians, y = light of the heads, z = light of the tails, w = seconds until all is out
vec4 burn(int kind) {
    if (kind == 1) return vec4(0.0017, 0.9, 1.35, 4.3);
    if (kind == 2) return vec4(0.0017, 2.2, 1.25, 3.4);
    if (kind == 3) return vec4(0.0021, 2.6, 0.90, 3.0);
    if (kind == 4) return vec4(0.0036, 1.6, 1.40, 3.5);
    return vec4(0.0022, 2.6, 0.90, 3.0);
}

// the burning end of an arm with a small shine round it. r = square of the distance to it
float head(float r, float thin) { return exp(-r / (thin * thin * 2.2)) + 0.12 * exp(-r * 23700.0); }

// a flower bursts open at once, or fades in softly when the player wants no flashes
float birth(float a) { return mix(smoothstep(0.0, 0.6, a), 1.0, Clock.z); }

// sparks glitter before they go out, each in its own time
float glitter(float a, vec3 rnd, float late) {
    float w = 0.5 + 0.5 * sin(a * (18.0 + 16.0 * rnd.z) + rnd.x * 40.0);
    return mix(1.0, 1.8 * w * w, late);
}

// One flower of fire, a ball of sparks seen from the side. p = place round its middle (right, up) in radians, a = seconds since it burst,
// size = its radius when it has opened, one = colour of the heads, two = of the heart, trail = of the tails
void flower(vec2 p, float a, int kind, float size, vec3 one, vec3 two, vec3 trail, float seed) {
    vec4 form = shape(kind);
    vec4 fire = burn(kind);
    float left = exp(-form.z * a);
    float open = 1.0 - left;
    float sag = form.y * size;
    vec2 low = p + vec2(0.0, sag * open * open);
    float rim = size * open * 1.12 + 0.03;
    if (dot(low, low) > rim * rim) return;

    float age = a / fire.w;
    float power = (0.85 + 1.5 * exp(-a * 3.5)) * birth(a);
    float late = smoothstep(0.35, 0.65, age) * Clock.z;

    if (kind == 0) {
        // the ring round it, seen at a slant
        float lean = sin(seed * 5.0) * 0.6;
        vec2 ax = vec2(cos(lean), sin(lean));
        vec2 o = vec2(dot(p, ax), dot(p, vec2(-ax.y, ax.x)));
        float x = (atan(o.y / 0.42, o.x + 0.000001) / TAU + 0.5) * form.x;
        float lane = floor(x);
        float off = x - lane - 0.5;
        vec3 rnd = hash33(vec3((lane > form.x - 0.5 ? 0.0 : lane) + 1.0, 77.0, seed));
        float way = ((lane + 0.5 + 0.4 * (rnd.x - 0.5)) / form.x - 0.5) * TAU;
        vec2 h = size * max(open, 0.01) * (0.97 + 0.06 * rnd.y) * vec2(cos(way), 0.42 * sin(way));
        float k = clamp(dot(o, h) / dot(h, h), 0.70, 1.0);
        vec2 to = o - h * k;
        float tail = exp(-dot(to, to) / (fire.x * fire.x * 0.8)) * pow((k - 0.70) / 0.30, 1.5) * fire.z;
        float ball = head(dot(o - h, o - h), fire.x) * fire.y * glitter(a, rnd, late);
        float keep = (1.0 - smoothstep(0.36, 0.50, abs(off))) * (1.0 - smoothstep(0.62 + 0.20 * rnd.z, 0.80 + 0.20 * rnd.z, age));
        gFire += one * (tail + ball) * keep * power;
    }

    // Shells of the ball, from the rim to the middle: j = 0 flies across the view, the last ones nearly toward the eye.
    // An arm is the path of a spark: way * far - down * sag * far * far, with far = 0..1 from the middle to its end
    float r2 = dot(p, p);
    for (int j = 0; j < 7; j++) {
        if (kind == 0 && j < 4) continue;
        if (kind == 4 && j != 0 && j != 4) continue;
        float id = float(j);
        float f = cos(id * 0.2236) * (kind == 0 ? 0.55 : 1.0);
        float F = size * f;

        // which path leads through this pixel, and how far out it lies on it
        float b = F * F - 2.0 * p.y * sag;
        float q = b * b - 4.0 * sag * sag * r2;
        if (q <= 0.0) continue;
        float s = 2.0 * r2 / (b + sqrt(q));
        float far = sqrt(s);
        vec2 v = (p + vec2(0.0, sag * s)) / max(far * F, 0.00001);
        float speed = max(length(vec2(F * v.x, F * v.y - 2.0 * sag * far)), 0.00001);

        // the arm next to it
        float n = floor(form.x * f + 0.5);
        float x = (atan(v.y, v.x + 0.000001) / TAU + 0.5) * n + fract(seed * 0.71 + id * 0.37);
        float lane = floor(x);
        float off = x - lane - 0.5;
        if (lane > n - 0.5) lane -= n;
        vec3 rnd = hash33(vec3(lane + 1.0, id * 9.0 + 4.0, seed));
        float reach = open * (1.0 + ((kind == 1 ? 0.16 : 0.07) + 0.015 * id * id) * (rnd.y - 0.5));
        float ahead = (far - reach) * speed;
        if (ahead > 0.018) continue;
        float bend = (F - 2.0 * sag * far * v.y) / speed;
        float side = (off - 0.5 * (rnd.x - 0.5)) * TAU / n * far * F * bend;

        // the tail glows on where the spark has been, the older the weaker, and breaks up into grains
        float along = min(far / max(reach, 0.0001), 1.0);
        float wide = max(fire.x * (0.45 + 0.55 * along), 0.00125);
        float tail = exp(-side * side / (wide * wide)) * (1.0 - smoothstep(-0.002, 0.002, ahead)) * pow(left / (1.0 - along * open), form.w);
        tail *= mix(1.0, smoothstep(0.02, 0.25, along), smoothstep(0.1, 0.7, a));
        if (tail > 0.0008) {
            float grain = noise3(vec3(lane * 5.3 + id * 17.0, far * F * 150.0, seed + a * 6.0 * Clock.z));
            tail *= mix(1.0, 2.0 * smoothstep(0.28, 0.80, grain), kind == 1 ? 0.90 : 0.55) * fire.z;
        }
        float ball = head(side * side + ahead * ahead, fire.x) * fire.y * glitter(a, rnd, late);

        float keep = (1.0 - smoothstep(0.36, 0.50, abs(off))) * smoothstep(0.12, 0.50, bend) * power * (0.70 + 0.60 * fract(rnd.x * 7.3 + rnd.y));
        keep *= 1.0 - smoothstep(0.62 + 0.20 * rnd.z, 0.80 + 0.20 * rnd.z, age);
        bool heart = j > 4 || kind == 0;
        gFire += keep * ((heart ? two : trail) * tail + (heart ? two : one) * ball);
    }
}

// A rocket on its way up. p = place round the point where it will burst, c = cosine of the way to that point, u = 0..1 of its climb,
// high = how far below that point it started
void rocket(vec2 p, float c, float u, float high, float seed) {
    float down = atan(-p.y, c);
    float at = high * (1.0 - u) * (1.0 - u);
    float side = p.x - 0.0012 * seed * down - 0.0011 * (sin(down * 70.0 + seed) - sin(seed));
    float ahead = at - down;
    if (abs(side) > 0.025 || ahead > 0.018) return;

    // age = seconds since it flew by here
    float age = max(u - 1.0 + sqrt(clamp(down / high, 0.0, 1.0)), 0.0) * CLIMB;
    float wide = 0.0015 + 0.0024 * age;
    float grain = noise3(vec3(down * 170.0, side * 330.0 + 20.0, Clock.x * 5.0 * Clock.z + seed));
    float tail = exp(-side * side / (wide * wide) - age * 3.0) * (1.0 - smoothstep(-0.002, 0.002, ahead)) * (0.25 + 1.6 * smoothstep(0.28, 0.80, grain));
    float ball = head(side * side + ahead * ahead, 0.0017) * 2.2;
    float keep = smoothstep(0.0, 0.08, u) * (1.0 - smoothstep(0.86, 1.0, u));
    gFire += keep * (mix(dye(0), vec3(1.0, 0.92, 0.78), exp(-age * 9.0) * 0.6) * tail * 1.2 + vec3(1.0, 0.86, 0.62) * ball);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.063, 0.071, 0.180), vec3(0.020, 0.027, 0.078));

    if (d.y > -0.08 && power > 0.0) {
        vec3 sky = col * mix(1.0, 0.80, smoothstep(0.05, 0.40, d.y));
        float up = max(d.y, 0.0);
        float level = max(length(d.xz), 0.05);
        vec2 ring = d.xz / level;
        float el = d.y / level;
        float town = 0.5 + 0.5 * dot(ring, TOWN);
        town *= town;
        vec3 warm = mix(Primary.rgb, vec3(1.0, 0.45, 0.32), 0.45);

        gFire = vec3(0.0);
        gGlow = vec3(0.0);
        gHaze = vec3(0.0);
        vec2 way = vec2(0.910684, 0.413104);
        for (int i = 0; i < 18; i++) {
            // the places: 20 degrees from one to the next, 37 and 23 degrees high in turn
            way = vec2(way.x * 0.9396926 - way.y * 0.3420201, way.x * 0.3420201 + way.y * 0.9396926);
            bool upper = i % 2 == 0;
            if (dot(d, upper ? vec3(way.x * 0.8021, 0.5972, way.y * 0.8021) : vec3(way.x * 0.9171, 0.3986, way.y * 0.9171)) < 0.75) continue;

            // u = seconds since the start of this round
            float id = float(i);
            float run = t / ROUND + 1.0 + fract(0.4612 + id * 0.3888889);
            float count = floor(run);
            float u = (run - count) * ROUND - 0.9 * fract(id * 0.27 + count * 0.618);
            if (u <= 0.0) continue;
            int turn = int(mod(count, 30.0) + 0.5);
            int kind = (i * 4 + turn * 3) % 5;
            float life = burn(kind).w;
            float a = u - CLIMB;
            if (a >= life) continue;

            vec3 rnd = hash33(vec3(id + 1.0, mod(count, 97.0) + 2.0, 5.0));
            float high = (upper ? 0.64 : 0.41) + (rnd.y - 0.5) * 0.10;
            vec2 to = normalize(way + vec2(-way.y, way.x) * (rnd.x - 0.5) * 0.22);
            float ch = cos(high);
            float sh = sin(high);
            float c = dot(d, vec3(to.x * ch, sh, to.y * ch));
            vec2 p = vec2(dot(d, vec3(-to.y, 0.0, to.x)), dot(d, vec3(-sh * to.x, ch, -sh * to.y)));
            float seed = 3.0 + 90.0 * rnd.z;
            if (a < 0.0) {
                rocket(p, c, u / CLIMB, high, seed - 48.0);
                continue;
            }

            // colours: willows are all gold, some peonies change their colour on the way, chrysanthemums end in white glitter,
            // long tails are gold or pale and cool down to embers
            float age = a / life;
            int tone = (i + turn * 5 + 5) % 6;
            vec3 white = vec3(1.0, 0.95, 0.86);
            vec3 gold = dye(0);
            vec3 one = kind == 1 ? gold : dye(tone);
            vec3 two = kind == 1 || tone == 1 || tone == 3 ? gold : dye(tone == 2 ? 4 : 1);
            if (kind == 3 && rnd.x > 0.5) {
                float over = smoothstep(0.9, 1.5, a);
                vec3 old = one;
                one = mix(one, two, over);
                two = mix(two, old, over);
            }
            vec3 trail = kind == 0 || kind == 3 ? one : kind == 1 || tone < 2 ? gold : mix(one, dye(5), 0.40);
            trail *= mix(vec3(1.0), vec3(1.0, 0.64, 0.42), smoothstep(0.35, 1.0, age));
            vec3 air = mix(one, trail, 0.5);
            if (kind == 2) one = mix(one, white, 0.6 * smoothstep(0.50, 0.75, age));

            float size = (upper ? 0.190 + 0.050 * rnd.z : 0.135 + 0.035 * rnd.z) * (kind == 1 || kind == 4 ? 1.09 : 1.0);
            p += vec2(-0.003 * a, (kind == 1 ? 0.007 : 0.010) * a * a);
            float fresh = 0.75 * exp(-a * 4.0);
            flower(p, a, kind, size, mix(one, white, fresh), mix(two, white, fresh), mix(trail, white, fresh), seed);

            // its light: a small white core, a short flash, a breath of colour round the sparks, and what reaches the smoke
            float r2 = dot(p, p);
            float dim = 1.0 - smoothstep(0.55, 1.0, age);
            gFire += white * (exp(-r2 * 4200.0 - a * 7.0) * 2.5 * birth(a) + Clock.z * exp(-r2 * 150.0 - a * 9.0) * 0.8);
            gHaze += air * exp(-r2 / (size * size) * 1.6) * 0.07 * dim * smoothstep(0.0, 0.4, a);
            float reach = sat(1.0 - (2.0 - 2.0 * c) / 0.28);
            gGlow += air * reach * reach * reach * dim * (0.27 * smoothstep(0.0, 0.6, a) * exp(-a * 0.4) + 0.30 * Clock.z * exp(-a * 5.0));
        }

        // smoke that drifts along in flat banks, and quiet stars behind it
        float smoke = smoothstep(0.34, 0.74, fbm(d * vec3(2.6, 5.2, 2.6) + t * vec3(0.012, 0.0, 0.007) + vec3(3.0, 11.0, 7.0), 4));
        vec3 cq = cube(d);
        vec3 star = starDust(d, cq, 150.0, 0.16, 0.00110, 5.0, 0.0) + starDust(d, cq, 62.0, 0.20, 0.00150, 4.0, 0.35) * 1.2;
        sky += star * smoothstep(0.18, 0.60, d.y) * (1.0 - 0.6 * smoke) * 0.8;

        // the town lights the air, the flowers light the smoke. Both hide some of the blue behind them, so gold stays gold
        sky = mix(sky, warm * 0.80, exp(-up * 9.0) * (0.06 + 0.40 * town));
        sky += warm * exp(-up * 3.2) * smoke * (0.03 + 0.06 * town);
        vec3 lit = gGlow * (0.15 + 0.85 * smoke) + gHaze;
        sky = sky * (1.0 - min(2.5 * max(lit.r, max(lit.g, lit.b)), 0.6)) + lit;
        sky += (1.0 - exp(-gFire * 1.6)) * (1.0 - sky);

        // two rows of dark hills, small lights of the town in front of the near one
        if (el < 0.12) {
            for (int i = 0; i < 2; i++) {
                float k = float(i);
                float crest = 0.004 + (0.100 - 0.036 * k) * smoothstep(0.30, 0.86, hills(ring, 2.1 + 1.2 * k, 57.0 + 17.0 * k));
                float below = crest - el;
                if (below < -0.002) continue;
                vec3 land = mix(vec3(0.088, 0.062, 0.132), vec3(0.028, 0.022, 0.060), k) + gGlow * 0.22;
                land += warm * exp(-below * 110.0) * town * (0.12 - 0.05 * k);
                if (i == 1) land += vec3(1.0, 0.68, 0.34) * starDust(d, cq, 170.0, 0.20 * town, 0.0011, 2.0, 0.0).y * smoothstep(0.004, 0.010, below) * 0.9;
                land = mix(land, Horizon.rgb, exp(-max(el, 0.0) * (22.0 + 18.0 * k)));
                sky = mix(sky, land, smoothstep(-0.0012, 0.0012, below));
            }
        }
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-up * 40.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
