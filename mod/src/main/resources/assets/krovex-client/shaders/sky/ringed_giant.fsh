#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Ringed Giant: a colossal banded planet with fine rings stands close in front of you, like on the photo of a probe. The view ray really
// meets the ball and the plane of the rings, so each throws its true shadow on the other. Lengths are in planet radii.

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

// where the planet stands, and how far away
const vec3 MAIN = vec3(0.6100, 0.5299, 0.5891);
const float FAR = 4.2;
// up from the rings (= axis of the planet), and the two directions in their plane: to the right and toward the eye
const vec3 AXIS = vec3(-0.7386, 0.5835, -0.3376);
const vec3 EAST = vec3(-0.5558, -0.2437, 0.7948);
const vec3 FRONT = vec3(-0.3815, -0.7747, -0.5043);
// to the sun: behind you, just under the horizon
const vec3 SUN = vec3(-0.1021, -0.1816, -0.9781);
// a second world behind you
const vec3 CRESCENT = vec3(-0.5690, 0.5736, -0.5893);

// The rings at the distance r from the middle, px = how much of r one pixel covers. x = how dense, y = how bright
vec2 rings(float r, float px) {
    if (r < 1.18 || r > 2.44) return vec2(0.0);
    float e = max(px, 0.004);
    float n1 = noise2(vec2(r * 9.0, 3.0)) - 0.5;
    float n2 = (noise2(vec2(r * 22.0, 11.0)) - 0.5) * smoothstep(0.60, 0.25, px * 22.0);
    float n3 = (noise2(vec2(r * 47.0, 19.0)) - 0.5) * smoothstep(0.60, 0.25, px * 47.0);
    // a faint inner ring with a few denser threads
    float dens = (0.10 + 0.40 * (r - 1.24) + 0.30 * smoothstep(0.08, 0.30, n2)) * smoothstep(1.24 - e, 1.24 + e, r);
    float tone = 0.50 + 0.30 * n2;
    // the broad bright one, full of grooves
    float s = smoothstep(1.53 - e, 1.53 + e, r);
    dens = mix(dens, 0.86 + 0.10 * smoothstep(1.55, 1.68, r) + 0.08 * n2, s);
    tone = mix(tone, 0.68 + 0.14 * smoothstep(1.53, 1.74, r) + 0.16 * n1 + 0.26 * n2 + 0.30 * n3, s);
    // the dark gap
    s = smoothstep(1.95 - e, 1.95 + e, r);
    dens = mix(dens, 0.12 + 0.16 * n2, s);
    tone = mix(tone, 0.45, s);
    // the second one
    s = smoothstep(2.03 - e, 2.03 + e, r);
    dens = mix(dens, 0.70 + 0.14 * n1, s);
    tone = mix(tone, 0.58 + 0.12 * n1 + 0.14 * n2 + 0.18 * n3, s);
    dens *= smoothstep(2.27 + e, 2.27 - e, r);
    // a hair gap near its edge and one last thin thread outside
    float w = max(px * 0.9, 0.005);
    float a = (r - 2.212) / w;
    float b = (r - 2.330) / w;
    dens = dens * (1.0 - 0.0043 / w * exp(-a * a)) + 0.0022 / w * exp(-b * b);
    return vec2(sat(dens), tone);
}

