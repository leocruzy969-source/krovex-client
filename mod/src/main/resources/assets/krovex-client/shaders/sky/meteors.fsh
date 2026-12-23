#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Meteor Shower: the milky way stands over soft hills in the last light of dusk, while meteors keep falling out of one point high up:
// faint short ones, long thin ones, and now and then a bright fireball that leaves a glowing trail.

const vec3 RADIANT = vec3(0.6900, 0.6950, -0.2020);
const vec3 BAND = vec3(-0.1994, -0.4941, 0.8462);
const vec3 CORE = vec3(0.8723, 0.2955, 0.3895);
const vec2 DUSK = vec2(0.955, 0.296);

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

// rolling hills round the sky, 0..1
float hills(vec2 ring, float size, float seed) {
    vec3 p = vec3(ring * size, seed);
    return noise3(p) * 0.60 + noise3(p * 2.3 + 5.0) * 0.27 + noise3(p * 5.7 + 9.0) * 0.10 + noise3(p * 19.0 + 2.0) * 0.03;
}

// one meteor on its way out from the radiant. way = turn round it, life 0..1 = burning, up to 1.65 = the trail fades
vec3 meteor(vec3 d, vec3 toward, float life, float begin, float travel, float size, float wide, float reach, vec3 hue) {
    float run = min(life, 1.0);
    float at = begin + travel * run * (1.12 - 0.12 * run);
    vec3 head = RADIANT * cos(at) + toward * sin(at);
    if (dot(d, head) < 0.5) return vec3(0.0);
    vec3 ahead = toward * cos(at) - RADIANT * sin(at);
    float along = -dot(d, ahead);
    float across = dot(d, cross(head, ahead));
    // the head burns up at the end, the trail stays a moment longer and thins out
    float start = smoothstep(0.0, 0.14, life);
    float burn = start * (1.0 - smoothstep(0.74, 1.0, life));
    float stay = start * (1.0 - smoothstep(0.80, 1.65, life));
    float trail = min(reach, at - begin + 0.004);
    vec3 light = vec3(0.0);
    if (along > 0.0 && along < trail) {
        float x = along / trail;
        float thin = wide * (1.0 - 0.72 * x) * (0.55 + 0.45 * smoothstep(0.0, 0.05, x));
        float y = across / thin;
        float fade = 1.0 - x;
        float body = exp(-y * y) * fade * sqrt(fade);
        float veil = exp(-abs(y) * 0.42) * fade * fade * fade;
        vec3 tint = mix(mix(vec3(1.0), hue, smoothstep(0.0, 0.22, x)), mix(Primary.rgb, vec3(0.72, 0.52, 0.95), 0.55), smoothstep(0.25, 0.95, x));
        light += tint * (body * 0.95 + veil * (0.15 + 0.12 * size)) * mix(stay * 0.60, 1.0, burn);
    }
    float gap = length(vec2(along * (along > 0.0 ? 0.55 : 1.0), across));
    float near = gap / (wide * 1.12);
    light += (vec3(1.0, 0.99, 0.96) * exp(-near * near) * 1.15 + hue * max(exp(-gap / (wide * 3.6)) - 0.07, 0.0) * 0.36) * burn;
    return light;
}

const float LANES = 26.0;

