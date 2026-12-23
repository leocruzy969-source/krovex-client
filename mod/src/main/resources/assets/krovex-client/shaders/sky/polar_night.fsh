#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Polar Night: the long blue twilight of the far north. The sun stays under the edge of the world and leaves a soft band of light there,
// pale snow mountains stand in the haze, one thin aurora arch hangs far away and fine ice glitters in the air.

const vec2 SUN = vec2(0.980, 0.199);
const vec3 ARCH = vec3(0.330, -0.866, 0.375);

// The few brightest stars: a sharp point with a little shine around it. rgb = light
vec3 gems(vec3 d, float scale, float amount) {
    vec3 cell = floor(d * scale);
    vec3 rnd = hash33(cell + 71.0);
    if (rnd.x > amount) return vec3(0.0);
    vec3 centre = cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.4;
    float off = length(cross(d, normalize(centre)));
    float size = 0.0010 + 0.0008 * rnd.y;
    float core = exp(-off * off / (size * size));
    float shine = max(exp(-off / (size * 2.6)) - 0.06, 0.0) * 0.38;
    float beat = 0.82 + 0.18 * sin(Clock.x * (0.7 + 1.9 * rnd.z) + rnd.y * 40.0);
    vec3 hue = mix(vec3(0.72, 0.85, 1.0), vec3(1.0, 0.90, 0.76), smoothstep(0.55, 0.95, rnd.z));
    return (vec3(core) + hue * shine) * (0.45 + 0.75 * rnd.y) * beat;
}

float ridge(vec3 p) { return 1.0 - abs(noise3(p) * 2.0 - 1.0); }

float crest(vec2 ring, float freq, float seed) {
    vec3 p = vec3(ring * freq + 0.4, seed);
    return ridge(p) * 0.50 + ridge(vec3(p.xy * 2.3 + 0.3, seed + 3.0)) * 0.27 + ridge(vec3(p.yx * 5.3 + 0.2, seed + 6.0)) * 0.14 + ridge(vec3(p.xy * 12.7, seed + 9.0)) * 0.06 + noise3(vec3(p.yx * 31.0, seed + 12.0)) * 0.03;
}

// folds of the snow slopes under a crest
float slopes(vec2 ring, float below, float seed) {
    vec3 p = TURN * vec3(ring * 13.0, below * 9.0 + seed);
    return ridge(p) * 0.52 + ridge(p.yxz * 2.3 + 4.0) * 0.29 + ridge(p * 5.1 + 9.0) * 0.19;
}

