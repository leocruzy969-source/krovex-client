#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Lantern Festival: paper lanterns in a real space around you (a grid the view ray walks through), rising and swaying.

vec3 gLight;
float gLeft;

// Paints the body of one lantern. p = place on it in lantern radii, look = how steep we look up at it.
void paint(vec2 p, vec3 paper, float depth, float show, float look, float seed) {
    float flatness = sqrt(max(1.0 - look * look, 0.0));
    float flick = 0.90 + 0.20 * (noise2(vec2(Clock.x * 1.6 + seed * 90.0, seed * 50.0)) - 0.5);
    float tall = mix(1.28, 0.95, sat(abs(look) * 1.2));
    float v = p.y / tall;
    float square = mix(2.2, 7.0, flatness);
    float w = mix(0.74, 1.02, smoothstep(-1.0, 0.5, v)) * sqrt(max(1.0 - pow(min(abs(v), 1.0) + 0.0001, square), 0.0));
    float blur = 0.03 + 0.016 * depth;
    float inside = smoothstep(-blur, blur, w - abs(p.x)) * (1.0 - smoothstep(1.0 - blur, 1.0 + blur * 0.3, abs(v)));
    // lit from the flame near the bottom
    vec2 f = p - vec2(0.0, -0.62 * tall);
    float fire = exp(-dot(f, f) * 0.85);
    float u = p.x / max(w, 0.05);
    float shade = 1.0 - 0.42 * min(u * u, 1.0);
    vec3 body = mix(paper * vec3(0.80, 0.50, 0.36), paper * 1.12 + vec3(0.06, 0.10, 0.05), fire);
    body = mix(body, vec3(1.0, 0.93, 0.70), fire * fire * 0.75) * shade;
    float clean = 1.0 - smoothstep(4.0, 9.0, depth);
    // thin ribs and a darker hoop at the rim
    float rib = min(abs(abs(u) - 0.50), abs(u) + 0.02);
    body *= 1.0 - 0.20 * clean * (1.0 - smoothstep(0.0, 0.07, rib));
    body *= 1.0 - 0.30 * clean * smoothstep(0.80, 0.97, v);
    // open bottom seen from below: hoop, inner paper, flame
    float open2 = max(abs(look), 0.05);
    vec2 e = vec2(p.x, (p.y + tall - 0.72 * open2) / open2) / 0.72;
    float ring = length(e);
    float hole = 1.0 - smoothstep(0.92, 1.0, ring);
    vec3 under = mix(paper * 0.85, vec3(1.0, 0.95, 0.78), exp(-ring * ring * 3.2));
    body = mix(body, under, hole * 0.85);
    float lean = (ring - 0.97) * 9.0 * max(open2, 0.35);
    body *= 1.0 - 0.62 * clean * exp(-lean * lean);
    float a = inside * show;
    gLight += gLeft * a * body * flick;
    gLeft *= 1.0 - a;
}

