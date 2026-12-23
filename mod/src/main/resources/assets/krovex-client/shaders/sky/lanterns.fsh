#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Lantern Festival: round paper lanterns rise through a blue dusk. They stand in a real space (a grid the view ray walks through), so
// near ones are big and far ones are sparks, and each one is a true round body with an open bottom and a flame inside.

vec3 gLight;
float gLeft;

const float TALL = 1.24;
const float CUT = -0.70;
const vec2 TOWN = vec2(0.905, 0.425);

// Paints one lantern. mid = its place seen from the eye, in lantern radii
void paint(vec3 d, vec3 mid, float depth, float show, float seed, float soft) {
    vec3 ray = vec3(d.x, d.y / TALL, d.z);
    vec3 c = vec3(mid.x, mid.y / TALL, mid.z);
    float a = dot(ray, ray);
    vec3 q = c - ray * (dot(ray, c) / a);
    float m = dot(q, q);
    float cover = smoothstep(1.0 + soft, 1.0 - soft, m);
    if (cover <= 0.0) return;
    float half1 = sqrt(max(1.0 - m, 0.0) / a);
    vec3 p = -q - ray * half1;
    float flick = 0.92 + 0.16 * (noise2(vec2(Clock.x * 1.7 + seed * 90.0, seed * 50.0)) - 0.5);
    vec3 deep = mix(vec3(0.86, 0.30, 0.09), vec3(0.80, 0.22, 0.13), step(0.6, seed));
    vec3 paper = mix(Primary.rgb, vec3(1.0, 0.56, 0.24), step(0.6, seed) * 0.7);
    vec3 col;
    if (p.y > CUT) {
        // the paper, bright where the flame stands behind it, deep orange toward the rim and the top
        vec3 f = p - vec3(0.0, -0.52, 0.0);
        float fire = exp(-dot(f.xz, f.xz) * 0.55 - f.y * f.y * 0.95);
        float facing = sqrt(max(1.0 - m, 0.0));
        col = mix(deep, paper, sat(0.30 + 0.95 * fire + 0.25 * facing));
        col = mix(col, vec3(1.0, 0.84, 0.52), sat(fire * 1.25 - 0.30) * (0.35 + 0.65 * facing));
        col *= 0.60 + 0.46 * facing + 0.14 * fire;
        float clean = 1.0 - smoothstep(4.0, 11.0, depth);
        if (clean > 0.0) {
            // seams of the paper panels and the hoop at the bottom
            float turn = atan(p.z, p.x) / TAU * 8.0 + seed * 8.0;
            float seam = abs(fract(turn) - 0.5) * 2.0;
            col *= 1.0 - 0.20 * clean * smoothstep(0.90, 0.99, seam) * smoothstep(1.0, 0.5, p.y);
            col *= 1.0 - 0.45 * clean * smoothstep(CUT + 0.10, CUT + 0.03, p.y);
            col *= 0.94 + 0.12 * noise3(p * 3.1 + seed * 40.0);
        }
    } else {
        // through the open bottom: the glowing inside and the flame
        float s = (CUT - p.y) / max(ray.y, 0.0001);
        vec3 hole = p + ray * s;
        float r = length(hole.xz) / 0.714;
        cover *= smoothstep(1.0 + soft * 2.0, 1.0 - soft * 2.0, r) * step(0.0005, ray.y);
        col = mix(vec3(1.0, 0.66, 0.27), vec3(1.0, 0.97, 0.84), exp(-r * r * 4.5));
        col *= 1.0 - 0.55 * smoothstep(0.86, 0.97, r);
    }
    float alpha = cover * show;
    gLight += gLeft * alpha * col * flick;
    gLeft *= 1.0 - alpha;
}

// Walks through big cells of one lantern each, nearest first.
void walk(vec3 d, float cellSize, float start, int count, float share, float seed, float gone, float radius) {
    vec3 o = vec3(0.37, -mod(Clock.x * 0.115 / cellSize, 512.0) + seed, 0.61);
    vec3 step3 = vec3(d.x < 0.0 ? -1.0 : 1.0, d.y < 0.0 ? -1.0 : 1.0, d.z < 0.0 ? -1.0 : 1.0);
    vec3 inv = 1.0 / max(abs(d), vec3(0.0001));
    float s0 = start / cellSize;
    vec3 from = o + d * s0;
    vec3 cell = floor(from);
    vec3 wall = (cell + 0.5 + 0.5 * step3 - from) * step3 * inv;
    float size = radius / cellSize;
    float at = 0.0;
    for (int i = 0; i < 7; i++) {
        if (i >= count || gLeft < 0.03) break;
        if (i > 0 && at * cellSize + start > gone) break;
        vec3 key = vec3(cell.x, mod(cell.y, 512.0), cell.z);
        vec3 rnd = hash33(key + seed * 3.0);
        vec3 mid = cell + 0.20 + 0.60 * rnd - o;
        float along = dot(mid, d);
        vec3 off = mid - d * along;
        float near = dot(off, off);
        if (along > s0 && near < 0.036) {
            vec2 r2 = fract(rnd.xy * 23.17 + rnd.yz * 7.0);
            float rise = mid.y / max(along, 0.001);
            float depth = along * cellSize;
            float show = smoothstep(start, start + 0.4, depth) * (1.0 - smoothstep(gone * 0.55, gone, depth));
            show *= smoothstep(0.015, 0.13, rise) * (1.0 - smoothstep(0.55, 0.88, rise));
            if (r2.x < share && show > 0.01) {
                float sway = Clock.x * (0.32 + 0.30 * rnd.z) + r2.y * 30.0;
                mid += vec3(sin(sway), 0.35 * sin(sway * 0.7), cos(sway * 0.83)) * 0.020;
                off = mid - d * dot(mid, d);
                float away = length(off);
                float R = size * (0.66 + 0.66 * r2.y * r2.y + 0.10 * r2.x) * (0.25 + 0.75 * show);
                show = smoothstep(0.0, 0.45, show);
                float edge = 1.0 - smoothstep(0.05, 0.165, away);
                gLight += gLeft * show * mix(Primary.rgb, vec3(1.0, 0.42, 0.16), 0.40) * edge * (0.30 * exp(-away / R * 0.85) + 0.05 * exp(-away / R * 0.28));
                if (away < R * 1.4) paint(d, mid / R, depth, show, rnd.z, 0.020 + 0.012 * depth);
            }
        }
        at = min(wall.x, min(wall.y, wall.z));
        if (wall.x < wall.y && wall.x < wall.z) { cell.x += step3.x; wall.x += inv.x; }
        else if (wall.y < wall.z) { cell.y += step3.y; wall.y += inv.y; }
        else { cell.z += step3.z; wall.z += inv.z; }
    }
}

