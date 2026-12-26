#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Total Eclipse: at midday the black moon stands before the sun. A silver corona like brushed silk reaches far out, small pink flames and
// one last bead of sunlight stand on its edge, stars shine by day, and a sunset glows all the way round the horizon.

// the middle of the sun, to the right and up from it, its radius in radians, and where the bead stands on its edge
const vec3 SUN = vec3(0.6230, 0.5000, 0.6016);
const vec3 EAST = vec3(-0.6947, 0.0, 0.7194);
const vec3 NORTH = vec3(-0.3597, 0.8661, -0.3474);
const float SIZE = 0.082;
const vec2 BEAD = vec2(0.7431, 0.6691);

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

float planet(vec3 d, vec3 at, float size) {
    float off = length(d - at);
    return exp(-off * off / (size * size)) + exp(-off * 190.0) * 0.15 + exp(-off * 45.0) * 0.027;
}

// noise3 without steps, for shapes so large that the 8 bit noise picture would show terraces
float calm(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 at = ivec2(i.xy) + ivec2(37, 239) * int(i.z);
    vec2 a = mix(texelFetch(NoiseSampler, at & 255, 0).rg, texelFetch(NoiseSampler, (at + ivec2(1, 0)) & 255, 0).rg, f.x);
    vec2 b = mix(texelFetch(NoiseSampler, (at + ivec2(0, 1)) & 255, 0).rg, texelFetch(NoiseSampler, (at + ivec2(1, 1)) & 255, 0).rg, f.x);
    vec2 v = mix(a, b, f.y);
    return mix(v.x, v.y, f.z);
}

// long thin clouds far out, seen from the side: ring = direction on the ground, up = height. They crowd together toward the horizon
float banks(vec2 ring, float up, float t) {
    vec3 p = vec3(ring * 2.3 + t * vec2(0.0035, -0.0025), 1.35 / (up + 0.10));
    float sum = calm(p) * 0.50;
    sum += noise3(p * vec3(2.9, 2.9, 1.8) + 5.0) * 0.26;
    sum += noise3(p * vec3(7.7, 7.7, 3.4) + 9.0) * 0.15;
    return sum + mix(0.5, noise3(p * vec3(21.0, 21.0, 7.0) + 2.0), smoothstep(0.055, 0.110, up)) * 0.09;
}

// small round clouds on a sheet: broad masses, then puffs with creases between them. fine 0..1 = how much small detail
float heaps(vec3 p, float fine) {
    float sum = calm(p) * 0.50 + noise3(TURN * p * 2.05 + 3.1) * 0.24;
    float amp = 0.165;
    vec3 q = TURN * p * 4.3 + 7.0;
    for (int i = 0; i < 4; i++) {
        float n = noise3(q) * 2.0 - 1.0;
        sum += amp * mix(0.45, sqrt(n * n + 0.006), i > 1 ? fine : 1.0);
        amp *= 0.60;
        q = TURN * q * 2.13 + 5.0;
    }
    return sum;
}

// how strongly a long streamer stands in the direction w
float streamer(vec2 w, vec2 at, float narrow) {
    return exp((dot(w, at) - 1.0) * narrow);
}

// Light of the corona. u = direction from the middle, r = distance in radii of the moon, t = time
float corona(vec2 u, float r, float t) {
    float s = max(r - 1.0, 0.0);
    // the threads follow the field of the sun: they fan out over its poles and run together at its equator, which leans a little
    vec2 w = normalize(vec2(u.x * 0.966 - u.y * 0.259, (u.y * 0.966 + u.x * 0.259) * pow(r, 0.36)));
    w += vec2(-w.y, w.x) * (noise3(vec3(u * 1.3 + 8.0, 5.0)) - 0.5) * 0.6 * s / (s + 2.5);
    float broad = noise3(vec3(w * 1.6 + 4.0, 2.0));
    float pole = w.y * w.y;

    // brushed silk: threads of four widths, long along the ray, very slowly moving outward
    float z = r * 0.30 - t * 0.004 + broad * 1.6;
    float thread = noise3(vec3(w * 21.0 + 40.0, z * 1.3 + 7.0)) - 0.5;
    float silk = (noise3(vec3(w * 5.0 + 10.0, z)) - 0.5) * 1.1 + (noise3(vec3(w * 10.0 + 20.0, z + 3.0)) - 0.5) * 0.9;
    silk += thread * (0.9 + 0.7 * pole) * smoothstep(10.0, 5.0, r);
    silk += (noise3(vec3(w * 43.0 + 70.0, z * 1.3 + 11.0)) - 0.5) * 0.8 * smoothstep(1.7, 3.0, r) * smoothstep(9.0, 4.5, r);
    silk = exp(silk);

    // long streamers to the left and right, short fine plumes at the poles
    float reach = streamer(w, vec2(0.9945, 0.1045), 13.0) + streamer(w, vec2(-0.9976, 0.0698), 12.0);
    reach += streamer(w, vec2(0.8090, -0.5878), 22.0) * 0.62 + streamer(w, vec2(-0.8480, -0.5299), 24.0) * 0.60;
    reach += streamer(w, vec2(-0.7986, 0.6018), 24.0) * 0.66 + streamer(w, vec2(0.7071, 0.7071), 30.0) * 0.42;
    reach = 0.36 + 0.95 * reach * (0.72 + 0.56 * broad) + 0.35 * thread * pole * pole;
    float light = 0.40 * exp(-s * 3.4) * (0.70 + 0.30 * silk) + (0.64 * exp(-s * 1.12 / reach) + 0.18 * exp(-s * 0.46 / reach)) * silk;
    return light * smoothstep(11.5, 7.0, r);
}

