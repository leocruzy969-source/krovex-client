#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Northern lights: tall sheets of light hang in a real space above you. The view ray is followed through the heights they fill and
// every sheet it passes is added up exactly (no samples to count, so no bands). A sheet seen along its fold is brighter, as in nature.

const float FOOT = 1.0;
const float TALL = 1.75;
const int STEPS = 9;
const float GAP = 1.55;
const float THICK = 0.085;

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

// a cheap round wave, like a sine but in turns: -1..1
vec2 swing(vec2 x) {
    x = fract(x) - 0.5;
    return x * (16.0 * abs(x) - 8.0);
}

// Where the sheets stand on the map (they are the lines where x is a whole level), folded by slow waves. y = place along the sheet
vec2 sheet(vec2 p, float t) {
    p += 0.62 * swing(p.yx * vec2(0.132, 0.113) + vec2(0.06, 0.33) + t * vec2(0.0080, -0.0068));
    p += 0.27 * swing(p.yx * vec2(0.326, 0.291) + vec2(0.27, 0.05) + t * vec2(-0.0135, 0.0121));
    return vec2(dot(p, vec2(0.36, 0.933)), dot(p, vec2(-0.933, 0.36)));
}

// total light of a thin sheet up to this distance from it
float upTo(float x) { float y = x * x; return x * (1.0 - y * (0.6666667 - 0.2 * y)) * 0.9375; }

