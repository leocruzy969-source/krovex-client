#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Cosmic Rift: a jagged glowing tear in space with light spilling out, nebula drawn toward it and arcs of energy.

const vec3 MID = vec3(0.6364, 0.5878, 0.4995);

// straight pieces between random points: a torn, jagged line
float jag(float y, float seed, float t) {
    float i = floor(y);
    float f = y - i;
    float a = hash2(vec2(i + 200.0, seed)) - 0.5;
    float b = hash2(vec2(i + 201.0, seed)) - 0.5;
    a += 0.12 * sin(t * 0.7 + i * 2.4 + seed);
    b += 0.12 * sin(t * 0.7 + (i + 1.0) * 2.4 + seed);
    return mix(a, b, f);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 col = gradient(d.y * 0.95, Horizon.rgb, vec3(0.055, 0.016, 0.130), vec3(0.014, 0.005, 0.040));

    if (d.y > -0.10 && power > 0.0) {
        vec3 right = normalize(vec3(-MID.z, 0.0, MID.x));
        vec3 upper = cross(right, MID);
        float c = dot(d, MID);
        vec2 p = vec2(dot(d, right), dot(d, upper));
        p = mat2(0.921, -0.390, 0.390, 0.921) * p;

        // signed distance to the tear (only its front side)
        float line = 0.0;
        float dist = 9.0;
        float gapWide = 0.0;
        float ends = 0.0;
        if (c > 0.15) {
            line = jag(p.y * 7.0, 3.0, t) * 0.150 + jag(p.y * 17.0, 9.0, t) * 0.055 + jag(p.y * 41.0, 5.0, t) * 0.020;
            ends = sat(1.0 - pow(abs(p.y) / 0.56, 2.0));
            gapWide = (0.066 + 0.050 * jag(p.y * 11.0, 21.0, t)) * ends * sqrt(ends) * (1.0 + 0.10 * sin(t * 0.6));
            dist = abs(p.x - line) - gapWide;
            float past = max(abs(p.y) - 0.56, 0.0);
            dist = past > 0.0 ? length(vec2(max(dist, 0.0), past)) : dist;
        }
        float near = exp(-max(dist, 0.0) * 3.2) * smoothstep(0.15, 0.55, c);

        // nebula: streams run toward the tear and speed up close to it
        float s = t * 0.022;
        float w = noise3(d * 1.8 + vec3(-s, 2.0, s));
        vec3 q = d * 2.2 + (d - MID) * (-0.9 * near) + vec3(w * 0.9, w * 0.5 + s, -s) + 14.0;
        float neb = fbm(q, 4);
        float tint = noise3(d * 2.6 + vec3(7.0, w * 1.5, s));
        vec3 violet = mix(Secondary.rgb, vec3(0.42, 0.10, 0.80), 0.50);
        vec3 blue = mix(Primary.rgb, vec3(0.16, 0.32, 0.95), 0.62);
        float cloud = smoothstep(0.36, 0.84, neb);
        float fold = 1.0 - abs(noise3(q * 2.4 + neb * 3.0) * 2.0 - 1.0);
        float fold2 = 1.0 - abs(noise3(q * 5.6 + vec3(neb * 4.0, 5.0, w * 3.0)) * 2.0 - 1.0);
        cloud *= 0.55 + 0.75 * fold * fold + 0.35 * fold2 * fold2 * fold;
        vec3 hue = mix(violet, blue, smoothstep(0.38, 0.66, tint));
                col += power * hue * cloud * 0.40 * (0.75 + 1.1 * near);

        // streaks of matter falling in from both sides
        float streakArea = exp(-max(dist, 0.0) * 5.5) * ends * smoothstep(0.35, 0.65, c);
        if (streakArea > 0.01) {
            float sideOf = p.x - line > 0.0 ? 1.0 : -1.0;
            float flow = max(dist, 0.0) * 5.0 + t * 0.35;
            float lanes = p.y * 13.0 + sideOf * 31.0 + dist * 7.0 * sideOf;
            float str = noise2(vec2(flow, lanes)) * 0.6 + noise2(vec2(flow * 2.3, lanes * 2.7 + 5.0)) * 0.4;
            col += power * mix(Secondary.rgb, Primary.rgb, 0.35) * smoothstep(0.50, 0.86, str) * streakArea * 0.55;
        }

        // stars
        float clear = smoothstep(0.0, 0.2, d.y) * (1.0 - 0.5 * sat(cloud));
        vec2 dust = stars(d, 165.0, 0.20, 0.3);
        vec2 mids = stars(d, 92.0, 0.15, 0.6);
        vec2 big = stars(d, 33.0, 0.08, 0.5);
        vec3 star = dust.x * 0.45 * vec3(0.85, 0.84, 1.0) + mids.x * mix(vec3(0.75, 0.92, 1.0), vec3(1.0, 0.84, 1.0), mids.y);
        star += big.x * big.x * big.x * 1.5 * mix(vec3(0.72, 0.95, 1.0), vec3(1.0, 0.80, 1.0), step(0.5, big.y));
        col += power * clear * star * smoothstep(0.0, 0.03, dist);

        if (c > 0.30) {
            vec3 hot = mix(Primary.rgb, vec3(1.0), 0.60);
            // inside: bright energy that flows, deeper violet in the middle of the widest places
            float inside = 1.0 - smoothstep(-0.006, 0.004, dist);
            float depth = smoothstep(0.0, 0.034, -dist);
            vec3 core = hot;
            if (inside > 0.0) {
                vec3 e = vec3((p.x - line) * 15.0, p.y * 7.0 - t * 0.22, t * 0.12);
                float bend = noise3(e * 0.8 + 3.0);
                float plasma = noise3(e + bend * 2.2) * 0.62 + noise3(e * 2.4 + bend * 3.0) * 0.38;
                float thread = pow(sat(1.0 - abs(plasma - 0.5) * 5.0), 3.0);
                vec3 deep = mix(vec3(0.16, 0.02, 0.36), Secondary.rgb * 0.80, smoothstep(0.35, 0.75, plasma));
                deep += mix(Secondary.rgb, hot, 0.65) * thread * 0.85;
                deep += vec3(0.9) * stars(d, 130.0, 0.30, 0.4).x;
                core = mix(mix(Primary.rgb, vec3(1.0), 0.45) * 1.25, deep, smoothstep(0.0, 0.75, depth));
            }
            col = mix(col, core, inside * power);

            // the burning lip and the light that spills out
            float out2 = max(dist, 0.0);
            float flick = 0.88 + 0.12 * noise2(vec2(p.y * 9.0, t * 0.8)) * 2.0 - 0.12;
            float lip = exp(-out2 * 130.0) * smoothstep(0.0, 0.06, ends);
            float spill = exp(-out2 * 19.0) * 0.46 + exp(-out2 * 5.5) * 0.24;
            col += power * (1.0 - inside) * flick * (hot * lip * 0.75 + mix(Primary.rgb, Secondary.rgb, sat(out2 * 5.0)) * spill) * smoothstep(0.30, 0.65, c);

            // thin cracks that leave the tear
            for (int i = 0; i < 5; i++) {
                float k = float(i);
                float y0 = -0.40 + 0.185 * k + 0.05 * hash1(k + 2.0);
                float sgn = mod(k, 2.0) < 0.5 ? 1.0 : -1.0;
                float x0 = jag(y0 * 7.0, 3.0, t) * 0.150 + jag(y0 * 17.0, 9.0, t) * 0.055;
                float x = (p.x - x0) * sgn;
                float len = 0.17 + 0.14 * hash1(k * 3.1 + 1.0);
                if (x < 0.0 || x > len) continue;
                float slope = (hash1(k * 5.7 + 3.0) - 0.35) * 0.9;
                float yy = p.y - y0 - slope * x - jag(x * 26.0, 40.0 + k, t) * 0.050 * smoothstep(0.0, 0.05, x) - jag(x * 70.0, 50.0 + k, t) * 0.012;
                float fade = 1.0 - x / len;
                float thick = 0.0045 * fade;
                float a = max(abs(yy) - thick, 0.0);
                col += power * fade * (1.0 - inside) * (hot * exp(-a * 420.0) * 0.75 + mix(Primary.rgb, Secondary.rgb, 0.5) * exp(-a * 60.0) * 0.16);
            }

            // arcs of energy jump along the tear, each one fades in and out
            for (int i = 0; i < 3; i++) {
                float k = float(i);
                float clock = t * (0.23 + 0.05 * k) + k * 0.37;
                float lap = mod(floor(clock), 512.0);
                float life = fract(clock);
                float shine = smoothstep(0.0, 0.12, life) * (1.0 - smoothstep(0.30, 0.62, life)) * (0.35 + 0.65 * Clock.z);
                if (shine <= 0.0) continue;
                float y0 = (hash2(vec2(lap, k)) - 0.5) * 0.62;
                float span = 0.10 + 0.10 * hash2(vec2(lap, k + 7.0));
                float v = (p.y - y0) / span;
                if (abs(v) >= 1.0) continue;
                float sgn = hash2(vec2(lap, k + 3.0)) > 0.5 ? 1.0 : -1.0;
                float bow = (1.0 - v * v) * (0.10 + 0.08 * hash2(vec2(lap, k + 11.0)));
                float shake = (noise2(vec2(p.y * 38.0, t * 3.0 + k * 9.0)) - 0.5) * 0.030 + (noise2(vec2(p.y * 110.0, t * 5.0 + k * 5.0)) - 0.5) * 0.010;
                float a = abs(p.x - line * (1.0 - bow * 4.0) - sgn * (bow + gapWide) - shake * (1.0 - v * v));
                col += power * shine * (hot * exp(-a * 330.0) * 0.80 + Primary.rgb * exp(-a * 45.0) * 0.16);
            }
        }
        col = col / (1.0 + 0.22 * max(max(col.r, col.g), col.b));
        col = mix(col, Horizon.rgb, 0.75 * exp(-max(d.y, 0.0) * 12.0));
    }
    finish(col, d);
}
