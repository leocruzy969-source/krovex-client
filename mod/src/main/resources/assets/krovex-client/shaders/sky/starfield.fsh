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

// Starfield: a very clear dark night. The Milky Way climbs over you with its glowing core, dark rivers of dust in front of it and
// thousands of fine stars of every colour. Now and then a shooting star.

const vec3 CORE = vec3(0.7431, 0.4350, 0.5085);

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 streak(vec3 d, vec3 from, vec3 way, float travel, float wide, float life) {
    float at = travel * life * (1.25 - 0.25 * life);
    vec3 head = from * cos(at) + way * sin(at);
    if (dot(d, head) < 0.80) return vec2(0.0);
    vec3 ahead = way * cos(at) - from * sin(at);
    float along = -dot(d, ahead);
    float across = abs(dot(d, cross(head, ahead)));
    float tail = min(0.26, at + 0.01);
    float x = sat(along / tail);
    float taper = wide * (1.0 - 0.7 * x);
    float q = across / taper;
    float on = step(0.0, along) * step(along, tail) * (1.0 - x) * (1.0 - x);
    float gap = length(vec2(along, across)) / wide;
    float shine = smoothstep(0.0, 0.15, life) * (1.0 - smoothstep(0.55, 1.0, life)) * smoothstep(0.02, 0.14, head.y);
    return vec2(exp(-q * q) * on + exp(-gap * gap * 0.6), exp(-q * q * 0.07) * on * 0.25 + exp(-gap * 0.24) * 0.22) * shine;
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.3;
    vec3 col = gradient(d.y * 1.2, Horizon.rgb, vec3(0.020, 0.032, 0.088), vec3(0.006, 0.010, 0.034));
    if (d.y > -0.06 && power > 0.0) {
        // p.x = toward the core, p.y = along the band, p.z = across it
        vec3 along = normalize(vec3(0.30, 0.62, -0.95) - CORE * dot(vec3(0.30, 0.62, -0.95), CORE));
        vec3 pole = cross(CORE, along);
        vec3 p = vec3(dot(d, CORE), dot(d, along), dot(d, pole));
        float lat = p.z;
        float core = exp((p.x - 1.0) * 5.0);
        float bulge = exp((p.x - 1.0) * 13.0 - lat * lat * 16.0);
        float crowd = 0.0;
        float tau = 0.0;
        vec3 band = vec3(0.0);
        if (abs(lat) < 0.62) {
            vec3 w = 0.6 * sin(p.yzx * 3.7 + vec3(1.0, 4.0, 2.0)) + 0.4 * sin(p.zxy * 8.3 + vec3(5.0, 0.0, 3.0));
            float y = lat + 0.030 * w.x + 0.012 * w.y;
            float wide = 0.105 + 0.085 * core;
            float body = exp(-abs(y) / wide) * smoothstep(0.60, 0.30, abs(lat));
            // clouds of stars too far to tell apart
            float cloud = fbm(p * vec3(8.0, 8.0, 12.0) + w * 0.35 + 13.0, 5);
            float big = noise3(p * vec3(3.0, 3.0, 6.0) + 60.0);
            float glow = body * (0.34 + 0.95 * smoothstep(0.28, 0.76, cloud) * (0.70 + 0.6 * big)) * (0.60 + 0.90 * core) + bulge * (0.22 + 0.45 * cloud);
            glow *= 0.94 + 0.12 * noise3(vec3(p.xy * 3.0 - t * vec2(0.05, 0.08), t * 0.05));

            // dust: a dark river along the middle that splits, with fine threads leaving it
            vec3 q = p * vec3(5.2, 5.2, 11.5) + w * 0.55 + 20.0;
            float a1 = fbm(q, 5);
            float a2 = 1.0 - abs(noise3(q * 1.15 + 31.0) * 2.0 - 1.0);
            float a3 = 1.0 - abs(noise3(q * 2.3 + a1 * 2.0 + 51.0) * 2.0 - 1.0);
            float a4 = 1.0 - abs(noise3(q * 6.7 + 91.0) * 2.0 - 1.0);
            float mid = y + 0.022 + 0.040 * (noise3(p * 2.6 + 70.0) - 0.5);
            float lane = exp(-mid * mid / (0.0011 + 0.0012 * core));
            float reach = exp(-abs(mid) * 5.5);
            tau = smoothstep(0.62, 1.30, a1 * 1.05 + a2 * a2 * 0.28 + a3 * 0.17 + a4 * 0.12 + lane * 0.32) * reach;
            tau *= 3.6;

            vec3 cool = mix(vec3(0.38, 0.50, 0.92), vec3(0.70, 0.62, 0.90), smoothstep(0.35, 0.7, big));
            vec3 warm = mix(vec3(1.0, 0.66, 0.40), vec3(1.0, 0.82, 0.58), smoothstep(0.35, 0.75, cloud));
            band = mix(cool, warm, sat(core * 1.15 + bulge * 0.5)) * Primary.rgb * glow * 1.0;
            band /= 1.0 + 0.55 * max(glow - 0.55, 0.0);
            band *= exp(-tau * vec3(0.90, 1.30, 1.75));
            // thin veils of the dust catch some light
            band += vec3(0.42, 0.20, 0.13) * tau * exp(-tau * 1.7) * body * (0.05 + 0.32 * core);
            // small pink gas clouds along the middle
            float gas = smoothstep(0.70, 0.90, noise3(p * 13.0 + 5.0) * 0.72 + cloud * 0.38) * exp(-y * y * 130.0);
            band += vec3(1.0, 0.24, 0.40) * gas * 0.55 * exp(-tau * 0.7) * (0.35 + 0.65 * core);
            crowd = sat(body * (0.55 + 0.7 * core) + bulge * 0.8) * (0.35 + 0.9 * cloud);
        }
        vec3 light = band * 1.45;

        // airglow: faint wide bands of light low over the ground
        if (d.y < 0.60) {
            float air = noise3(vec3(d.x * 2.0, d.y * 5.0, d.z * 2.0) + vec3(t * 0.010, 0.0, t * 0.006)) * 0.65 + noise3(vec3(d.x * 5.0, d.y * 13.0, d.z * 5.0) - vec3(t * 0.014, 0.0, 0.0)) * 0.35;
            light += vec3(0.020, 0.075, 0.085) * (0.25 + 1.1 * air) * exp(-max(d.y, 0.0) * 5.0);
        }
        // a small far galaxy and a satellite cloud on the free side
        vec3 far = aim(3.95, 0.62);
        float fc = dot(d, far);
        if (fc > 0.985) {
            vec3 e = vec3(-sin(3.95), 0.0, cos(3.95));
            vec2 z = vec2(dot(d, e), dot(d, cross(e, far)));
            z = vec2(z.x * 0.82 + z.y * 0.57, -z.x * 0.57 + z.y * 0.82);
            float r = length(z * vec2(1.0, 3.6));
            float n = noise2(z * vec2(70.0, 260.0) + 20.0);
            light += (vec3(0.55, 0.62, 0.95) * exp(-r * 26.0) * (0.45 + 0.5 * n) * 0.55 + vec3(1.0, 0.86, 0.66) * exp(-r * 110.0) * 0.9) * smoothstep(0.16, 0.08, r);
        }

        // stars: the finest ones crowd in the band, the dust hides the far ones
        vec3 cq = cube(d);
        float shade = exp(-tau * 0.9);
        vec3 star = starDust(d, cq, 300.0, 0.10 + 0.75 * crowd * shade, 0.00100, 2.6, 0.0) * (0.35 + 0.35 * crowd);
        star += starDust(d, cq, 210.0, 0.30 + 0.35 * crowd * shade, 0.00110, 4.0, 0.0) * 0.80;
        star += starDust(d, cq, 88.0, 0.30 + 0.14 * crowd, 0.00145, 4.5, 0.35) * 1.25;
        star += starBright(d, cq, 17.0, 0.27) * 1.15;
        // shooting stars
        for (int i = 0; i < 3; i++) {
            float k = float(i);
            float period = 7.5 + k * 1.7;
            float clock = t / period + k * 0.37;
            float s = fract(clock) * period;
            if (s > 1.5) continue;
            float lap = mod(floor(clock), 1000.0);
            float az = (k / 3.0 + 0.33 * hash2(vec2(lap, k))) * TAU;
            vec3 from = aim(az, 0.50 + 0.55 * hash2(vec2(lap, k + 7.0)));
            vec3 e = vec3(-sin(az), 0.0, cos(az)) * (hash2(vec2(lap, k + 3.0)) < 0.5 ? -1.0 : 1.0);
            vec3 way = normalize(e - vec3(0.0, 0.5, 0.0));
            way = normalize(way - from * dot(way, from));
            vec2 z = streak(d, from, way, 0.50, 0.0020, s / 1.5);
            star += z.x * vec3(0.95, 0.98, 1.0) + z.y * vec3(0.45, 0.66, 1.0);
        }
        light += star * smoothstep(0.0, 0.16, d.y);
        light = 1.0 - exp(-light * 1.35);
        col += light * power * (1.0 - col);
        col = mix(col, Horizon.rgb, 0.85 * exp(-max(d.y, 0.0) * 13.0));
    }
    finish(col, d);
}