void main() {
    vec3 d = normalize(skyPos);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.012, 0.052, 0.098), vec3(0.006, 0.013, 0.042));
    if (d.y > -0.07) {
        float t = Clock.x;
        float up = max(d.y, 0.0);
        vec3 green = Primary.rgb;
        vec3 blue = Secondary.rgb;
        vec3 violet = mix(blue, vec3(0.74, 0.22, 1.0), 0.70);
        vec3 pink = mix(violet, vec3(1.0, 0.34, 0.72), 0.55);

        float level = length(d.xz);
        vec2 ring = d.xz / max(level, 0.05);
        float el = d.y / max(level, 0.05);

        // the sheets
        vec3 glow = vec3(0.0);
        float sum = 0.0;
        float bend = 1.0 / (up + 0.17);
        vec2 way = d.xz * bend;
        float tall = TALL * (1.0 - 0.55 * smoothstep(0.55, 0.95, up));
        float pace = sqrt(dot(way, way) + 1.0) / THICK;
        float h0 = FOOT - 0.10;
        vec2 p0 = way * h0;
        vec2 g0 = sheet(p0, t);
        for (int i = 1; i <= STEPS; i++) {
            if (el < 0.02) break;
            float k = float(i) / float(STEPS);
            float h1 = FOOT - 0.10 + (tall + 0.10) * k * (0.45 + 0.55 * k);
            vec2 p1 = way * h1;
            vec2 g1 = sheet(p1, t);
            float f0 = g0.x;
            float f1 = g1.x;
            float number = floor((f0 + f1) * 0.5 / GAP + 0.5);
            float own = hash1(number + 57.0);
            float at = (number + 0.36 * (own - 0.5)) * GAP;
            float a = (f0 - at) / THICK;
            float b = (f1 - at) / THICK;
            if (min(a, b) < 1.0 && max(a, b) > -1.0) {
                // light gathered in this stretch, 1 = the sheet is crossed straight on
                float a1 = clamp(a, -1.0, 1.0);
                float b1 = clamp(b, -1.0, 1.0);
                float run = pace * (h1 - h0);
                float sure = step(0.03, abs(b - a));
                float light = sure > 0.5 ? run * abs(upTo(b1) - upTo(a1)) / abs(b - a) : run * (1.0 - a1 * a1) * (1.0 - a1 * a1);
                // every stretch that touches the sheet takes its picture from the middle of the sheet, so the rays stay in one piece
                float middle = sure > 0.5 ? clamp(-a / (b - a), -2.0, 3.0) : 0.5;
                // seen along a fold there is no middle to look at: many rays lie behind each other and even out
                float across = smoothstep(0.12, 0.46, abs(b - a) / run);
                float inside = sure > 0.5 ? ((a1 + b1) * 0.5 - a) / (b - a) : 0.5;
                float s = mix(inside, middle, across);
                float h = mix(h0, h1, s);
                float u0 = mix(g0.y, g1.y, s);
                float u = u0;
                if (across > 0.0) {
                    // the sheet is curved between the two places: look once more where it really stands
                    vec2 gm = sheet(mix(p0, p1, middle), t);
                    u = gm.y + clamp((at - gm.x) / THICK / (sure > 0.5 ? b - a : 1.0), -0.4, 0.4) * (g1.y - g0.y);
                }
                float seed = own * 90.0;
                // rays standing side by side in the sheet
                float r1 = noise2(vec2(u * 7.0 + seed, seed + t * 0.20));
                float r2 = noise2(vec2(u * 23.0 - seed, seed - t * 0.34));
                float broad = noise2(vec2(u0 * 0.80 + seed * 3.0, seed + t * 0.055));
                float ray = mix(0.42, smoothstep(0.20, 0.84, r1 * 0.62 + r2 * 0.38), across);
                float foot = FOOT + 0.20 * (broad - 0.5) + 0.04 * (r1 - 0.5);
                float x = h - foot;
                float xs = max(x, 0.0);
                float reach = 0.20 + 0.80 * ray * (0.45 + 0.85 * broad);
                float body = smoothstep(-0.05, 0.035, x) * (exp(-xs / reach) * (0.34 + 1.10 * ray) + 0.60 * exp(-xs * 12.0));
                body *= smoothstep(tall + FOOT - 0.05, 0.45 * tall + FOOT, h) * smoothstep(0.16, 0.58, broad) * (0.55 + 0.60 * own);
                vec3 tint = mix(green, mix(green, blue, 0.70), smoothstep(0.16, 0.60, x));
                tint = mix(tint, violet, smoothstep(0.42, 0.95, x));
                tint = mix(tint, pink, smoothstep(0.80, 1.50, x) * 0.7);
                glow += tint * (body * light);
                sum += body * light;
            }
            h0 = h1; p0 = p1; g0 = g1;
        }
        // a fold seen along its length does not burn out
        float calm = 1.0 / (1.0 + 0.32 * sum);
        glow *= calm;
        sum *= calm;
        float seen = smoothstep(0.02, 0.15, d.y);
        glow *= seen;
        sum *= seen;

        // the air around them takes up their light
        float near = noise3(vec3(ring * 1.3, 4.0 + t * 0.03));
        glow += mix(green, blue, 0.30) * exp(-up * 3.4) * (0.05 + 0.13 * near);

        // stars, seen through the light
        float clear = smoothstep(0.03, 0.26, d.y);
        if (clear > 0.0 && el > 0.05) {
        vec2 st = stars(d, 165.0, 0.20, 0.3);
        vec2 mid = stars(d, 92.0, 0.10, 0.5);
        vec3 star = st.x * 0.42 * vec3(0.78, 0.88, 1.0) + mid.x * 0.80 * mix(vec3(0.78, 0.88, 1.0), vec3(1.0, 0.90, 0.78), mid.y);
        star += gems(d, 36.0, 0.10);
        col += star * clear * (1.0 - 0.60 * sat(sum));
        }

        glow *= Clock.y * 0.80;
        glow /= 1.0 + 0.42 * max(glow.r, max(glow.g, glow.b));
        col = col * (1.0 - 0.35 * sat(sum * Clock.y)) + glow;

        if (el < 0.32) {
            // mountains: three ranges, each one further into the haze, the crests touched by the light behind them
            for (int i = 0; i < 3; i++) {
                float k = float(i);
                vec3 at = vec3(ring * (1.7 + 0.8 * k) + 0.4, 2.0 + k * 19.0);
                float m = ridge(at) * 0.50 + ridge(vec3(at.xy * 2.3 + 0.3, at.z + 3.0)) * 0.27 + ridge(vec3(at.yx * 5.3 + 0.2, at.z + 6.0)) * 0.14 + ridge(vec3(at.xy * 12.7, at.z + 9.0)) * 0.065 + noise3(vec3(at.yx * 31.0, at.z + 12.0)) * 0.025;
                float crest = 0.008 + (0.185 - 0.045 * k) * smoothstep(0.40, 0.98, m);
                float below = crest - el;
                if (below < -0.002) continue;
                vec3 rock = mix(vec3(0.030, 0.105, 0.140), vec3(0.004, 0.018, 0.030), k * 0.5);
                rock += mix(green, blue, 0.25) * (0.055 - 0.012 * k) * exp(-below * 42.0);
                rock = mix(rock, Horizon.rgb, exp(-max(el, 0.0) * (17.0 + 8.0 * k)));
                col = mix(col, rock, smoothstep(-0.0012, 0.0012, below) * Clock.y);
            }
        }
    }
    finish(col, d);
}