// a small flame on the edge of the sun. s = height above the edge, at = where it stands, wide and high in radii
float flame(vec2 u, float s, vec2 at, float wide, float high, float seed) {
    float x = (at.x * u.y - at.y * u.x) / wide + (fract(seed * 0.37) - 0.5) * 1.4 * s / high;
    if (abs(x) > 1.0 || dot(u, at) < 0.0) return 0.0;
    float top = high * (1.0 - x * x) * (0.50 + noise2(vec2(x * 1.8 + seed, seed * 7.0 + Clock.x * 0.05)));
    return smoothstep(top, top * 0.45 - 0.004, s);
}

// one thin line of light through the bead, a little thicker close to it
float ray(vec2 z, vec2 way, float fade) {
    float x = z.x * way.y - z.y * way.x;
    float l = abs(dot(z, way));
    return exp(-x * x / (0.00033 + 0.0010 * exp(-l * 4.0)) - l * fade);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.090, 0.102, 0.267), vec3(0.016, 0.027, 0.102));

    if (d.y > -0.08 && power > 0.0) {
        float up = max(d.y, 0.0);
        vec2 ring = d.xz / max(length(d.xz), 0.05);
        float toSun = dot(d, SUN);

        // the shadow of the moon: deep blue violet round the sun, a little lighter away from it
        vec3 sky = mix(vec3(0.090, 0.102, 0.267), vec3(0.016, 0.027, 0.102), smoothstep(0.25, 1.0, up));
        sky *= mix(vec3(1.0), vec3(0.62, 0.52, 0.64), smoothstep(0.30, 0.97, toSun));

        // outside the shadow the day goes on: a sunset all the way round, orange, rose, then violet, higher where the air is clear
        float glow = calm(vec3(ring * 1.4 + 3.0, 5.0 + t * 0.002));
        float e = up / mix(0.74, 1.28, glow);
        float much = 0.80 + 0.20 * glow;
        sky = mix(sky, Secondary.rgb * vec3(0.30, 0.29, 1.18), 0.85 * exp(-e * e * 11.0));
        sky = mix(sky, Secondary.rgb * vec3(0.82, 0.60, 1.22), 0.92 * much * exp(-e * e * 42.0));
        sky = mix(sky, Secondary.rgb * vec3(1.0, 0.86, 0.62), 0.95 * much * exp(-e * e * 178.0));

        // thin dark clouds lie in it, their lower edges burn
        float open = 1.0;
        if (up < 0.27) {
            float field = banks(ring, up, t);
            float a = field + (0.5 - glow) * 0.26 - 0.14 * smoothstep(0.10, 0.27, up);
            float cover = smoothstep(0.53, 0.64, a) * smoothstep(0.008, 0.040, up) * smoothstep(0.27, 0.20, up) * 0.92;
            if (cover > 0.0) {
                float under = sat((field - banks(ring, up - 0.007, t)) * 6.0);
                vec3 body = mix(vec3(0.340, 0.150, 0.200), vec3(0.120, 0.085, 0.205), smoothstep(0.02, 0.16, up));
                vec3 lit = Secondary.rgb * mix(vec3(1.05, 0.86, 0.58), vec3(0.95, 0.66, 0.90), smoothstep(0.03, 0.17, up));
                sky = mix(sky, mix(body, lit, under * (0.85 - 0.45 * smoothstep(0.60, 0.82, a))), cover);
                open = 1.0 - cover;
            }
        }

        // behind you hangs a broken deck of small clouds, lit from below by the ring of light
        float far = smoothstep(0.80, 0.35, toSun);
        if (far > 0.0 && up > 0.06 && up < 0.90) {
            vec2 g = d.xz / (up + 0.20);
            vec3 p = vec3(g * 1.9 + t * vec2(0.0040, -0.0028), 2.0 + t * 0.002);
            float fine = smoothstep(0.12, 0.36, up);
            float field = heaps(p, fine);
            float a = field + (far - 1.0) * 0.45 - 0.45 * smoothstep(0.45, 0.88, up) + (calm(vec3(g * 0.8 + 20.0, 9.0)) - 0.5) * 0.24;
            float cover = smoothstep(0.50, 0.60, a) * smoothstep(0.06, 0.18, up);
            if (cover > 0.0) {
                float light = sat(0.30 + (field - heaps(p + vec3(ring * 0.040, 0.0), fine)) * 9.0);
                float warm = exp(-up * 2.0) * (0.65 + 0.70 * glow);
                vec3 lit = Secondary.rgb * mix(vec3(0.66, 0.50, 0.90), vec3(1.0, 0.80, 0.66), smoothstep(0.45, 0.95, light));
                cover *= 0.60 + 0.35 * smoothstep(0.55, 0.75, a);
                sky = mix(sky, mix(vec3(0.080, 0.066, 0.175), lit, sat(light * warm * 1.35)), cover);
                open *= 1.0 - cover;
            }
        }

        // stars at midday, a bright white planet to the left of the sun and a small warm one to the right
        vec3 cq = cube(d);
        vec3 star = starDust(d, cq, 210.0, 0.10, 0.00110, 4.0, 0.0) * 0.70;
        star += starDust(d, cq, 84.0, 0.20, 0.00145, 5.0, 0.35) * 1.25;
        star += starBright(d, cq, 14.0, 0.20);
        star *= smoothstep(0.14, 0.42, up);
        vec3 light = vec3(1.0, 0.99, 0.96) * planet(d, vec3(0.8202, 0.4540, 0.3481), 0.0021) * 2.6;
        light += vec3(1.0, 0.80, 0.58) * planet(d, vec3(0.4005, 0.4067, 0.8211), 0.0017) * 1.4;

        // the corona, brighter next to the bead
        vec2 q = vec2(dot(d, EAST), dot(d, NORTH)) / SIZE;
        float r = toSun > 0.0 ? max(length(q), 0.001) : 99.0;
        vec2 u = q / r;
        vec2 z = q - BEAD;
        float away = length(z);
        float breath = 0.90 + 0.10 * sin(t * 0.2513);
        if (r > 0.96 && r < 11.5) {
            float k = corona(u, r, t) * (1.0 + 0.70 * exp(-away * 1.4) * breath);
            light += Primary.rgb * mix(vec3(1.0), vec3(0.90, 0.95, 1.04), smoothstep(1.0, 4.0, r)) * k;
            star /= 1.0 + 8.0 * k;
        }
        light = 1.0 - exp(-(light + star) * open * 1.3);
        sky += light * (1.0 - sky);

        if (r < 1.16) {
            // the thin red skin of the sun, best seen near the bead, and five small flames
            float s = max(r - 1.0, 0.0);
            float red = exp(-s * s / 0.00030) * (0.12 + 0.70 * smoothstep(0.35, 0.95, dot(u, BEAD)));
            red = max(red, flame(u, s, vec2(0.4695, 0.8829), 0.085, 0.064, 3.0));
            red = max(red, flame(u, s, vec2(0.9848, 0.1736), 0.060, 0.050, 11.0));
            red = max(red, flame(u, s, vec2(-0.4695, 0.8829), 0.050, 0.044, 17.0));
            red = max(red, flame(u, s, vec2(-0.9063, -0.4226), 0.105, 0.066, 24.0));
            red = max(red, flame(u, s, vec2(0.7431, -0.6691), 0.055, 0.052, 37.0));
            sky = mix(sky, vec3(1.0, 0.28, 0.38), red * 0.92);

            // the moon, almost black: only light from the earth shows its grey seas
            float cover = smoothstep(1.016, 0.984, r);
            if (cover > 0.0) {
                float facing = sqrt(max(1.0 - r * r, 0.0));
                float map = fbm((EAST * q.x + NORTH * q.y - SUN * facing) * 2.1 + 14.0, 4);
                vec3 moon = vec3(0.010, 0.013, 0.027) + vec3(0.030, 0.034, 0.046) * smoothstep(0.36, 0.62, map) * (0.35 + 0.65 * facing);
                moon += Primary.rgb * 0.045 * exp((r - 1.0) * 13.0);
                sky = mix(sky, moon, cover);
            }
        }

        // the last bead of sunlight: a white core, a round glow, a fine star of six rays. It breathes slowly
        if (r < 90.0) {
            float bead = 6.0 * exp(-away * away / 0.0045) + 1.5 * exp(-away * 6.0) + 0.30 * exp(-away * 2.6) + 0.035 * exp(-away * 0.9);
            float side = (u.x * BEAD.y - u.y * BEAD.x) / 0.12;
            bead += 1.5 * exp(-side * side - abs(r - 1.0) * 55.0) * step(0.0, dot(u, BEAD));
            // in front of the moon all of it is fainter, the rays most of all
            float clear = smoothstep(0.96, 1.04, r);
            bead *= mix(0.45, 1.0, clear);
            bead += 0.95 * (ray(z, vec2(0.8660, 0.5000), 1.35) + ray(z, vec2(0.0, 1.0), 1.80) + ray(z, vec2(-0.8660, 0.5000), 1.60)) * mix(0.18, 1.0, clear);
            bead *= breath;
            light = 1.0 - exp(-mix(Primary.rgb, vec3(1.0, 0.98, 0.95), 0.4) * bead * 1.3);
            sky += light * (1.0 - sky);
        }

        sky = mix(sky, Horizon.rgb, 0.80 * exp(-up * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
