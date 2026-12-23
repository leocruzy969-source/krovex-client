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

// Black Hole: light is bent step by step around the hole, so the far side of the thin glowing disc shows above and below the shadow.
// Lengths are in units of the hole radius (the horizon is at 1); the camera stands DIST away.

const vec3 HOLE = vec3(0.6230, 0.5000, 0.6016);
const float DIST = 21.0;
const float INNER = 2.75;
const float OUTER = 10.5;

// gas of the disc at radius r: long fine arcs. dir = unit direction in the disc plane
float gas(vec2 dir, float r, float turn, float seed) {
    float cs = cos(turn);
    float sn = sin(turn);
    vec2 a = vec2(dir.x * cs - dir.y * sn, dir.x * sn + dir.y * cs);
    float wide = noise3(vec3(a * 1.6, r * 1.1 + seed));
    float thin = noise3(vec3(a * 2.6 + 7.0, r * 3.6 + seed));
    float fine = noise3(vec3(a * 3.6 + 3.0, r * 9.0 + seed));
    float hair = noise3(vec3(a * 4.5 + 5.0, r * 21.0 + seed));
    return wide * 0.36 + thin * 0.32 + fine * 0.20 + hair * 0.12;
}

vec4 disc(vec3 hit, vec3 ray, vec3 up, vec3 ex, vec3 ez) {
    vec2 q = vec2(dot(hit, ex), dot(hit, ez));
    float r = length(q);
    if (r < INNER || r > OUTER) return vec4(0.0);
    vec2 dir = q / r;
    float spin = 2.4 / (r * sqrt(r));
    // inner rings run faster: two copies that take turns, so the pattern never winds up
    float beat = Clock.x / 16.0;
    float f0 = fract(beat);
    float f1 = fract(beat + 0.5);
    float n0 = gas(dir, r, spin * (f0 - 0.5) * 16.0, mod(floor(beat), 64.0) * 3.0);
    float n1 = gas(dir, r, spin * (f1 - 0.5) * 16.0, mod(floor(beat + 0.5), 64.0) * 3.0 + 99.0);
    float n = mix(n0, n1, abs(f0 * 2.0 - 1.0));
    float x = (r - INNER) / (OUTER - INNER);
    float body = smoothstep(0.0, 0.035, x) * (exp(-x * 3.0) * 1.05 + 0.16) * smoothstep(1.0, 0.45, x + (n - 0.5) * 0.35);
    float lanes = smoothstep(0.26, 0.72, n);
    float light = body * (0.20 + 1.25 * lanes * lanes);
    // Doppler: gas that comes toward you is brighter and whiter, gas that runs away is dimmer and redder
    vec3 way = ex * -dir.y + ez * dir.x;
    float speed = 0.62 / sqrt(r - 0.6);
    float g = 1.0 / (1.0 + speed * dot(way, ray));
    float beam = pow(g, 2.1);
    float heat = sat((exp(-x * 2.6) * 0.86 + 0.06) * (0.55 + 0.45 * g) + (lanes - 0.5) * 0.12);
    vec3 hot = vec3(1.0, 0.955, 0.88);
    vec3 warm = Primary.rgb * vec3(1.0, 0.78, 0.62);
    vec3 cool = mix(Primary.rgb, vec3(1.0, 0.16, 0.05), 0.62) * 0.72;
    vec3 hue = mix(mix(cool, warm, smoothstep(0.06, 0.46, heat)), hot, smoothstep(0.46, 1.0, heat));
    return vec4(hue * light * beam * 2.0, sat(body * (0.35 + 0.9 * lanes) * 1.5));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.016, 0.022, 0.066), vec3(0.004, 0.005, 0.020));

    if (d.y > -0.10 && power > 0.0) {
        float c = dot(d, HOLE);
        float s = sqrt(max(1.0 - c * c, 0.0));
        float impact = DIST * s;
        vec3 outward = (d - HOLE * c) / max(s, 0.0001);

        // light is bent by about 2 / impact; the stars behind move outward around the hole
        float seen = 1.0;
        vec4 light = vec4(0.0);
        float soft = 2.0 / max(impact, 2.6) * (1.0 - smoothstep(12.0, 21.0, impact)) * step(0.0, c);
        vec3 look = normalize(d - outward * soft);

        if (c > 0.0 && impact < 13.0) {
            vec3 rightOf = normalize(vec3(-HOLE.z, 0.0, HOLE.x));
            vec3 upOf = cross(rightOf, HOLE);
            // the disc is seen from a little above its plane and leans to one side
            vec3 lean = normalize(upOf * 0.965 + rightOf * 0.262);
            vec3 up = normalize(lean - HOLE * 0.130);
            vec3 ex = normalize(cross(up, HOLE));
            vec3 ez = cross(ex, up);

            float start = DIST * c - sqrt(max(182.0 - impact * impact, 0.0));
            vec3 pos = d * start - HOLE * DIST;
            vec3 vel = d;
            vec3 turn = cross(pos, vel);
            float h2 = dot(turn, turn);
            float side = dot(pos, up);
            for (int i = 0; i < 44; i++) {
                float r2 = dot(pos, pos);
                float r = sqrt(r2);
                if (r < 1.02) { seen = 0.0; break; }
                if (r > 13.8) break;
                float stepLen = clamp((r - 0.72) * 0.25, 0.07, 1.60);
                vec3 pull = -1.5 * h2 * pos / (r2 * r2 * r);
                vec3 mid = pos + vel * stepLen * 0.5;
                vec3 velMid = vel + pull * stepLen * 0.5;
                float m2 = max(dot(mid, mid), 0.8);
                vec3 pull2 = -1.5 * h2 * mid / (m2 * m2 * sqrt(m2));
                vec3 next = pos + velMid * stepLen;
                vel += pull2 * stepLen;
                float side2 = dot(next, up);
                if (side * side2 < 0.0) {
                    vec3 hit = mix(pos, next, side / (side - side2));
                    vec4 part = disc(hit, normalize(vel), up, ex, ez);
                    light.rgb += (1.0 - light.a) * part.rgb;
                    light.a += (1.0 - light.a) * part.a;
                    if (light.a > 0.985) break;
                }
                side = side2;
                pos = next;
            }
            look = normalize(mix(normalize(vel), look, smoothstep(9.5, 12.8, impact)));
            // thin ring of light that circles the hole
            float ring = exp(-abs(impact - 2.655) * 26.0) * 1.25;
            light.rgb += (1.0 - light.a) * (vec3(1.0, 0.90, 0.76) * ring + Primary.rgb * vec3(1.0, 0.70, 0.45) * exp(-abs(impact - 2.72) * 6.0) * 0.10) * smoothstep(2.52, 2.62, impact);
        }

        // the sky behind, seen through the bent light: clean and dark, a soft blue river of stars far away
        vec3 q = look * 2.2 + 0.35 * sin(look.yzx * 4.1 + vec3(1.0, 4.0, 2.0));
        float off = dot(look, vec3(-0.42, 0.55, 0.722)) + 0.05 * sin(q.x * 2.0);
        float river = exp(-off * off * 11.0);
        float neb = fbm(q + vec3(0.0, 5.0, Clock.x * 0.010), 5);
        float dark = fbm(q * 2.6 + 33.0, 4);
        vec3 haze = mix(vec3(0.040, 0.065, 0.185), vec3(0.090, 0.060, 0.170), smoothstep(0.40, 0.68, noise3(look * 2.3 + 17.0)));
        vec3 back = haze * smoothstep(0.30, 0.80, neb) * (0.22 + 1.15 * river);
        back *= 1.0 - 0.70 * smoothstep(0.48, 0.70, dark) * river;
        float clear = smoothstep(0.0, 0.2, d.y);
        vec3 cq = cube(look);
        vec3 star = starDust(look, cq, 240.0, 0.18 + 0.55 * river * neb, 0.00105, 4.0, 0.0) * 0.75;
        star += starDust(look, cq, 90.0, 0.24, 0.00145, 5.5, 0.30) * 1.25;
        star += starBright(look, cq, 15.0, 0.20) * 1.1;
        back += star * clear;

        col = mix(col, vec3(0.0), (1.0 - seen) * power);
        col += power * back * 1.2 * seen * (1.0 - light.a);
        col = mix(col, vec3(0.0), light.a * power * 0.92);
        // glow of the hot gas in the eye
        if (c > 0.0) {
            vec3 glow = mix(Primary.rgb, vec3(1.0, 0.42, 0.14), 0.40);
            light.rgb += glow * (exp(-impact * 0.36) * 0.34 + exp(-impact * 0.13) * 0.065) * mix(0.06, 1.0, seen);
        }
        light.rgb = 1.0 - exp(-light.rgb * 1.25);
        col += power * light.rgb * (1.0 - col);
        col = mix(col, Horizon.rgb, 0.70 * exp(-max(d.y, 0.0) * 12.0));
    }
    finish(col, d);
}
