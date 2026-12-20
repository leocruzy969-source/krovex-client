#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Prism: huge clear crystals hang and slowly turn over bright clouds. Light breaks in them into pure colours, and a crisp double
// rainbow stands behind them.

const vec3 SUN = vec3(-0.7010, 0.5227, -0.4852);
const vec3 BOW = vec3(0.8192, -0.1197, 0.5608);

// Cauliflower noise: round bumps with sharp creases between them, bumps on bumps. 0..1
float billow(vec3 p, int octaves) {
    float sum = 0.0;
    float amp = 0.5;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(p) * 2.0 - 1.0;
        sum += amp * sqrt(n * n + 0.004);
        total += amp;
        p = TURN * p * 2.13 + 5.3;
        amp *= 0.52;
    }
    return sum / total;
}

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 sheet(vec3 d, vec3 c, float az) {
    vec3 e = vec3(-sin(az), 0.0, cos(az));
    return vec2(dot(d, e), dot(d, cross(e, c))) / max(dot(d, c), 0.05);
}

// One ring of standing clouds. x = how much sunlight, y = cover, z = how thin (edge), w = big shape
vec4 bank(vec3 d, vec3 sun, float freq, float tall, float seed, float t) {
    vec3 p = vec3(d.x, d.y * 1.15, d.z) * freq + seed + vec3(t * 0.004, 0.0, -t * 0.003) * freq;
    float big = noise3(p * 0.36) * 0.70 + noise3(p * 0.85 + 5.0) * 0.30;
    float reach = tall * (0.25 + 1.65 * smoothstep(0.30, 0.72, big));
    float rise = (reach - d.y) / (0.22 * tall + 0.05);
    if (rise < -1.3) return vec4(0.0);
    float s1 = noise3(p * 0.9) - 0.5;
    float s2 = noise3(p * 0.9 + 31.0) - 0.5;
    vec3 swirl = vec3(s1, s2, s2 - s1);
    vec3 q = p * 1.35 + swirl * 0.45 + vec3(0.0, -t * 0.010, 0.0);
    if (rise < -0.9) return vec4(0.0);
    float k = billow(q, 4);
    float dens = k * 1.15 + min(rise, 1.5) * 0.30;
    float cover = smoothstep(0.400, 0.465, dens);
    if (cover <= 0.0) return vec4(0.0);
    vec3 to = sun - d * dot(sun, d);
    to = normalize(to + vec3(0.0, 0.18, 0.0));
    float face = (k - billow(q + to * 0.10, 3)) * 2.6 + (k - billow(q + to * 0.34, 1)) * 1.5;
    float thin = 1.0 - smoothstep(0.40, 0.62, dens);
    return vec4(sat(0.46 + face + thin * 0.16), cover, thin, dens);
}

// colours of the rainbow, x = 0 red .. 1 violet
vec3 spectrum(float x) {
    vec3 c = vec3(smoothstep(0.52, 0.26, x) + 0.42 * smoothstep(0.80, 1.0, x), smoothstep(0.04, 0.34, x) * smoothstep(0.80, 0.50, x), smoothstep(0.46, 0.70, x));
    return c * smoothstep(-0.12, 0.08, x) * smoothstep(1.14, 0.92, x);
}

// what a ray sees through the glass: bright sky, darker low, the sun
vec3 around(vec3 r) {
    vec3 c = mix(vec3(0.80, 0.90, 1.0), vec3(0.22, 0.46, 0.92), smoothstep(-0.2, 0.8, r.y));
    c = mix(c, vec3(0.50, 0.66, 0.93), smoothstep(0.0, -0.7, r.y));
    float s = max(dot(r, SUN), 0.0);
    return c + vec3(1.0, 0.98, 0.92) * (pow(s, 10.0) * 0.28 + pow(s, 120.0) * 1.5);
}