// all meteors that are up now
vec3 shower(vec3 d, float t) {
    vec3 light = vec3(0.0);
    vec3 side = normalize(cross(RADIANT, vec3(0.0, 1.0, 0.0)));
    vec3 lift = cross(side, RADIANT);
    vec2 place = vec2(dot(d, side), dot(d, lift));
    // every meteor keeps to its own lane round the radiant, so only the nearest lanes matter here
    float lane = atan(place.y, place.x) / TAU * LANES;
    float first = floor(lane - 0.5);
    float round1 = length(place) * TAU / LANES;
    for (int i = 0; i < 4; i++) {
        float half1 = float(i / 2);
        float here = first + float(i % 2);
        float k = mod(here, LANES) + half1 * 40.0;
        float period = 4.2 + 2.4 * fract(k * 0.618);
        float clock = t / period + fract(k * 0.381 + half1 * 0.5);
        float turn = floor(clock);
        float seconds = (clock - turn) * period;
        if (seconds > 3.5) continue;
        vec3 rnd = hash33(vec3(mod(turn, 997.0) + 3.0, k + 11.0, 5.0));
        float spot = here + 0.2 + 0.6 * rnd.x;
        if (abs(lane - spot) * round1 > 0.038) continue;
        float way = spot / LANES * TAU;
        float size = rnd.z * (0.30 + 0.70 * rnd.z);
        float more = fract(rnd.y * 7.3 + rnd.x * 3.1);
        vec3 hue = mix(vec3(0.62, 0.86, 1.0), Primary.rgb, smoothstep(0.35, 0.75, more));
        light += meteor(d, side * cos(way) + lift * sin(way), seconds / (1.15 + 0.95 * rnd.y), 0.20 + 1.51 * more, 0.34 + 0.46 * size + 0.12 * rnd.x,
            size, 0.0014 + 0.0024 * size, 0.17 + 0.36 * size + 0.08 * rnd.x, hue) * (0.50 + 0.90 * size);
    }
    // the fireball
    float clock = t / 21.0 + 0.44;
    float seconds = fract(clock) * 21.0;
    if (seconds < 4.4) {
        float way = (0.50 + 0.31 * hash1(mod(floor(clock), 997.0) + 3.0)) * TAU;
        light += meteor(d, side * cos(way) + lift * sin(way), seconds / 2.7, 0.30, 0.95, 1.6, 0.0040, 0.66, vec3(0.62, 1.0, 0.86)) * 1.35;
    }
    return light * smoothstep(0.03, 0.15, d.y);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 col = gradient(d.y * 1.05, Horizon.rgb, vec3(0.058, 0.066, 0.190), vec3(0.012, 0.018, 0.070));
    if (d.y > -0.08 && Clock.y > 0.0) {
        vec3 sky = col;
        float up = max(d.y, 0.0);
        float level = max(length(d.xz), 0.05);
        vec2 ring = d.xz / level;
        float el = d.y / level;

        // the last light: gold right over the hills, then rose, then violet
        float warm = 0.5 + 0.5 * dot(ring, DUSK);
        warm *= warm;
        sky += mix(Primary.rgb, vec3(1.0, 0.52, 0.30), 0.62) * exp(-up * 15.0) * warm * warm * 0.62;
        sky += vec3(0.62, 0.23, 0.32) * exp(-up * 7.0) * warm * 0.40;
        sky += vec3(0.11, 0.05, 0.20) * exp(-up * 3.6);

        // milky way
        float off = dot(d, BAND);
        float heart = max(dot(d, CORE), 0.0);
        heart *= heart;
        float high = smoothstep(0.06, 0.34, d.y);
        float river = exp(-off * off * (24.0 - 9.0 * heart));
        float dust = 0.0;
        if (river > 0.03 && high > 0.0) {
            vec3 q = d * 4.6 + 7.0;
            float n = fbm(q, 4);
            float n2 = fbm(q * vec3(1.7) + n * 1.2 + 21.0, 5);
            // dark clouds of dust wind along the middle
            float lane = exp(-pow((off + (n - 0.5) * 0.34) * 11.0, 2.0)) * smoothstep(0.34, 0.60, n2);
            dust = smoothstep(0.05, 0.80, lane) * (0.45 + 0.55 * heart);
            float milk = river * (0.34 + 1.25 * smoothstep(0.30, 0.75, n)) * high;
            vec3 glow = mix(vec3(0.085, 0.105, 0.260), vec3(0.46, 0.35, 0.40), sat(river * river * (0.18 + 0.95 * heart) * smoothstep(0.25, 0.7, n)));
            sky += glow * milk * (1.0 - 0.80 * dust);
            sky += vec3(0.50, 0.12, 0.26) * smoothstep(0.62, 0.78, n2) * river * high * 0.16 * (1.0 - dust);
        }

        // stars
        float clear = smoothstep(0.07, 0.30, d.y);
        if (clear > 0.0) {
            vec2 fine = stars(d.yzx, 235.0, 0.05 + 0.55 * river * (1.0 - dust), 0.1);
            vec2 small = stars(d, 175.0, 0.13 + 0.24 * river * (1.0 - dust), 0.2);
            vec2 mid = stars(d.zxy, 96.0, 0.15, 0.5);
            vec3 star = vec3(0.80, 0.86, 1.0) * (fine.x * 0.34 + small.x * 0.50) + mid.x * 0.95 * mix(vec3(0.74, 0.86, 1.0), vec3(1.0, 0.88, 0.76), step(0.7, mid.y));
            star += gems(d, 34.0, 0.12);
            sky += star * clear * (1.0 - 0.35 * dust);
        }
        sky += shower(d, t);

        // thin clouds low down, lit from below by the dusk
        if (d.y < 0.34) {
            vec3 p = vec3(d.x, d.y * 7.0, d.z) * 2.2 + vec3(t * 0.011, 0.0, t * 0.007);
            float w = noise3(p * 0.7 + 3.0);
            float n = fbm(p + vec3(w * 1.4, w * 0.6, 0.0), 4);
            float cover = smoothstep(0.50, 0.72, n) * smoothstep(0.34, 0.12, d.y) * smoothstep(0.0, 0.05, d.y);
            vec3 cloud = mix(vec3(0.115, 0.082, 0.205), mix(Primary.rgb, vec3(1.0, 0.46, 0.38), 0.75), warm * warm * exp(-up * 8.0) * (1.15 - 0.55 * smoothstep(0.55, 0.85, n)));
            sky = mix(sky, cloud, cover * 0.62);
        }

        // hills, three deep, the far ones lost in the violet air
        if (el < 0.17) {
            for (int i = 0; i < 3; i++) {
                float k = float(i);
                float crest = 0.006 + (0.150 - 0.036 * k) * smoothstep(0.30, 0.86, hills(ring, 2.1 + 0.9 * k, 3.0 + 13.0 * k));
                float below = crest - el;
                if (below < -0.002) continue;
                vec3 land = mix(vec3(0.150, 0.095, 0.215), vec3(0.030, 0.024, 0.075), k * 0.5);
                land += vec3(0.50, 0.24, 0.20) * exp(-below * 90.0) * warm * warm * (0.24 - 0.08 * k);
                land = mix(land, Horizon.rgb, exp(-max(el, 0.0) * (16.0 + 14.0 * k)));
                sky = mix(sky, land, smoothstep(-0.0012, 0.0012, below));
            }
        }
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-up * 34.0));
        col = mix(col, sky, Clock.y);
    }
    finish(col, d);
}
