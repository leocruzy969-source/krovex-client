#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Black Hole: light is bent step by step around the hole, so the far side of the thin disc shows above and below the shadow.
// Lengths are in units of the hole radius (the horizon is at 1); the camera stands DIST away.

const vec3 HOLE = vec3(0.6230, 0.5000, 0.6016);
const float DIST = 31.5;
const float INNER = 2.7;
const float OUTER = 9.4;

// streaky gas of the disc at radius r, dir = unit direction in the disc plane
float gas(vec2 dir, float r, float turn, float seed) {
    float cs = cos(turn);
    float sn = sin(turn);
    vec2 a = vec2(dir.x * cs - dir.y * sn, dir.x * sn + dir.y * cs);
    float wide = noise3(vec3(a * 2.2, r * 1.5 + seed));
    float thin = noise3(vec3(a * 3.2 + 7.0, r * 5.5 + seed));
    float fine = noise3(vec3(a * 5.0 + 3.0, r * 14.0 + seed));
    return wide * 0.42 + thin * 0.36 + fine * 0.22;
}

vec4 disc(vec3 hit, vec3 ray, vec3 up, vec3 ex, vec3 ez) {
    vec2 q = vec2(dot(hit, ex), dot(hit, ez));
    float r = length(q);
    if (r < INNER || r > OUTER) return vec4(0.0);
    vec2 dir = q / r;
    float spin = 2.6 / (r * sqrt(r));
    // inner rings run faster: two copies that take turns, so the pattern never winds up
    float beat = Clock.x / 14.0;
    float f0 = fract(beat);
    float f1 = fract(beat + 0.5);
    float n0 = gas(dir, r, spin * (f0 - 0.5) * 14.0, mod(floor(beat), 64.0) * 3.0);
    float n1 = gas(dir, r, spin * (f1 - 0.5) * 14.0, mod(floor(beat + 0.5), 64.0) * 3.0 + 99.0);
    float n = mix(n0, n1, abs(f0 * 2.0 - 1.0));
    float x = (r - INNER) / (OUTER - INNER);
    float body = smoothstep(0.0, 0.05, x) * pow(1.0 - x, 1.35);
    float lanes = smoothstep(0.24, 0.74, n);
    float light = body * (0.22 + 1.25 * lanes);
    // Doppler: gas that comes toward you is brighter and whiter
    vec3 way = (ex * -dir.y + ez * dir.x);
    float speed = 0.70 / sqrt(r - 0.6);
    float g = 1.0 / (1.0 + speed * dot(way, ray));
    float beam = pow(g, 2.3);
    float heat = sat((1.0 - x) * 0.80 + (g - 1.0) * 0.75 + (n - 0.5) * 0.30);
    vec3 cool = vec3(0.62, 0.125, 0.025);
    vec3 warm = mix(Primary.rgb, vec3(1.0, 0.56, 0.17), 0.55);
    vec3 hot = vec3(1.0, 0.93, 0.80);
    vec3 hue = mix(mix(cool, warm, smoothstep(0.08, 0.50, heat)), hot, smoothstep(0.52, 1.0, heat));
    return vec4(hue * light * beam * 1.50, sat(body * (0.45 + 1.1 * lanes) * 1.6));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.020, 0.027, 0.082), vec3(0.005, 0.006, 0.026));

    if (d.y > -0.10 && power > 0.0) {
        float c = dot(d, HOLE);
        float s = sqrt(max(1.0 - c * c, 0.0));
        float impact = DIST * s;
        vec3 outward = (d - HOLE * c) / max(s, 0.0001);

        // light is bent by about 2 / impact; the stars behind move outward around the hole
        vec3 look = d;
        float seen = 1.0;
        vec4 light = vec4(0.0);
        bool close2 = c > 0.0 && impact < 12.5;
        float soft = 2.0 / max(impact, 2.6) * (1.0 - smoothstep(14.0, 30.0, impact)) * step(0.0, c);
        vec3 bent = normalize(d - outward * soft);
        look = bent;

        if (close2) {
            vec3 rightOf = normalize(vec3(-HOLE.z, 0.0, HOLE.x));
            vec3 upOf = cross(rightOf, HOLE);
            // the disc is seen from a little above its plane and leans to one side
            vec3 lean = normalize(upOf * 0.955 + rightOf * 0.295);
            vec3 up = normalize(lean - HOLE * 0.165);
            vec3 ex = normalize(cross(up, HOLE));
            vec3 ez = cross(ex, up);

            float start = DIST * c - sqrt(max(169.0 - impact * impact, 0.0));
            vec3 pos = d * start - HOLE * DIST;
            vec3 vel = d;
            vec3 turn = cross(pos, vel);
            float h2 = dot(turn, turn);
            float side = dot(pos, up);
            float nearest = 99.0;
            for (int i = 0; i < 46; i++) {
                float r2 = dot(pos, pos);
                float r = sqrt(r2);
                nearest = min(nearest, r);
                if (r < 1.02) { seen = 0.0; break; }
                if (r > 13.3) break;
                float stepLen = clamp((r - 0.72) * 0.24, 0.07, 1.30);
                vec3 pull = -1.5 * h2 * pos / (r2 * r2 * r);
                vec3 mid = pos + vel * stepLen * 0.5;
                vec3 velMid = vel + pull * stepLen * 0.5;
                float m2 = max(dot(mid, mid), 0.8);
                vec3 pull2 = -1.5 * h2 * mid / (m2 * m2 * sqrt(m2));
                vec3 next = pos + velMid * stepLen;
                vel += pull2 * stepLen;
                float side2 = dot(next, up);
                if (side * side2 < 0.0) {
                    vec3 hit = mix(pos, next, side / (side - side2));
                    vec4 part = disc(hit, normalize(vel), up, ex, ez);
                    light.rgb += (1.0 - light.a) * part.rgb;
                    light.a += (1.0 - light.a) * part.a;
                    if (light.a > 0.985) break;
                }
                side = side2;
                pos = next;
            }
            vec3 away = normalize(vel);
            look = normalize(mix(away, bent, smoothstep(9.5, 12.4, impact)));
            // thin ring of light that circles the hole
            float ring = exp(-abs(impact - 2.66) * 20.0) * 0.85 + exp(-abs(impact - 2.75) * 5.0) * 0.16;
            light.rgb += (1.0 - light.a) * mix(Primary.rgb, vec3(1.0, 0.93, 0.82), 0.65) * ring * smoothstep(2.45, 2.60, impact);
        }

        // the sky behind, seen through the bent light
        float neb = fbm(look * 2.4 + vec3(0.0, 5.0, Clock.x * 0.012), 4);
        float dustN = noise3(look * 3.2 + 17.0);
        float off = dot(look, vec3(-0.42, 0.55, 0.722));
        float river = exp(-off * off * 9.0);
        vec3 haze = mix(vec3(0.060, 0.085, 0.230), vec3(0.260, 0.120, 0.100), smoothstep(0.35, 0.75, dustN));
        vec3 back = haze * smoothstep(0.34, 0.82, neb) * (0.50 + 1.00 * river);
        float fold = 1.0 - abs(noise3(look * 5.5 + neb * 4.0) * 2.0 - 1.0);
        back *= 0.60 + 0.95 * fold * fold;
        back *= 1.0 - 0.6 * river * smoothstep(0.50, 0.72, fbm(look * 5.0 + 33.0, 3));
        float clear = smoothstep(0.0, 0.2, d.y);
        vec2 grain = stars(look, 170.0, 0.14 + 0.22 * river, 0.15);
        vec2 mids = stars(look, 94.0, 0.17, 0.35);
        vec2 big = stars(look, 34.0, 0.085, 0.35);
        vec3 star = grain.x * 0.45 * vec3(0.86, 0.90, 1.0);
        star += mids.x * mix(vec3(0.74, 0.85, 1.0), vec3(1.0, 0.88, 0.72), step(0.6, mids.y));
        star += big.x * big.x * big.x * 1.6 * mix(vec3(0.76, 0.88, 1.0), vec3(1.0, 0.84, 0.66), step(0.6, big.y));
        back += star * clear;

        col = mix(col, vec3(0.0), (1.0 - seen) * power);
        col += power * back * seen * (1.0 - light.a);
        col = mix(col, vec3(0.0), light.a * power * 0.92);
        light.rgb /= 1.0 + 0.30 * max(max(light.r, light.g), light.b);
        col += power * light.rgb * 1.12;
        // glow of the hot gas in the eye
        if (c > 0.0) {
            vec3 glow = mix(Primary.rgb, vec3(1.0, 0.45, 0.14), 0.45);
            col += power * glow * (exp(-impact * 0.30) * 0.16 + exp(-impact * 0.11) * 0.055) * mix(0.10, 1.0, seen);
        }
        col = col / (1.0 + 0.16 * max(max(col.r, col.g), col.b));
        col = mix(col, Horizon.rgb, 0.70 * exp(-max(d.y, 0.0) * 12.0));
    }
    finish(col, d);
}
