#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Neon evening: the striped sun over a glowing skyline, dark mountains, stars, slow searchlights.

// skyline ring: cell of the building at this turn, with its height
float building(float cell, float count, float seed, float tall) {
    float c = mod(cell, count);
    float block = mod(floor(cell / 7.0), count / 7.0);
    return tall * (0.25 + 0.75 * hash1(c * 1.37 + seed) * (0.35 + 0.65 * hash1(block * 2.1 + seed)));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 neon = Primary.rgb;
    vec3 night = Secondary.rgb;
    vec3 cyan = vec3(0.20, 0.85, 1.0);
    vec3 sunDir = normalize(vec3(0.812, 0.29, 0.555));
    float toSun = dot(d, sunDir);
    float breathe = 0.90 + 0.10 * sin(t * 0.45);

    vec3 col = gradient(d.y * 1.1, vec3(0.62, 0.11, 0.48), vec3(0.17, 0.035, 0.33), night * 0.8 + vec3(0.004, 0.002, 0.02));
    col += neon * exp(-max(d.y, 0.0) * 7.0) * 0.26 * breathe;
    col += vec3(1.0, 0.32, 0.35) * pow(max(toSun, 0.0), 7.0) * 0.34 * breathe;

    if (d.y > -0.07) {
        // stars, haze clouds combed along the horizon
        float up = smoothstep(0.10, 0.50, d.y);
        vec2 s1 = stars(d, 120.0, 0.20, 0.6);
        vec2 s2 = stars(d, 48.0, 0.09, 0.5);
        vec3 starlight = mix(vec3(1.0, 0.75, 0.95), vec3(0.65, 0.90, 1.0), s1.y) * s1.x * 0.7 + mix(vec3(1.0, 0.70, 0.95), vec3(0.6, 0.95, 1.0), s2.y) * s2.x;
        vec3 q = d * vec3(2.1, 4.2, 2.1) + vec3(t * 0.02, t * 0.012, -t * 0.012);
        q += (noise3(q * 1.2 + 8.0) - 0.5) * 1.1;
        float haze = noise3(q) * 0.5 + noise3(q * 2.3 + 3.0) * 0.28 + noise3(q * 5.0) * 0.15 + noise3(q * 10.5) * 0.07;
        float puff = smoothstep(0.44, 0.80, haze);
        float rim = smoothstep(0.40, 0.52, haze) * smoothstep(0.66, 0.52, haze);
        float warm = 0.5 + 0.5 * toSun;
        col += starlight * up * (1.0 - puff * 0.9) * Clock.y;
        col = mix(col, mix(vec3(0.24, 0.06, 0.42), mix(neon, vec3(1.0, 0.45, 0.40), 0.35), warm * warm * 0.75), puff * 0.55 * Clock.y);
        col += mix(vec3(0.30, 0.12, 0.75), neon, warm) * rim * 0.14 * Clock.y;

        // the sun
        vec3 right = normalize(vec3(-sunDir.z, 0.0, sunDir.x));
        vec3 over = cross(right, sunDir);
        vec2 p = vec2(dot(d, right), dot(d, over)) / 0.235;
        if (toSun > 0.5) {
            float r = length(p);
            float disc = smoothstep(1.006, 0.994, r);
            float v = p.y * 0.5 + 0.5;
            vec3 face = mix(neon, vec3(1.0, 0.52, 0.22), smoothstep(0.15, 0.60, v));
            face = mix(face, vec3(1.0, 0.90, 0.42), smoothstep(0.50, 1.0, v));
            // gaps slide down and grow
            float row = (0.34 - p.y) * 5.2 - t * 0.16;
            float gap = sat((0.40 - p.y) * 0.44);
            float f = abs(fract(row) - 0.5) * 2.0;
            float cut = smoothstep(gap - 0.035, gap + 0.035, f) ;
            cut = mix(1.0, cut, smoothstep(0.40, 0.28, p.y));
            col = mix(col, face * breathe * 1.05, disc * cut * Clock.y);
            col += (neon * 0.55 + vec3(0.30, 0.12, 0.05)) * exp(-max(r - 1.0, 0.0) * 4.5) * (1.0 - disc) * 0.55 * breathe * Clock.y;
        }

        if (d.y < 0.62) {
            float turn = atan(d.z, d.x) / TAU + 0.5;
            vec2 ring = normalize(d.xz + vec2(0.00001, 0.0));
            float el = d.y / max(length(d.xz), 0.1);

            // searchlights
            for (int i = 0; i < 3; i++) {
                float k = float(i);
                float at = 1.9 + k * 1.75 + 0.1 * sin(k * 5.0);
                vec2 foot = vec2(cos(at), sin(at));
                float x = dot(ring, vec2(-foot.y, foot.x));
                float lean = 0.55 * sin(t * (0.13 + 0.03 * k) + k * 2.1);
                float off = abs(x - el * lean) / (0.012 + el * 0.065);
                float beam = exp(-off * off * 1.6) * smoothstep(0.75, 0.02, el) * step(0.0, dot(ring, foot)) * smoothstep(0.0, 0.05, el);
                col += mix(cyan, neon, 0.25 + 0.3 * k) * beam * 0.20 * Clock.y;
            }

            // mountains far behind
            float m = noise3(vec3(ring * 3.1, 4.0)) * 0.55 + noise3(vec3(ring * 7.3, 9.0)) * 0.28 + abs(noise3(vec3(ring * 16.0, 2.0)) - 0.5) * 0.34;
            float ridge = 0.015 + 0.20 * smoothstep(0.30, 0.85, m);
            float hill = smoothstep(0.0015, -0.0015, el - ridge);
            vec3 rock = mix(vec3(0.36, 0.07, 0.42), vec3(0.13, 0.03, 0.25), sat(el / 0.16));
            col = mix(col, rock, hill * Clock.y);
            col += neon * exp(-abs(el - ridge) * 260.0) * 0.45 * Clock.y;

            // two rows of towers
            for (int i = 0; i < 2; i++) {
                float k = float(i);
                float count = 336.0 - 112.0 * k;
                float x = turn * count + k * 0.37;
                float cell = floor(x);
                float in1 = x - cell;
                float at = ((cell + 0.5 - k * 0.37) / count - 0.5) * TAU;
                float tall = building(cell, count, 3.0 + k * 40.0, 0.135 + 0.03 * k) * (0.55 + 0.75 * smoothstep(0.35, 0.75, noise3(vec3(cos(at) * 2.2, sin(at) * 2.2, 20.0 + k * 9.0))));
                float gapless = step(0.04, in1) * step(in1, 0.98);
                float wall = smoothstep(0.0012, -0.0012, el - tall) * gapless;
                if (wall > 0.0) {
                    float rnd = hash1(mod(cell, count) * 3.1 + k * 7.0);
                    vec3 trim = rnd > 0.62 ? cyan : neon;
                    vec3 body = mix(vec3(0.20, 0.035, 0.30), vec3(0.050, 0.012, 0.115), sat(el / 0.09)) * (1.0 - 0.30 * k);
                    vec2 w = vec2(in1 * 4.0, el * (330.0 - 90.0 * k));
                    vec2 wc = floor(w);
                    vec2 wf = w - wc;
                    float id = hash2(wc + vec2(mod(cell, count) * 5.0, k * 91.0));
                    float beat = 0.5 + 0.5 * sin(t * (0.25 + id * 0.8) + id * 60.0);
                    float lit = step(0.62, id) * smoothstep(0.10, 0.35, beat);
                    float pane = smoothstep(0.12, 0.22, wf.x) * smoothstep(0.88, 0.78, wf.x) * smoothstep(0.18, 0.30, wf.y) * smoothstep(0.82, 0.70, wf.y);
                    body += mix(vec3(1.0, 0.72, 0.42), trim, step(0.80, id) * 0.8) * lit * pane * (0.55 + 0.25 * k);
                    float sweep = exp(-pow((fract(turn * 2.0 - t * 0.035) - 0.5) * 22.0, 2.0));
                    float edge = exp(-(tall - el) * 700.0) + 0.35 * smoothstep(0.10, 0.04, in1) + 0.35 * smoothstep(0.92, 0.98, in1);
                    body += trim * edge * (0.45 + 0.8 * sweep) * breathe;
                    col = mix(col, body, wall * Clock.y);
                }
            }
            col = mix(col, Horizon.rgb * 1.1 + neon * 0.10, smoothstep(0.075, 0.0, el) * 0.78);
        }
    }
    finish(col, d);
}