// A long crystal: six sides and two tips. o = ray start, d = ray, both turned into its own space. Returns colour and cover.
vec4 crystal(vec3 o, vec3 d, float girth, float tall, float seed, float t, float soft) {
    float tn = -1000.0;
    float tf = 1000.0;
    float second = -1000.0;
    vec3 nn = vec3(0.0, 0.0, 1.0);
    vec3 nf = vec3(0.0, 0.0, 1.0);
    for (int i = 0; i < 9; i++) {
        float a = float(i) * 1.0472 + 0.2;
        vec3 n = i < 3 ? vec3(cos(a), 0.0, sin(a)) : (i < 6 ? vec3(cos(a) * 0.878, 0.479, sin(a) * 0.878) : vec3(cos(a) * 0.878, -0.479, sin(a) * 0.878));
        float w = i < 3 ? girth : 0.479 * tall + girth * 0.16 * sin(a * 2.0 + seed);
        float no = dot(n, o);
        float nd = dot(n, d);
        nd = abs(nd) < 0.0001 ? 0.0001 : nd;
        float t0 = (-no - w * sign(nd)) / nd;
        float t1 = (-no + w * sign(nd)) / nd;
        if (t0 > tn) { second = tn; tn = t0; nn = -n * sign(nd); }
        else second = max(second, t0);
        if (t1 < tf) { tf = t1; nf = -n * sign(nd); }
    }
    if (tf <= tn) return vec4(0.0);
    float deep = tf - tn;
    vec3 refl = reflect(d, nn);
    vec3 in1 = refract(d, nn, 0.70);
    // meet the far wall of the bent ray roughly: the wall of the straight ray is close enough
    vec3 in2 = reflect(in1, nf);
    float facing = max(-dot(d, nn), 0.0);
    float fres = 0.06 + 0.94 * pow(1.0 - facing, 4.0);
    // each colour leaves at its own angle
    float bend = dot(in2, vec3(0.62, 0.54, -0.57)) * 2.6 + dot(in1, vec3(-0.4, 0.8, 0.3)) * 1.3 + deep * 0.5 / girth + dot(o + d * tf, vec3(0.75, 0.55, -0.65)) * 0.62 / girth + seed + t * 0.02;
    float hue = fract(bend * 0.62);
    vec3 fire = clamp(0.48 + 0.72 * cos(TAU * (hue - vec3(0.0, 0.34, 0.68))), 0.0, 1.0);
    float strong = 0.42 + 0.40 * sin(bend * 2.0 + nf.x * 4.0);
    vec3 body = mix(around(in1), around(in2), 0.45) * vec3(0.86, 0.94, 1.0);
    body = mix(body, fire * 1.05 + vec3(0.10), sat(strong) * 0.80);
    body *= 0.80 + 0.30 * sat(dot(nn, SUN) * 0.5 + 0.5);
    vec3 col = mix(body, around(refl), sat(fres * 0.85));
    float shine = pow(max(dot(refl, SUN), 0.0), 60.0);
    col += vec3(1.0) * shine * 1.3;
    // edges: two front faces meet, two back faces meet, the outline
    float edge = 1.0 - smoothstep(0.0, soft * 5.0 + girth * 0.05, (tn - second) * max(facing, 0.25));
    col += vec3(0.95, 0.98, 1.0) * edge * 0.45;
    float rim = 1.0 - smoothstep(0.0, girth * 0.30, deep);
    col = mix(col, vec3(1.0), rim * 0.35);
    return vec4(col, smoothstep(0.0, soft * 6.0, deep) * 0.96);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y * 1.1, Horizon.rgb, vec3(0.50, 0.73, 0.97), vec3(0.19, 0.42, 0.86));
    if (d.y > -0.07 && power > 0.0) {
        float up = max(d.y, 0.0);
        vec3 sky = mix(col, mix(col, Secondary.rgb, 0.45), smoothstep(0.1, 0.8, d.y));
        float ball = length(d - SUN);
        sky += vec3(1.0, 0.97, 0.90) * (exp(-ball * 3.0) * 0.30 + exp(-ball * 14.0) * 0.6);
        sky = mix(sky, vec3(1.0), smoothstep(0.066, 0.058, ball));

        // high thin sheet with mother of pearl colours
        vec2 f = d.xz / (up + 0.52) * 1.6;
        vec3 p = vec3(f.x + t * 0.006, t * 0.005, f.y * 1.4);
        vec3 w = vec3(noise3(p * 1.1), 0.0, noise3(p * 1.1 + 30.0)) - 0.5;
        float thin = fbm(p * vec3(1.2, 1.0, 1.9) + w * 1.6, 3);
        float hair = fbm(p * vec3(2.6, 1.0, 8.0) + w * 5.0, 2);
        float sheet2 = smoothstep(0.42, 0.72, thin) * smoothstep(0.08, 0.30, ball) * (0.35 + 0.9 * smoothstep(0.3, 0.75, hair)) * smoothstep(0.10, 0.34, d.y);
        float film = thin * 3.4 + w.x * 1.6 - t * 0.012;
        vec3 pearl = 0.5 + 0.5 * cos(TAU * (film + vec3(0.0, 0.33, 0.67)));
        sky = mix(sky, mix(vec3(0.97, 0.98, 1.0), pearl, 0.36 * smoothstep(0.95, 0.35, sheet2)), sat(sheet2) * 0.72);

        // the double rainbow, light runs along it
        float ang = acos(clamp(dot(d, BOW), -1.0, 1.0));
        float x1 = (0.742 - ang) / 0.056;
        float x2 = (ang - 0.905) / 0.070;
        float run = 0.86 + 0.14 * sin(atan(dot(d, vec3(-0.5648, 0.0, 0.8252)), d.y + 0.12) * 3.0 - t * 0.5);
        float hold = smoothstep(0.0, 0.14, d.y);
        sky += vec3(0.085, 0.090, 0.095) * smoothstep(0.71, 0.66, ang) * hold;
        sky *= 1.0 - 0.06 * smoothstep(0.740, 0.755, ang) * smoothstep(0.91, 0.89, ang) * hold;
        vec3 bow = spectrum(x1);
        float a1 = smoothstep(-0.10, 0.12, x1) * smoothstep(1.12, 0.90, x1) * hold * run;
        sky = mix(sky, bow * 0.86 + vec3(0.14), a1 * 0.74);
        float x3 = fract((0.684 - ang) / 0.020);
        float a3 = smoothstep(0.684, 0.680, ang) * smoothstep(0.640, 0.682, ang) * hold;
        sky += (spectrum(x3) - 0.3) * a3 * 0.14;
        vec3 bow2 = spectrum(x2);
        float a2 = smoothstep(-0.10, 0.15, x2) * smoothstep(1.12, 0.88, x2) * hold;
        sky = mix(sky, bow2 * 0.95 + vec3(0.05), a2 * 0.30);
        // an upside down bow high on the side of the sun
        float ang2 = acos(clamp(d.y, -1.0, 1.0));
        float x4 = (0.50 - ang2) / 0.050;
        float part = smoothstep(0.25, 0.95, dot(d.xz, SUN.xz) / max(length(d.xz) * length(SUN.xz), 0.01));
        sky = mix(sky, spectrum(1.0 - x4) + vec3(0.05), smoothstep(-0.1, 0.15, x4) * smoothstep(1.1, 0.85, x4) * part * 0.50);

        // far clouds, crystals, near clouds
        for (int layer = 0; layer < 2; layer++) {
            if (d.y < 0.60) {
                vec4 b = layer == 0 ? bank(d, SUN, 7.0, 0.16, 71.0, t) : bank(d, SUN, 3.7, 0.205, 13.0, t * 1.5);
                if (b.y > 0.0) {
                    vec3 c = mix(vec3(0.52, 0.66, 0.90), vec3(0.80, 0.88, 0.99), smoothstep(0.10, 0.48, b.x));
                    c = mix(c, vec3(1.0), smoothstep(0.42, 0.80, b.x));
                    // spilled colours on the cloud tops
                    float spill = noise3(d * 4.0 + vec3(t * 0.03, 0.0, 9.0));
                    vec3 tint = spectrum(fract(noise3(d * 3.0 + 50.0) * 2.5 + d.y * 2.0 + t * 0.02));
                    c = mix(c, c * 0.62 + tint * 0.46, smoothstep(0.52, 0.80, spill) * 0.62 * smoothstep(0.25, 0.7, b.x));
                    c = mix(c, Horizon.rgb, 0.72 * exp(-up * 8.0));
                    sky = mix(sky, c, b.y * 0.98);
                }
            }
            if (layer == 0) {
                // the great one, and one smaller in each eighth of the sky
                float part8 = 1.0 + mod(floor((atan(d.z, d.x) - 0.64) / 0.7854 - 0.5 + 0.5), 8.0);
                for (int i = 0; i < 2; i++) {
                    float k = i == 1 ? 0.0 : part8;
                    float big = i == 1 ? 1.0 : 0.30 + 0.38 * hash1(k + 11.0);
                    float az = i == 1 ? 0.64 : 0.64 + (k - 0.5) * 0.7854 + 0.09 * sin(k * 7.0);
                    float el = i == 1 ? 0.52 : 0.46 + 0.28 * sin(k * 2.3 + 1.0);
                    el += 0.014 * sin(t * 0.22 + k * 1.9);
                    vec3 m = aim(az, el);
                    float girth = 0.085 * big;
                    float tall = 0.27 * big;
                    if (dot(d, m) < cos(tall * 1.12)) continue;
                    // its own axes: leaning and slowly turning
                    float tl = 0.30 * sin(k * 3.1 + 0.6) + 0.05 * sin(t * 0.17 + k);
                    vec3 side = vec3(-sin(az), 0.0, cos(az));
                    vec3 over = cross(side, m);
                    vec3 ay = normalize(over * cos(tl) + side * sin(tl) + m * 0.22 * sin(k * 1.7 + 2.0));
                    vec3 ax = normalize(cross(ay, m));
                    vec3 az2 = cross(ax, ay);
                    float spin = t * (0.10 + 0.05 * hash1(k + 5.0)) + k * 2.0;
                    float cs = cos(spin);
                    float sn = sin(spin);
                    vec3 bx = ax * cs + az2 * sn;
                    vec3 bz = az2 * cs - ax * sn;
                    vec3 o = -m;
                    vec3 lo = vec3(dot(o, bx), dot(o, ay), dot(o, bz));
                    vec3 ld = vec3(dot(d, bx), dot(d, ay), dot(d, bz));
                    vec4 g = crystal(lo, ld, girth, tall, k * 1.37, t, 0.0012);
                    float gone = 0.12 * (1.0 - big);
                    sky = mix(sky, mix(g.rgb, vec3(0.86, 0.93, 1.0), gone), g.a);
                }
            }
        }
        // glints in the air
        vec3 g = d * 15.0;
        vec3 cell = floor(g);
        vec3 rnd = hash33(cell + 4.0);
        if (rnd.x < 0.12) {
            vec3 m = normalize(cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.4);
            vec3 e = normalize(vec3(-m.z, 0.0, m.x) + vec3(0.0001, 0.0, 0.0));
            vec2 z = abs(vec2(dot(d, e), dot(d, cross(m, e)))) * 15.0;
            float wave = pow(0.5 + 0.5 * sin(t * (0.6 + 0.5 * rnd.z) + rnd.y * 40.0), 8.0);
            float shape = exp(-dot(z, z) * 500.0) + (exp(-z.x * 90.0 - z.y * 11.0) + exp(-z.y * 90.0 - z.x * 11.0)) * 0.7;
            sky += (vec3(0.7) + 0.3 * spectrum(rnd.y)) * shape * wave * (1.0 - smoothstep(0.2, 0.34, length(z))) * smoothstep(0.05, 0.25, d.y) * 0.9;
        }
        sky = min(sky, vec3(1.0));
        sky = mix(sky, Horizon.rgb, 0.90 * exp(-up * 24.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
