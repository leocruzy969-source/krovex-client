#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Starfield: the Milky Way as a long exposure photograph shows it. A bright core low on one side, the band climbs over you with dark
// dust lanes in it, countless fine stars; on the quiet sides constellations draw themselves and shooting stars pass.

const vec3 CORE = vec3(0.7431, 0.4350, 0.5085);

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 sheet(vec3 d, vec3 c, float az) {
    vec3 e = vec3(-sin(az), 0.0, cos(az));
    return vec2(dot(d, e), dot(d, cross(e, c))) / max(dot(d, c), 0.05);
}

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
    float a = exp(-q * q) * on + exp(-gap * gap * 0.6);
    float b = exp(-q * q * 0.07) * on * 0.30 + exp(-gap * 0.24) * 0.30;
    return vec2(a, b) * shine;
}

vec2 knot(float i, float seed) {
    return vec2(-0.25 + 0.10 * i + 0.05 * (hash2(vec2(i, seed)) - 0.5), 0.26 * (hash2(vec2(i + 9.0, seed)) - 0.5) + 0.05 * (mod(i, 2.0) * 2.0 - 1.0));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.3;
    vec3 col = gradient(d.y * 1.2, Horizon.rgb, vec3(0.030, 0.046, 0.125), vec3(0.008, 0.013, 0.045));
    if (d.y > -0.06 && power > 0.0) {
        // along = runs with the band, pole = across it
        vec3 along = normalize(vec3(0.30, 0.62, -0.95) - CORE * dot(vec3(0.30, 0.62, -0.95), CORE));
        vec3 pole = cross(CORE, along);
        float c = dot(d, CORE);
        float lat = dot(d, pole);
        vec3 p = vec3(c, dot(d, along), lat);

        // edges of the band wander
        float bend = fbm(p * 2.6 + 3.0, 3) - 0.5;
        float fine = fbm(p * vec3(9.0, 9.0, 13.0) + bend * 3.0, 4);
        float y = lat + bend * 0.16;
        float core = exp((c - 1.0) * 5.5);
        float wide = 0.150 + 0.085 * core;
        float body = exp(-y * y / (wide * wide));
        float veil = exp(-abs(lat) * 4.2) * 0.30;
        float bulge = exp((c - 1.0) * 26.0 - lat * lat * 10.0);

        // dust: long dark rivers that split the band, torn into feathers
        vec3 w = p + (vec3(noise3(p * 4.0), noise3(p * 4.0 + 30.0), noise3(p * 4.0 + 60.0)) - 0.5) * 0.24;
        float river = 1.0 - abs(noise3(w * vec3(3.1, 3.1, 8.0) + 12.0) * 2.0 - 1.0);
        float small = 1.0 - abs(noise3(w * vec3(8.5, 8.5, 17.0) + 41.0) * 2.0 - 1.0);
        float hair = fbm(w * vec3(17.0, 17.0, 32.0), 2);
        float mid = y + 0.018 + 0.06 * (noise3(p * 3.0 + 70.0) - 0.5);
        float lane = exp(-mid * mid / (0.0026 + 0.0030 * core));
        float dust = river * river * 0.75 + small * 0.34 + hair * 0.55 + lane * 0.72;
        dust = smoothstep(0.80, 1.55, dust) * smoothstep(0.30, 0.06, abs(y));

        float glow = body * (0.30 + 1.05 * smoothstep(0.30, 0.75, fine)) * (0.66 + 0.75 * core) + bulge * 0.62;
        // slow breathing light that travels along the band
        glow *= 0.92 + 0.16 * noise3(vec3(p.xy * 3.0 - t * vec2(0.05, 0.08), t * 0.05));
        vec3 arms = mix(vec3(0.40, 0.53, 0.90), vec3(0.62, 0.55, 0.86), smoothstep(0.35, 0.7, noise3(p * 4.0 + 90.0)));
        vec3 warm = vec3(1.0, 0.80, 0.56);
        vec3 hue = mix(arms, warm, sat(core * 1.05 + bulge * 0.5));
        vec3 band = hue * Primary.rgb * glow * 0.68;
        band = mix(band, band * vec3(0.20, 0.125, 0.11) + vec3(0.012, 0.009, 0.012) * body, dust * 0.93);
        // lit brown edges of the dust
        band += vec3(0.50, 0.23, 0.13) * dust * (1.0 - dust) * glow * 1.0;
        // pink gas clouds sit in the band
        vec3 g = p * 7.0 + 5.0;
        float gas = smoothstep(0.70, 0.92, noise3(g) * 0.75 + fine * 0.35) * exp(-y * y * 46.0);
        band += vec3(0.95, 0.24, 0.42) * gas * 0.50 * (1.0 - dust * 0.8);
        band += veil * vec3(0.10, 0.13, 0.26);

        // haze far from the band so that no side is empty: faint coloured airglow in bands
        float air = fbm(vec3(d.x * 2.2, d.y * 4.5, d.z * 2.2) + vec3(t * 0.010, 0.0, t * 0.006), 3);
        col += vec3(0.030, 0.085, 0.100) * smoothstep(0.30, 0.8, air) * exp(-max(d.y, 0.0) * 2.6) * 1.5 * power;
        // two glowing gas clouds on the quiet half
        for (int i = 0; i < 2; i++) {
            vec3 m = i == 0 ? vec3(-0.5230, 0.5646, 0.6384) : vec3(0.0100, 0.9120, 0.4100);
            float r = length(d - m);
            if (r > 0.46) continue;
            vec3 b = d * 6.0 + float(i) * 17.0;
            float w1 = fbm(b + t * 0.004, 3);
            float w2 = fbm(b * vec3(1.6, 2.2, 1.6) + w1 * 3.2, 4);
            float shape = smoothstep(0.46, 0.06, r + (w1 - 0.5) * 0.46);
            float lit = smoothstep(0.30, 0.78, w2);
            float fold = 1.0 - abs(w2 * 2.0 - 1.0);
            vec3 hue2 = mix(vec3(0.16, 0.26, 0.74), vec3(0.80, 0.16, 0.36), smoothstep(0.30, 0.66, w1 + r * 0.5 - 0.1));
            col += hue2 * shape * shape * (0.12 + lit * lit * 0.75) * (0.55 + 0.6 * fold) * 0.62 * power;
        }
        col += band * power;

        // stars: the finest ones crowd in the band
        float crowd = sat(body * (0.95 + 0.8 * core) + bulge) * (1.0 - dust * 0.86);
        float clear = smoothstep(0.0, 0.16, d.y);
        vec2 s1 = stars(d, 260.0, 0.10 + 0.55 * crowd, 0.0);
        vec2 s2 = stars(d.zxy, 165.0, 0.13 + 0.40 * crowd, 0.25);
        vec2 s3 = stars(d.yzx, 92.0, 0.13 + 0.10 * crowd, 0.35);
        vec2 s4 = stars(d, 44.0, 0.11, 0.35);
        vec3 star = s1.x * mix(vec3(0.75, 0.84, 1.0), vec3(1.0, 0.88, 0.74), 0.3 + 0.7 * core) * 0.55;
        star += s2.x * mix(vec3(0.74, 0.85, 1.0), vec3(1.0, 0.86, 0.70), step(0.55, s2.y)) * 0.75;
        star += s3.x * mix(vec3(0.72, 0.84, 1.0), vec3(1.0, 0.84, 0.66), step(0.6, s3.y)) * 1.05;
        star += s4.x * s4.x * mix(vec3(0.68, 0.82, 1.0), vec3(1.0, 0.80, 0.60), step(0.62, s4.y)) * 1.3;

        // a few very bright ones with a halo and a soft cross; a wave of light wanders and they answer
        vec3 q3 = d * 11.0;
        vec3 cell = floor(q3);
        vec3 rnd = hash33(cell + 4.0);
        if (rnd.x < 0.20) {
            vec3 m = normalize(cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.4);
            vec3 e = normalize(vec3(-m.z, 0.0, m.x) + vec3(0.0001, 0.0, 0.0));
            vec2 q = abs(vec2(dot(d, e), dot(d, cross(m, e)))) * 11.0;
            float wave = 0.5 + 0.5 * sin(t * (0.6 + 0.5 * rnd.z) - rnd.y * 30.0 + m.x * 3.0);
            wave = 0.25 + 0.75 * wave * wave;
            float r = length(q);
            float shape = exp(-r * r * 1500.0) * 1.6 + exp(-r * 19.0) * 0.30;
            shape += (exp(-q.x * 120.0 - q.y * 17.0) + exp(-q.y * 120.0 - q.x * 17.0)) * 0.55 * wave;
            shape *= 1.0 - smoothstep(0.18, 0.30, r);
            star += shape * (0.45 + 0.6 * rnd.y) * mix(vec3(0.60, 0.78, 1.0), vec3(1.0, 0.80, 0.58), step(0.6, rnd.z));
        }
        // a small far galaxy on the side the band leaves free
        vec3 far = aim(3.95, 0.62);
        if (dot(d, far) > 0.97) {
            vec2 q = sheet(d, far, 3.95);
            q = vec2(q.x * 0.82 + q.y * 0.57, -q.x * 0.57 + q.y * 0.82);
            float r = length(q * vec2(1.0, 3.3));
            float ringN = noise2(q * vec2(60.0, 190.0) + 20.0);
            star += vec3(0.66, 0.66, 0.92) * exp(-r * 22.0) * (0.55 + 0.35 * ringN) * smoothstep(0.20, 0.10, r) + vec3(1.0, 0.86, 0.66) * exp(-r * 95.0) * 0.9;
        }
        // constellations on the quiet sides
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float az = 1.95 + k * 1.02 + step(1.5, k) * 0.55;
            vec3 m = aim(az, 0.46 + 0.14 * sin(k * 2.4));
            if (dot(d, m) < 0.93) continue;
            float clock = t / 17.0 + k * 0.618 + 0.35;
            float s = fract(clock) * 17.0;
            float lap = mod(floor(clock), 500.0) + k * 31.0;
            float show = smoothstep(0.0, 0.8, s) * (1.0 - smoothstep(12.0, 15.5, s));
            if (show <= 0.0) continue;
            vec2 q = sheet(d, m, az);
            vec2 a = knot(0.0, lap);
            float line = 0.0;
            float dots = 0.0;
            for (int j = 0; j < 6; j++) {
                float n = float(j);
                float born = smoothstep(0.0, 0.5, s - n * 0.85);
                float r = length(q - a);
                dots += born * (exp(-r * r * 90000.0) * 1.2 + exp(-r * 190.0) * 0.5);
                if (j < 5) {
                    vec2 b = knot(n + 1.0, lap);
                    float grown = sat((s - n * 0.85) / 0.85);
                    vec2 ab = b - a;
                    float h = dot(q - a, ab) / dot(ab, ab);
                    float off = length(q - a - ab * clamp(h, 0.0, grown));
                    float ends = smoothstep(0.03, 0.16, h) * (1.0 - smoothstep(0.84, 0.97, h));
                    line += step(0.001, grown) * ends * (exp(-off * off * 900000.0) * 0.40 + exp(-off * 260.0) * 0.11);
                    a = b;
                }
            }
            star += show * (line * vec3(0.45, 0.66, 1.0) + dots * vec3(0.84, 0.92, 1.0));
        }
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float period = 6.5 + k * 1.3;
            float clock = t / period + k * 0.37;
            float s = fract(clock) * period;
            if (s > 1.5) continue;
            float lap = mod(floor(clock), 1000.0);
            float az = (k * 0.25 + 0.25 * hash2(vec2(lap, k))) * TAU;
            vec3 from = aim(az, 0.50 + 0.55 * hash2(vec2(lap, k + 7.0)));
            vec3 e = vec3(-sin(az), 0.0, cos(az)) * (hash2(vec2(lap, k + 3.0)) < 0.5 ? -1.0 : 1.0);
            vec3 way = normalize(e - vec3(0.0, 0.5, 0.0));
            way = normalize(way - from * dot(way, from));
            vec2 z = streak(d, from, way, 0.50, 0.0024, s / 1.5);
            star += z.x * vec3(0.95, 0.98, 1.0) + z.y * vec3(0.45, 0.66, 1.0);
        }
        col += star * clear * power;
        col = mix(col, Horizon.rgb, 0.85 * exp(-max(d.y, 0.0) * 13.0));
        col = col / (1.0 + 0.22 * max(max(col.r, col.g), col.b));
        col *= 1.10;
    }
    finish(col, d);
}