// Colour of the cloud tops. p = place on the ball, turned with the planet (z = sine of the latitude), px = size of a pixel there
vec3 clouds(vec3 p, float px) {
    float fine = smoothstep(0.70, 0.25, px * 46.0);
    // one great oval storm, the bands flow around it
    vec2 o = vec2(dot(p, vec3(0.8988, 0.4384, 0.0)) / 0.200, dot(p, vec3(0.1447, -0.2966, 0.9440)) / 0.086);
    float s = p.y > 0.0 ? length(o) : 9.0;
    // eddies bend the bands: slow waves, curls on them, fine curls on those
    float w1 = noise3(vec3(p.xy * 2.6, p.z * 7.0) + 5.0) - 0.5;
    float w2 = noise3(vec3(p.xy * 6.5 + w1 * 1.6, p.z * 19.0) + 31.0) - 0.5;
    float w3 = (noise3(vec3(p.xy * 15.0 + w2 * 2.0, p.z * 46.0) + 57.0) - 0.5) * fine;
    float y = mix(p.z, 0.33, 0.75 * exp(-s * s * 0.6)) + w1 * 0.050 + w2 * 0.034 + w3 * 0.016;
    float tone = 0.53 + 0.22 * cos(y * 16.5) + (noise2(vec2(y * 8.0 + 40.0, 3.0)) - 0.5) * 0.46 + (noise2(vec2(y * 23.0 + 70.0, 9.0)) - 0.5) * 0.34;
    tone += ((noise2(vec2(y * 58.0 + 90.0, 17.0)) - 0.5) * 0.22 + (noise3(vec3(p.xy * 4.0, y * 40.0) + 77.0) - 0.5) * 0.20) * fine;
    vec3 cream = mix(Primary.rgb, vec3(1.0, 0.97, 0.92), 0.46);
    vec3 rust = Primary.rgb * vec3(0.76, 0.55, 0.43);
    vec3 c = mix(rust, Primary.rgb * vec3(0.93, 0.88, 0.82), smoothstep(0.12, 0.50, tone));
    c = mix(c, cream, smoothstep(0.50, 0.90, tone));
    c *= 1.0 + w2 * 0.16 + w3 * 0.20;
    // cool grey air over the pole
    c = mix(c, mix(vec3(0.56, 0.62, 0.70), Secondary.rgb, 0.25) * (0.75 + 0.40 * tone), 0.75 * smoothstep(0.60, 0.97, p.z));
    if (s < 1.7) {
        // the storm: a pale collar, inside it rust red arms that wind to the middle
        float a = 3.4 * max(1.0 - s, 0.0);
        vec2 z = vec2(o.x * cos(a) - o.y * sin(a), o.x * sin(a) + o.y * cos(a));
        float curl = noise2(z * 2.6 + 80.0) * 0.65 + noise2(z * 6.0 + 20.0) * 0.35;
        c = mix(c, cream, 0.65 * exp(-(s - 1.14) * (s - 1.14) * 38.0));
        c = mix(c, mix(rust * vec3(1.08, 0.82, 0.74), cream, 0.70 * smoothstep(0.38, 0.80, curl)), 0.90 * smoothstep(1.02, 0.84, s));
    }
    return c;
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

// a small moon in the same sunlight: rgb = colour, w = cover
vec4 moon(vec3 d, vec3 at, float size, vec3 hue, float seed) {
    vec3 off = d - at;
    if (dot(off, off) > size * size * 1.3) return vec4(0.0);
    vec3 e1 = normalize(vec3(-at.z, 0.0, at.x));
    vec3 e2 = cross(e1, at);
    vec2 q = vec2(dot(d, e1), dot(d, e2)) / size;
    float r2 = dot(q, q);
    vec3 n = normalize(e1 * q.x + e2 * q.y - at * sqrt(max(1.0 - r2, 0.0)));
    vec2 c = (craters(n, SUN, 2.3, 0.65) + craters(n.yzx, SUN.yzx, 4.3, 0.60) * 0.8) * smoothstep(0.012, 0.020, size);
    float tone = 0.84 + 1.1 * (fbm(n * 2.3 + seed, 3) - 0.5) + 0.35 * c.y;
    float day = smoothstep(-0.04, 0.80, dot(n, SUN) + 0.22 * c.x);
    float w = 0.0012 / size;
    return vec4(hue * tone * day + Secondary.rgb * 0.022, smoothstep(1.0 + w, 1.0 - w, sqrt(r2)));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.051, 0.051, 0.165), vec3(0.016, 0.016, 0.059));

    if (d.y > -0.08 && power > 0.0) {
        vec3 sky = col;
        float up = max(d.y, 0.0);

        // where the ray passes the planet: how far along it, and how far from the middle
        vec3 mid = MAIN * FAR;
        float along = dot(d, mid);
        float miss = along > 0.0 ? sqrt(max(dot(mid, mid) - along * along, 0.0)) : 9.0;
        float cover = smoothstep(1.005, 0.993, miss);

        // where it meets the plane of the rings
        vec4 ring = vec4(0.0);
        float ringAt = 99.0;
        float slope = dot(d, AXIS);
        if (slope < -0.20) {
            ringAt = dot(mid, AXIS) / slope;
            vec3 q = d * ringAt - mid;
            float r = length(q);
            float tilt = dot(q, d) / (max(r, 0.1) * slope);
            vec2 g = rings(r, 0.0013 * ringAt * sqrt(1.0 + tilt * tilt));
            // the planet keeps the sun from a part of them
            float away = dot(q, SUN);
            float sunny = away < 0.0 ? smoothstep(0.985, 1.025, length(q - SUN * away)) : 1.0;
            vec3 hue = mix(Primary.rgb * vec3(0.78, 0.66, 0.58), mix(Primary.rgb, vec3(1.0, 0.97, 0.93), 0.52), smoothstep(1.42, 1.64, r));
            hue = mix(hue, vec3(0.84, 0.81, 0.80), smoothstep(1.92, 2.06, r) * 0.65);
            ring = vec4(hue * g.y * (0.025 + 0.975 * sunny) + Secondary.rgb * 0.018, g.x);
        }

        if (cover < 1.0) {
            // a river of soft violet gas rises beside the planet, passes over you and ends in a bright cloud behind you
            vec3 g = d * 1.9 + 0.28 * sin(d.yzx * 4.1 + vec3(1.0, 4.0, 2.0)) + vec3(11.0, t * 0.004, 3.0);
            float n1 = fbm(g, 5);
            float n2 = fbm(g * 2.7 + n1 * 2.2 + 30.0, 4);
            float gas = smoothstep(0.38, 0.84, n1 * 0.70 + n2 * 0.30) * (0.30 + 0.70 * smoothstep(0.30, 0.72, n2));
            float off = dot(d, vec3(0.449, -0.143, -0.882)) + 0.16 * (n1 - 0.5);
            float river = exp(-off * off * 9.0);
            float back = exp((dot(d, vec3(-0.635, 0.643, -0.428)) - 1.0) * 2.4);
            float dust = smoothstep(0.50, 0.70, fbm(g * 1.7 + 60.0, 3));
            vec3 hue = Secondary.rgb * mix(vec3(0.50, 0.80, 1.05), vec3(1.30, 0.72, 0.95), smoothstep(0.34, 0.66, noise3(d * 1.7 + 40.0)));
            vec3 light = hue * gas * (0.17 + 0.45 * river + 0.45 * river * back) * (1.0 - 0.65 * dust * river);

            // stars, fewer in the glare of the planet
            float out1 = max(miss - 1.0, 0.0);
            vec3 cq = cube(d);
            vec3 star = starDust(d, cq, 210.0, 0.20 + 0.35 * river * (0.4 + gas), 0.00110, 5.0, 0.0) * 0.80;
            star += starDust(d, cq, 84.0, 0.24, 0.00145, 5.5, 0.35) * 1.25;
            star += starBright(d, cq, 14.0, 0.18);
            light += star * smoothstep(0.0, 0.20, d.y) * (1.0 - 0.7 * exp(-out1 * 2.5));

            // warm glow of the planet, mostly over its day side, and of the sun that hides behind the horizon
            float side = smoothstep(-0.55, 0.55, dot(d * along - mid, SUN) / miss);
            light += Primary.rgb * vec3(1.0, 0.72, 0.55) * (exp(-out1 * 4.5) * 0.070 + exp(-out1 * 1.3) * 0.040) * (0.30 + 0.70 * side);
            float low = dot(d.xz / max(length(d.xz), 0.05), vec2(-0.104, -0.995));
            light += mix(Primary.rgb, vec3(1.0, 0.42, 0.45), 0.55) * pow(sat(low * 0.5 + 0.5), 7.0) * exp(-up * 6.5) * 0.24;
            light = 1.0 - exp(-light * 1.3);
            sky += light * (1.0 - sky);

            // a far world behind you, only its edge lit by the hidden sun
            if (dot(d, CRESCENT) > 0.985) {
                vec3 e1 = vec3(0.7193, 0.0, -0.6947);
                vec3 e2 = vec3(0.3984, 0.8192, 0.4126);
                vec2 z = vec2(dot(d, e1), dot(d, e2)) / 0.060;
                float r = length(z);
                vec3 n = normalize(e1 * z.x + e2 * z.y - CRESCENT * sqrt(max(1.0 - r * r, 0.0)));
                float sun = dot(n, SUN);
                vec3 ice = mix(Secondary.rgb, vec3(0.74, 0.88, 1.0), 0.62);
                sky += ice * exp(-max(r - 1.0, 0.0) * 3.2) * smoothstep(-0.10, 0.80, sun) * 0.22;
                float band = 0.84 + 0.32 * noise3(vec3(z.x * 1.2, z.y * 4.5, 7.0));
                sky = mix(sky, vec3(0.020, 0.018, 0.050) + ice * band * (1.0 - exp(-max(sun, 0.0) * 2.6)), smoothstep(1.025, 0.975, r));
            }

            // three moons
            vec4 m = moon(d, vec3(0.6795, 0.7193, 0.1444), 0.030, vec3(0.74, 0.88, 1.0), 3.0);
            sky = mix(sky, m.rgb, m.a);
            m = moon(d, vec3(0.2500, 0.5878, 0.7694), 0.019, vec3(0.92, 0.80, 0.68), 21.0);
            sky = mix(sky, m.rgb, m.a);
            m = moon(d, vec3(0.9511, 0.2924, -0.1000), 0.011, vec3(0.86, 0.84, 0.90), 47.0);
            sky = mix(sky, m.rgb, m.a);
        }

        // the far half of the rings, the planet, the near half
        vec3 air = mix(Primary.rgb, vec3(1.0, 0.95, 0.92), 0.55);
        if (ringAt > along) sky = mix(sky, ring.rgb, ring.a);
        if (miss < 1.10) {
            vec3 n = normalize(d * (along - sqrt(max(1.0 - miss * miss, 0.0))) - mid);
            float sun = dot(n, SUN);
            sky += air * exp(-max(miss - 1.0, 0.0) * 75.0) * smoothstep(-0.15, 0.65, sun) * 0.30;
            if (cover > 0.0) {
                float y = dot(n, AXIS);
                float mu = sat(-dot(n, d));
                float turn = t * 0.0131;
                float cs = cos(turn);
                float sn = sin(turn);
                float a = dot(n, EAST);
                float c = dot(n, FRONT);
                vec3 face = clouds(vec3(a * cs - c * sn, c * cs + a * sn, y), 0.0042 / max(mu, 0.15));
                // a long soft evening between day and night
                float day = 0.5 * (sun + sqrt(sun * sun + 0.008));
                day = 1.0 - exp(-day * 2.6);
                // the rings throw fine curved shadows on the lower half
                if (y < 0.0) day *= 1.0 - 0.90 * rings(length(n - SUN * (y / dot(SUN, AXIS))), 0.013).x;
                vec3 ball = face * mix(vec3(1.0, 0.62, 0.42), vec3(1.0), smoothstep(0.0, 0.45, sun)) * day * (0.42 + 0.58 * pow(mu, 0.6));
                ball += air * pow(1.0 - mu, 4.0) * day * 0.44;
                ball += Secondary.rgb * (0.022 + 0.035 * smoothstep(-0.2, 0.8, y));
                sky = mix(sky, ball, cover);
            }
        }
        if (ringAt <= along) sky = mix(sky, ring.rgb, ring.a);

        sky = mix(sky, Horizon.rgb, 0.80 * exp(-up * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