// one aurora arch: a wide even ring around a point below the edge of the world. x = light, y = height in it 0..1
vec2 arch(vec3 d, float size, float thick, float seed, float t) {
    float around = dot(d, vec3(0.751, 0.0, -0.660));
    float bend = 0.034 * sin(around * 3.3 + seed + t * 0.05) + 0.013 * sin(around * 9.7 - t * 0.09 + seed * 2.0);
    float x = (size + bend - dot(d, ARCH)) / thick;
    if (x < -0.3 || x > 5.0) return vec2(0.0);
    float rays = noise2(vec2(around * 34.0 + seed, t * 0.12)) * 0.6 + noise2(vec2(around * 83.0 - seed, 9.0 + t * 0.19)) * 0.4;
    float body = smoothstep(-0.14, 0.22, x) * exp(-max(x, 0.0) * (1.9 - 1.0 * rays));
    float broad = 0.55 + 0.75 * noise2(vec2(around * 2.6 + seed + t * 0.02, seed));
    return vec2(body * broad * (0.72 + 0.55 * rays), sat(x * 0.33));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 col = gradient(d.y * 1.15, Horizon.rgb, vec3(0.034, 0.085, 0.235), vec3(0.008, 0.021, 0.082));

    if (d.y > -0.08 && power > 0.0) {
        float up = max(d.y, 0.0);
        float level = max(length(d.xz), 0.05);
        vec2 ring = d.xz / level;
        float el = d.y / level;
        float side = 0.5 + 0.5 * dot(ring, SUN);
        side *= side;

        // the band of light: cold and pale all around, a breath of rose where the sun is, a violet belt over it
        vec3 sky = col;
        float low = exp(-up * 7.5);
        sky += vec3(0.120, 0.300, 0.400) * low * (0.30 + 0.70 * side);
        sky += vec3(0.80, 0.42, 0.20) * exp(-up * 12.0) * side * side * 0.62;
        sky += vec3(0.17, 0.10, 0.20) * exp(-pow((up - 0.17) * 7.5, 2.0)) * (0.20 + 0.55 * side);

        // faint river of far stars
        float off = dot(d, vec3(0.52, 0.48, -0.706));
        float river = exp(-off * off * 15.0);
        float high = smoothstep(0.26, 0.62, d.y);
        if (river * high > 0.01) {
            float n = fbm(d * 5.4 + 11.0, 4);
            sky += river * smoothstep(0.25, 0.85, n) * high * vec3(0.100, 0.135, 0.250);
        }

        // stars
        float clear = smoothstep(0.08, 0.34, d.y);
        vec3 star = vec3(0.0);
        if (clear > 0.0) {
            vec2 dust = stars(d, 175.0, 0.14 + 0.20 * river, 0.2);
            vec2 mid = stars(d, 96.0, 0.13, 0.5);
            star = dust.x * 0.50 * vec3(0.78, 0.88, 1.0) + mid.x * 0.90 * mix(vec3(0.74, 0.87, 1.0), vec3(1.0, 0.94, 0.86), step(0.75, mid.y));
            star += gems(d, 34.0, 0.13);
        }

        // the aurora arch far away, a second weaker one under it
        vec3 glow = vec3(0.0);
        if (dot(d, ARCH) > -0.20 && el < 1.2) {
            vec2 a = arch(d, 0.130, 0.052, 3.0, t);
            vec2 b = arch(d, 0.262, 0.026, 11.0, t * 1.2);
            vec3 pale = mix(Primary.rgb, vec3(0.86, 1.0, 0.95), 0.30);
            glow = mix(pale, mix(pale, Secondary.rgb, 0.80), smoothstep(0.12, 0.75, a.y)) * a.x * 0.50;
            glow += mix(pale, Secondary.rgb, b.y * 0.7) * b.x * 0.24;
            glow *= smoothstep(0.02, 0.17, el);
            // the sky under an arch looks darker, the air above it takes up its light
            float over = 0.130 - dot(d, ARCH);
            sky += mix(pale, Secondary.rgb, 0.45) * 0.045 * exp(-abs(over) * 5.0);
        }

        // thin veils of ice cloud, drawn out along the horizon
        float veil = 0.0;
        if (d.y < 0.62) {
            vec3 p = vec3(d.x, d.y * 6.0, d.z) * 2.3 + vec3(t * 0.010, 0.0, t * 0.006);
            float w = noise3(p * 0.7 + 3.0);
            float n = fbm(p + vec3(w * 1.3, w * 0.5, 0.0), 4);
            veil = smoothstep(0.50, 0.80, n) * smoothstep(0.62, 0.18, d.y) * smoothstep(0.02, 0.14, d.y);
            vec3 ice = mix(vec3(0.120, 0.210, 0.400), vec3(0.52, 0.56, 0.72), low * (0.35 + 0.75 * side));
            sky = mix(sky, ice, veil * 0.60);
        }
        sky += star * clear * (1.0 - 0.8 * veil);
        sky += glow * (1.0 - 0.5 * veil);

        // snow mountains, two ranges, lit from the side of the sun
        if (el < 0.20 && el > -0.09) {
            vec2 turn = vec2(-ring.y, ring.x);
            float toSun = dot(turn, SUN) > 0.0 ? 1.0 : -1.0;
            for (int i = 0; i < 2; i++) {
                float k = float(i);
                float m = crest(ring, 1.9 + 1.3 * k, 60.0 + 17.0 * k);
                float top = 0.012 + (0.150 - 0.055 * k) * smoothstep(0.42, 0.98, m);
                float below = top - el;
                if (below < -0.002) continue;
                float s0 = slopes(ring, el, 5.0 + 20.0 * k);
                float s1 = slopes(normalize(ring + turn * toSun * 0.008), el + 0.005, 5.0 + 20.0 * k);
                float lit = sat(0.44 + (s0 - s1) * 2.6);
                vec3 snow = mix(vec3(0.075, 0.145, 0.300), vec3(0.42, 0.54, 0.76), lit * (0.55 + 0.45 * side));
                snow += vec3(0.30, 0.13, 0.10) * lit * side * 0.45;
                float rock = smoothstep(0.62, 0.40, s0) * smoothstep(0.004, 0.03, below);
                snow = mix(snow, vec3(0.040, 0.085, 0.190), rock * 0.55);
                snow = mix(snow, Horizon.rgb + vec3(0.07, 0.12, 0.17) * (0.4 + 0.6 * side), 0.52 - 0.26 * k);
                snow = mix(snow, Horizon.rgb, sat(1.25 * exp(-max(el, 0.0) * (20.0 + 10.0 * k))));
                sky = mix(sky, snow, smoothstep(-0.0011, 0.0011, below));
            }
        }

        // glittering ice in the air: tiny crystals sink slowly and flash when they face you
        if (d.y < 0.5) {
            vec3 p = d * 34.0 + vec3(t * 0.10, t * 0.16, 0.0);
            vec3 cell = floor(p);
            vec3 rnd = hash33(cell);
            vec3 far = p - cell - 0.25 - 0.5 * rnd;
            float spark = smoothstep(0.075, 0.0, length(far)) * step(0.45, rnd.x);
            spark *= 0.35 + 0.65 * pow(0.5 + 0.5 * sin(t * (1.0 + 2.0 * rnd.y) + rnd.z * 40.0), 3.0);
            sky += vec3(0.75, 0.88, 1.0) * spark * 0.55 * smoothstep(0.0, 0.10, d.y) * smoothstep(0.50, 0.25, d.y);
        }
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-max(d.y, 0.0) * 34.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
