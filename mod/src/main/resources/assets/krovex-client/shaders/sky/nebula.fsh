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

// Nebula: a star nursery as a space telescope shows it. Layers of glowing gas in teal, magenta and violet, lit by young star clusters;
// in front of them soft dark dust that rises in pillars, its edges catch the light.

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

// a pillar of dust: a = direction along the ground, bent by the wind; at = where it stands, high = its tip, wide = half its width
float pillar(vec2 a, vec2 at, float high, float wide) {
    float x = length(a - at) / wide;
    return high * (1.0 - smoothstep(0.40, 1.0, x)) * (1.0 - 0.30 * x);
}

// how much dust there is (above 0 = in front of the gas)
float dust(vec3 d, vec3 w, vec2 curl, float tex, float base) {
    vec2 a = d.xz / max(length(d.xz), 0.05);
    a += curl + w.xz * 0.12 + (tex - 0.5) * vec2(0.075, -0.055) + vec2(-a.y, a.x) * d.y * 0.18;
    float high = base;
    high = max(high, pillar(a, vec2(0.895, 0.446), 0.46, 0.17));
    high = max(high, pillar(a, vec2(0.770, 0.638), 0.31, 0.11));
    high = max(high, pillar(a, vec2(0.970, 0.180), 0.22, 0.13));
    high = max(high, pillar(a, vec2(-0.900, 0.435), 0.42, 0.16));
    high = max(high, pillar(a, vec2(-0.990, 0.100), 0.28, 0.12));
    high = max(high, pillar(a, vec2(0.110, -0.994), 0.38, 0.16));
    high = max(high, pillar(a, vec2(-0.170, -0.985), 0.30, 0.11));
    return 0.02 + high - d.y + (tex - 0.5) * 0.34;
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.5;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.030, 0.016, 0.085), vec3(0.010, 0.008, 0.036));
    if (d.y > -0.06 && power > 0.0) {
        // three young star clusters light it
        vec3 sunA = aim(0.80, 0.86);
        vec3 sunB = aim(3.05, 0.80);
        vec3 sunC = aim(5.00, 0.90);
        float na = exp((dot(d, sunA) - 1.0) * 5.0);
        float nb = exp((dot(d, sunB) - 1.0) * 5.0);
        float nc = exp((dot(d, sunC) - 1.0) * 5.0);
        vec3 sun = normalize(sunA * na * na + sunB * nb * nb + sunC * nc * nc);
        float light = na + nb * 0.85 + nc * 0.85;

        vec3 toward = normalize(sun - d * dot(sun, d) + vec3(0.0, 0.001, 0.0));

        vec3 p = d * 2.0;
        vec3 flow = vec3(t * 0.010, -t * 0.006, t * 0.008);
        vec3 w = 0.5 * sin(p.yzx * 1.9 + vec3(1.0, 4.0, 2.0) + t * 0.012) + 0.22 * sin(p.zxy * 4.7 + vec3(5.0, 0.0, 3.0) - t * 0.02);

        // dust in front, a soft body with light wrapped round its edges
        float cover = 0.0;
        float boil = 0.0;
        vec3 mass = vec3(0.0);
        float low = smoothstep(0.68, 0.54, d.y);
        if (low > 0.0) {
            vec3 d2 = normalize(d + toward * 0.040);
            vec3 sway = w * 0.6 + vec3(0.0, -t * 0.006, 0.0);
            vec3 k = vec3(6.4, 4.6, 6.4);
            float g1 = fbm(d * k + sway, 5);
            float g2 = fbm(d2 * k + sway, 3);
            vec2 a = d.xz / max(length(d.xz), 0.05) + w.xz * 0.12 + (g1 - 0.5) * vec2(0.075, -0.055);
            float teeth = noise3(vec3(a * 7.5 + 9.0, 3.0));
            float base = 0.21 * noise3(vec3(a * 2.3 + 3.0, 7.0)) + 0.16 * teeth * teeth;
            vec3 z = d * 6.5 + sway * 0.7;
            vec2 curl = (vec2(noise3(z + 60.0), noise3(z + 90.0)) - 0.5) * 0.055 + (vec2(noise3(z * 2.6 + 20.0), noise3(z * 2.6 + 40.0)) - 0.5) * 0.045;
            float f1 = dust(d, w, curl, g1, base);
            float f2 = dust(d2, w, curl, g2, base);
            cover = (1.0 - exp(-max(f1 + 0.022, 0.0) * 30.0)) * low;
            float slope = sat((f1 - f2) * 10.0 + 0.06);
            float deep = max(f1, 0.0);
            float edge = exp(-deep * 22.0) * slope;
            mass = mix(vec3(0.022, 0.012, 0.040), vec3(0.330, 0.105, 0.150), sat((g1 - g2) * 6.5 + 0.28) * (0.45 + 0.55 * exp(-deep * 5.0)));
            mass += (vec3(1.0, 0.42, 0.32) * edge * 0.60 + vec3(1.0, 0.76, 0.62) * edge * edge * edge * 1.10) * (0.35 + 0.85 * light);
            boil = exp(-max(-f1, 0.0) * 15.0) * slope * low * (0.4 + light);
        }

        vec3 sky = vec3(0.0);
        if (cover < 0.985) {
        // gas: lumps on lumps, softly bent; the side that looks at the stars is brighter, so it has a body
        vec3 q = p + w * 0.30;
        float n1 = fbm(q * 1.55 + flow, 5);
        float n1b = fbm((q + toward * 0.11) * 1.55 + flow, 2);
        float shape = sat((n1 - n1b) * 4.2 + 0.42);
        vec3 q2 = q * 3.1 + 30.0 - flow * 1.6;
        float n2 = fbm(q2, 4);
        float n3 = noise3(q * 1.05 + 70.0);
        float r1 = noise3(TURN * q2 * 4.4 + vec3(11.0) + n2 * 1.2);
        float r2 = noise3(q2 * 10.5 + 41.0);
        float thread = smoothstep(0.22, 0.80, r1 * 0.62 + r2 * 0.38);

        vec3 violet = mix(Primary.rgb, vec3(0.42, 0.16, 0.95), 0.55);
        vec3 rose = vec3(1.0, 0.18, 0.42);
        vec3 teal = vec3(0.10, 0.62, 0.80);
        float hot = na * na + nb * nb + nc * nc;
        float body = smoothstep(0.36, 0.70, n1);
        // far layer: a wide even glow; near layers: lumps of gas with a lit and a shaded side
        vec3 glow = mix(violet, vec3(0.20, 0.24, 0.95), smoothstep(0.35, 0.65, n3)) * (0.10 + 0.34 * n2) * (0.18 + 0.75 * light);
        glow += mix(violet, rose, smoothstep(0.36, 0.62, n3 + (n2 - 0.5) * 0.5)) * body * (0.10 + 1.25 * shape * shape) * (0.22 + 0.95 * light);
        glow += teal * smoothstep(0.62, 0.34, n1) * smoothstep(0.30, 0.66, n2) * hot * 1.15;
        glow += vec3(1.0, 0.66, 0.72) * smoothstep(0.10, 0.0, abs(n1 - 0.46)) * shape * hot * 0.42;
        glow += vec3(0.82, 0.90, 1.0) * (pow(na, 7.0) + pow(nb, 7.0) + pow(nc, 7.0)) * (0.16 + 0.30 * n2);
        glow *= mix(0.60 + 0.60 * thread, 0.76 + 0.38 * thread, sat(hot * 1.3));
        // wide calm places between the bright ones
        glow *= 0.30 + 0.95 * smoothstep(0.26, 0.62, noise3(d * 1.7 + vec3(12.0, 0.0, t * 0.006)) * 0.55 + light * 0.42);
        // dark clouds between the layers
        float veil = 0.85 * smoothstep(0.50, 0.30, n2 * 0.60 + (1.0 - n1) * 0.40 - 0.01 + 0.06 * r1 + 0.04 * r2);
        glow *= exp(-veil * vec3(1.9, 2.3, 2.0));

        // stars shine through
        vec3 cq = cube(d);
        float clear = smoothstep(0.02, 0.2, d.y);
        vec3 star = starDust(d, cq, 200.0, 0.26, 0.00110, 6.0, 0.0) * 0.8;
        star += starDust(d, cq, 80.0, 0.22, 0.00145, 6.0, 0.35) * 1.3;
        star += starBright(d, cq, 15.0, 0.16 + 0.55 * sat(light - 0.45)) * 1.15;
        sky = glow * smoothstep(-0.02, 0.12, d.y) * 1.25 + star * clear * (1.0 - 0.55 * veil);

        // gas boils off the lit edges of the dust
        sky += mix(rose, vec3(1.0, 0.70, 0.62), 0.45) * boil * (0.10 + 0.55 * thread) * 0.55;
        }
        mass += mix(Primary.rgb, vec3(0.42, 0.16, 0.95), 0.55) * 0.10 * exp(-max(d.y, 0.0) * 5.0);
        sky = mix(sky, mass, cover);
        sky = 1.0 - exp(-sky * 1.35);
        vec3 all = col * 0.5 + sky;
        all = mix(all, Horizon.rgb, 0.92 * exp(-max(d.y, 0.0) * 13.0));
        col = mix(col, all, power);
    }
    finish(col, d);
}