// Walks through big cells of one lantern each, nearest first.
void walk(vec3 d, float cellSize, float start, int count, float share, float seed, float gone) {
    vec3 o = vec3(0.37, -Clock.x * 0.135 / cellSize + seed, 0.61);
    vec3 step3 = vec3(d.x < 0.0 ? -1.0 : 1.0, d.y < 0.0 ? -1.0 : 1.0, d.z < 0.0 ? -1.0 : 1.0);
    vec3 inv = 1.0 / max(abs(d), vec3(0.0001));
    float s0 = start / cellSize;
    vec3 from = o + d * s0;
    vec3 cell = floor(from);
    vec3 wall = (cell + 0.5 + 0.5 * step3 - from) * step3 * inv;
    float size = 0.105 / cellSize;
    vec3 side = normalize(vec3(-d.z, 0.0, d.x) + vec3(0.0001, 0.0, 0.0));
    vec3 over = cross(side, d);
    over = over.y < 0.0 ? -over : over;

    for (int i = 0; i < 8; i++) {
        if (i >= count || gLeft < 0.03) break;
        vec3 rnd = hash33(cell + seed * 3.0);
        vec3 mid = cell + 0.19 + 0.62 * rnd - o;
        float along = dot(mid, d);
        vec3 off = d * along - mid;
        if (along > s0 && dot(off, off) < 0.034) {
            vec2 r2 = fract(rnd.xy * 23.17 + rnd.yz * 7.0);
            if (r2.x < share) {
                float sway = Clock.x * (0.35 + 0.35 * rnd.z) + r2.y * 30.0;
                vec2 p = vec2(dot(off, side), dot(off, over)) + vec2(sin(sway), 0.4 * sin(sway * 0.7)) * 0.02;
                float away = length(p);
                float R = size * (0.80 + 0.45 * rnd.z);
                float q = away / R;
                float depth = along * cellSize;
                float rise = mid.y / max(along, 0.001);
                float show = smoothstep(start, start + 0.3, depth) * (1.0 - smoothstep(gone * 0.55, gone, depth));
                show *= smoothstep(0.015, 0.16, rise) * (1.0 - 0.75 * smoothstep(0.62, 0.95, rise));
                vec3 paper = mix(Primary.rgb, vec3(1.0, 0.42 + 0.38 * step(0.55, r2.y), 0.16 + 0.30 * step(0.55, r2.y)), 0.45 * step(0.35, r2.y));
                float rim = 1.0 - smoothstep(0.05, 0.155, away);
                gLight += gLeft * show * paper * rim * 0.34 * exp(-q * 0.80);
                if (q < 1.75 && show > 0.01) {
                    float tip = 0.10 * sin(sway * 1.1);
                    paint(vec2(p.x + p.y * tip, p.y - p.x * tip) / R, paper, depth, show, d.y, r2.y);
                }
            }
        }
        if (wall.x < wall.y && wall.x < wall.z) { cell.x += step3.x; wall.x += inv.x; }
        else if (wall.y < wall.z) { cell.y += step3.y; wall.y += inv.y; }
        else { cell.z += step3.z; wall.z += inv.z; }
    }
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x * 0.02;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.088, 0.080, 0.205), vec3(0.026, 0.036, 0.110));

    if (d.y > -0.08 && power > 0.0) {
        float up = max(d.y, 0.0);
        // a few stars
        float clear = smoothstep(0.10, 0.45, d.y);
        vec2 mid = stars(d, 95.0, 0.10, 0.5);
        vec2 big = stars(d, 35.0, 0.05, 0.45);
        vec3 star = mid.x * mix(vec3(0.80, 0.86, 1.0), vec3(1.0, 0.90, 0.80), mid.y) * 0.8 + big.x * big.x * big.x * 1.4;

        // soft clouds lit from below by the festival
        vec3 p = vec3(d.x, d.y * 2.1, d.z) * 1.9;
        float w = noise3(p * 0.9 + vec3(t, 2.0, -t));
        vec3 q = p + vec3(w * 1.2 + t * 1.5, w * 0.7, -t);
        float a = fbm(q, 4);
        float b = fbm(q - vec3(0.0, 0.17, 0.0), 2);
        float cover = smoothstep(0.43, 0.74, a) * (1.0 - 0.45 * smoothstep(0.4, 1.0, up));
        float under = sat(0.35 + (a - b) * 3.4);
        float warm = exp(-up * 2.3);
        vec3 cloud = mix(vec3(0.085, 0.075, 0.190), mix(vec3(0.42, 0.21, 0.30), Primary.rgb, 0.30) * 0.92, under * warm);
        col = mix(col, cloud, cover * 0.80 * smoothstep(0.0, 0.12, up) * power);
        col += star * clear * (1.0 - cover) * power;
        col += power * mix(Primary.rgb, vec3(1.0, 0.36, 0.30), 0.45) * exp(-up * 7.0) * smoothstep(-0.02, 0.14, d.y) * 0.17;

        gLight = vec3(0.0);
        gLeft = 1.0;
        walk(d, 2.0, 2.3, 8, 0.85, 0.0, 12.0);
        if (gLeft > 0.03) walk(d, 4.6, 8.5, 7, 0.97, 5.0, 33.0);
        col = col * mix(1.0, gLeft, power) + gLight * power;
        vec3 over = max(col - 0.80, 0.0);
        col = min(col, 0.80) + 0.20 * over / (over + 0.20);
    }
    finish(col, d);
}
