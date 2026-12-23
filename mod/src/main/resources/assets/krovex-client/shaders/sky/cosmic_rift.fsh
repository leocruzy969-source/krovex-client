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

// Cosmic Rift: space has opened like an eye. Behind the long soft opening lies another, brighter sky with its own clouds and stars;
// its light spills over the glowing rims and fine silk threads of energy flow around it.

const vec3 MID = vec3(0.6360, 0.5480, 0.5433);
const float LONG = 0.55;

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.7;
    vec3 col = gradient(d.y * 0.95, Horizon.rgb, vec3(0.034, 0.012, 0.086), vec3(0.010, 0.005, 0.030));

    if (d.y > -0.10 && power > 0.0) {
        vec3 right = normalize(vec3(-MID.z, 0.0, MID.x));
        vec3 upper = cross(right, MID);
        float c = dot(d, MID);
        vec2 p = vec2(dot(d, right), dot(d, upper));
        p = mat2(0.809, -0.588, 0.588, 0.809) * p;

        // distance to the opening (only its front side), below 0 = inside
        float dist = 9.0;
        float ends = 0.0;
        float bow = 0.0;
        float mu = 9.0;
        float nu = 0.0;
        float turnSide = 0.0;
        if (c > 0.05) {
            bow = 0.062 * sin(p.y * 5.2 + 0.4 + 0.12 * sin(t * 0.21)) + 0.010 * sin(p.y * 12.0 + 2.0 + t * 0.10);
            ends = sat(1.0 - p.y * p.y / (LONG * LONG));
            float side = p.x - bow > 0.0 ? 1.0 : -1.0;
            float torn = (noise2(vec2(p.y * 6.0 + 40.0, side * 9.0 + t * 0.06)) - 0.5) * 0.50 + (noise2(vec2(p.y * 15.0 + 80.0, side * 9.0 + t * 0.10)) - 0.5) * 0.16 + (noise2(vec2(p.y * 34.0 + 20.0, side * 9.0 + t * 0.12)) - 0.5) * 0.045;
            float gap = 0.098 * ends * ends * (1.0 - 0.25 * p.y / LONG) * (1.0 + torn);
            dist = abs(p.x - bow) - gap;
            float past = max(abs(p.y) - LONG, 0.0);
            dist = past > 0.0 ? length(vec2(max(dist, 0.0), past)) : dist;
            // long round lines around the opening: mu grows outward, nu runs along it
            vec2 e = vec2(p.x - bow, p.y);
            float a = length(e - vec2(0.0, LONG));
            float b = length(e + vec2(0.0, LONG));
            mu = sqrt(max((a + b) / (2.0 * LONG) - 1.0, 0.0));
            nu = (b - a) / (2.0 * LONG);
            turnSide = e.x / (mu + 0.12);
        }
        float out2 = max(dist, 0.0);
        float front = smoothstep(0.10, 0.50, c);
        float near = exp(-out2 * 3.4) * front;

        // our own sky: calm violet and blue gas, a little brighter near the opening
        vec3 q = d * 2.1 + 0.30 * sin(d.yzx * 4.3 + vec3(1.0, 4.0, 2.0) + t * 0.010) + vec3(27.0, t * 0.006, 4.0);
        float neb = fbm(q, 5);
        float neb2 = fbm(q * 2.9 + 40.0, 4);
        vec3 violet = mix(Secondary.rgb, vec3(0.36, 0.10, 0.85), 0.60);
        vec3 blue = mix(Primary.rgb, vec3(0.10, 0.24, 0.90), 0.75);
        vec3 hue = mix(violet, blue, smoothstep(0.38, 0.64, noise3(d * 2.0 + 7.0)));
        float cloud = smoothstep(0.38, 0.84, neb * 0.72 + neb2 * 0.28);
        cloud = cloud * (0.12 + 0.95 * smoothstep(0.26, 0.76, neb2)) * (0.45 + 0.55 * cloud) + 0.05 * neb2;
        vec3 light = hue * cloud * (0.30 + 0.60 * near);

        vec3 cq = cube(d);
        float clear = smoothstep(0.0, 0.2, d.y);
        vec3 star = starDust(d, cq, 210.0, 0.26, 0.00110, 5.0, 0.0) * 0.80;
        star += starDust(d, cq, 84.0, 0.24, 0.00145, 5.5, 0.35) * 1.25;
        star += starBright(d, cq, 14.0, 0.18);
        light += star * clear * smoothstep(0.0, 0.05, dist);

        if (c > 0.10) {
            // silk threads that flow around the opening
            if (mu < 0.95) {
                float flow = t * 0.055;
                vec3 s1 = vec3(mu * 9.0 + nu * 0.8, nu * 1.5 - flow, turnSide * 1.6 + 3.0);
                float bend = noise3(s1 * 0.8 + 9.0) - 0.5;
                float f1 = noise3(vec3(mu * 15.0 + bend * 4.0, nu * 1.7 - flow, turnSide * 2.0 + 20.0));
                float f2 = noise3(vec3(mu * 34.0 + bend * 7.0, nu * 2.4 - flow * 1.6, turnSide * 2.6 + 50.0));
                float f3 = noise3(vec3(nu * 3.2 - flow * 2.0, turnSide * 2.0, mu * 2.0 + 70.0));
                float silk = pow(sat(1.0 - abs(f1 * 2.0 - 1.0)), 5.0) * 0.75 + pow(sat(1.0 - abs(f2 * 2.0 - 1.0)), 4.0) * 0.45;
                float fade = exp(-mu * 5.2) * smoothstep(0.95, 0.55, mu) * smoothstep(0.004, 0.05, dist) * front;
                light += mix(mix(Primary.rgb, violet, 0.35), violet, sat(mu * 2.6)) * silk * (0.15 + 1.3 * smoothstep(0.34, 0.75, f3)) * fade * 1.15;
            }
            // the light that spills out
            vec3 spill = mix(vec3(1.0, 0.45, 0.72), Primary.rgb, smoothstep(-0.55, 0.15, p.y / LONG));
            float pulse = 0.94 + 0.06 * sin(t * 0.5 + p.y * 3.0);
            float tip = smoothstep(0.0, 0.10, ends);
            light += pulse * front * (mix(spill, vec3(1.0), 0.15) * exp(-out2 * 34.0) * 0.62 * (0.20 + 0.80 * tip) + mix(spill, violet, 0.45) * exp(-out2 * 10.0) * 0.36 + violet * exp(-out2 * 2.8) * 0.10);

            float inside = smoothstep(0.004, -0.009, dist) * tip;
            if (inside > 0.0) {
                // the sky on the other side: seen from farther away, so it moves by less than our own
                vec3 z = vec3(p.x * 3.4, p.y * 3.4, 4.0) + vec3(t * 0.004, -t * 0.010, t * 0.006);
                z += 0.22 * sin(z.yzx * 2.7 + vec3(0.0, 2.0, 1.0));
                float k1 = fbm(z * 1.5, 5);
                float k1b = fbm((z + vec3(0.10, 0.12, 0.0)) * 1.5, 3);
                float k2 = fbm(z * 4.2 + 25.0, 4);
                float lit = sat((k1 - k1b) * 4.0 + 0.45);
                float up = sat(p.y / LONG * 0.5 + 0.5);
                vec3 far = mix(vec3(0.80, 0.22, 0.46), vec3(0.06, 0.34, 0.62), smoothstep(0.12, 0.60, up + (k2 - 0.5) * 0.3));
                far = mix(far, vec3(0.05, 0.10, 0.42), smoothstep(0.62, 1.0, up));
                vec3 world = far * (0.35 + 0.55 * k2);
                float bank = smoothstep(0.42, 0.62, k1);
                vec3 shade = mix(vec3(0.34, 0.10, 0.50), vec3(0.10, 0.30, 0.62), smoothstep(0.2, 0.7, up));
                vec3 bright = mix(vec3(1.0, 0.62, 0.40), Primary.rgb * vec3(0.75, 0.95, 1.0), smoothstep(0.38, 0.80, up));
                world = mix(world, mix(shade, bright * 1.10, lit * lit) * (0.35 + 1.05 * k2), bank);
                world += mix(Secondary.rgb, vec3(1.0, 0.55, 0.70), 0.4) * smoothstep(0.10, 0.0, abs(k1 - 0.45)) * lit * 0.30;
                vec3 dz = normalize(vec3(p * 0.62, 1.0));
                vec3 zq = cube(dz);
                world += starDust(dz, zq, 190.0, 0.45, 0.00115, 4.0, 0.3) * 1.3 + starBright(dz, zq, 19.0, 0.38) * 1.1;
                // the rim: light gathers softly along the edge
                float deep = -dist;
                world *= 0.75 + 0.35 * smoothstep(0.0, 0.05, deep);
                world += mix(spill, vec3(1.0), 0.30) * (exp(-deep * 90.0) * 0.50 + exp(-deep * 30.0) * 0.30);
                light = mix(light, world * 1.05, inside);
            }
            // the rim itself: a soft thread of light that flows along the edge, never the same strength everywhere
            float flowing = noise2(vec2(p.y * 7.0 - t * 0.14, turnSide > 0.0 ? 5.0 : 25.0));
            light += mix(spill, vec3(1.0), 0.55) * exp(-abs(dist) * 230.0) * smoothstep(0.25, 0.80, flowing) * 0.95 * front * (0.15 + 0.85 * tip) * (1.0 - smoothstep(LONG - 0.02, LONG + 0.03, abs(p.y)));
        }
        light = 1.0 - exp(-light * 1.45);
        col += light * power * (1.0 - col);
        col = mix(col, Horizon.rgb, 0.80 * exp(-max(d.y, 0.0) * 12.0));
    }
    finish(col, d);
}