// rolling hills round the sky, 0..1
float hills(vec2 ring, float size, float seed) {
    vec3 p = vec3(ring * size, seed);
    return noise3(p) * 0.60 + noise3(p * 2.3 + 5.0) * 0.27 + noise3(p * 5.7 + 9.0) * 0.10 + noise3(p * 19.0 + 2.0) * 0.03;
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 col = gradient(d.y, Horizon.rgb, mix(vec3(0.060, 0.082, 0.220), Secondary.rgb * 1.1, 0.4), vec3(0.018, 0.028, 0.100));

    if (d.y > -0.08 && Clock.y > 0.0) {
        vec3 sky = col;
        float up = max(d.y, 0.0);
        float level = max(length(d.xz), 0.05);
        vec2 ring = d.xz / level;
        float el = d.y / level;
        float town = 0.5 + 0.5 * dot(ring, TOWN);
        town *= town;

        // the festival behind the hills lights the air
        sky += mix(Primary.rgb, vec3(1.0, 0.40, 0.26), 0.55) * exp(-up * 9.0) * (0.10 + 0.42 * town * town);
        sky += vec3(0.16, 0.07, 0.17) * exp(-up * 3.4) * (0.35 + 0.65 * town);

        // thin clouds on a flat deck, warm from below, blue above
        float cover = 0.0;
        if (d.y > 0.02) {
            vec2 flat1 = d.xz / (d.y + 0.30);
            vec3 p = vec3(flat1 * 1.15 + t * vec2(0.010, 0.006), 4.0);
            float w = noise3(p * 0.8 + 9.0);
            p.xy += (w - 0.5) * 0.9;
            float field = noise3(p * 0.55 + 20.0);
            float a = fbm(p * 1.5, 5) + 0.45 * (field - 0.55);
            cover = smoothstep(0.42, 0.68, a) * smoothstep(0.02, 0.13, d.y) * (1.0 - 0.55 * smoothstep(0.35, 0.85, d.y));
            float thick = smoothstep(0.48, 0.80, a);
            float warm = exp(-up * 2.6) * (0.30 + 0.70 * town);
            vec3 low = mix(vec3(0.40, 0.17, 0.25), mix(Primary.rgb, vec3(1.0, 0.45, 0.28), 0.55), town * exp(-up * 3.2)) * 0.95;
            vec3 cloud = mix(vec3(0.105, 0.115, 0.255), low, sat(warm * (0.45 + 0.85 * thick)));
            sky = mix(sky, cloud, cover * 0.72);
        }

        // a quiet field of stars
        float clear = smoothstep(0.12, 0.45, d.y) * (1.0 - cover);
        if (clear > 0.0) {
            vec2 small = stars(d, 175.0, 0.10, 0.2);
            vec2 mid = stars(d.zxy, 95.0, 0.09, 0.5);
            sky += clear * (vec3(0.80, 0.87, 1.0) * small.x * 0.42 + mid.x * 0.75 * mix(vec3(0.80, 0.88, 1.0), vec3(1.0, 0.92, 0.82), mid.y));
        }

        gLight = vec3(0.0);
        gLeft = 1.0;
        if (d.y > 0.0 && d.y < 0.93) {
            walk(d, 2.1, 2.7, 6, 0.80, 0.0, 11.0, 0.150);
            if (gLeft > 0.03) walk(d, 4.8, 9.0, 6, 0.92, 5.0, 30.0, 0.150);
        }
        sky = sky * gLeft + gLight;

        // hills in front of the glow
        if (el < 0.12) {
            for (int i = 0; i < 2; i++) {
                float k = float(i);
                float crest = 0.004 + (0.105 - 0.035 * k) * smoothstep(0.30, 0.86, hills(ring, 2.3 + 1.1 * k, 31.0 + 13.0 * k));
                float below = crest - el;
                if (below < -0.002) continue;
                vec3 land = mix(vec3(0.115, 0.082, 0.170), vec3(0.036, 0.030, 0.085), k);
                land += mix(Primary.rgb, vec3(1.0, 0.42, 0.22), 0.5) * exp(-below * 110.0) * town * town * (0.20 - 0.08 * k);
                land = mix(land, Horizon.rgb, exp(-max(el, 0.0) * (22.0 + 18.0 * k)));
                sky = mix(sky, land, smoothstep(-0.0012, 0.0012, below));
            }
        }
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-up * 40.0));
        vec3 over = max(sky - 0.82, 0.0);
        sky = min(sky, 0.82) + 0.18 * over / (over + 0.18);
        col = mix(col, sky, Clock.y);
    }
    finish(col, d);
}
