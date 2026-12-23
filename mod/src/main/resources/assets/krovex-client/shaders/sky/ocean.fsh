#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Under water, looking up: the sun shines through the rippling surface, wide shafts of light fade down into the deep teal,
// far hills of the sea floor stand in the haze, a small school of fish passes, plankton drifts.

const vec2 LOW = vec2(0.82, 0.57);
const mat2 SPIN = mat2(0.80, 0.60, -0.60, 0.80);

// Small things floating in the air, evenly spread at every height: plankton. They travel against "move"
// (sideways and down on the sides of the sky; straight above they come and go softly instead of running to one point).
// xy = place inside the fleck (1 = one cell), z = how visible 0..1, w = its random number.
vec4 fleck(vec3 d, float scale, vec3 move, float amount) {
    move = mod(move, 1024.0);
    vec3 cell = floor(d * scale + move);
    vec3 id = mod(cell, 1024.0);
    vec3 rnd = hash33(id);
    if (rnd.x > amount) return vec4(9.0, 9.0, 0.0, 0.0);
    vec3 centre = cell + 0.3 + hash33(id + 19.7) * 0.4 - move;
    float far = max(length(centre), 0.01);
    float seen = 1.0 - smoothstep(0.08, 0.33, abs(far - scale));
    vec3 n = centre / far;
    vec3 o = (d - n) * scale;
    vec3 side = cross(n, abs(n.y) < 0.8 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0));
    side /= max(length(side), 0.01);
    return vec4(dot(o, side), dot(o, cross(side, n)), seen, rnd.y);
}

// height of the waves on the surface
float swell(vec2 p, float t) {
    float a = noise3(vec3(p * 0.9 + t * 0.05, t * 0.16));
    float b = noise3(vec3(SPIN * p * 2.1 - t * 0.07, 20.0 + t * 0.26));
    float c = noise3(vec3(p * 4.7 + t * 0.11, 40.0 + t * 0.40));
    return a * 0.55 + b * 0.30 + c * 0.15;
}

// one small fish seen from the side, nose at +x, about 1 long; wag bends its tail
float fish(vec2 p, float wag) {
    p.y += wag * 0.10 * smoothstep(0.1, -0.5, p.x);
    float body = 1.0 - length(vec2((p.x - 0.05) / 0.42, p.y / (0.125 * (1.0 + 0.5 * p.x))));
    float tail = 0.13 + (-0.32 - p.x) * 0.55 - abs(p.y);
    tail = min(min(tail, p.x + 0.50 + abs(p.y) * 0.5), -0.26 - p.x) * 6.0;
    float v = max(body * 1.4, tail);
    return smoothstep(0.0, 0.25, v);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 aqua = Primary.rgb;
    vec3 deep = mix(Secondary.rgb, vec3(0.006, 0.105, 0.155), 0.72);
    vec3 sun = normalize(vec3(LOW.x, 0.92, LOW.y));
    float to = max(dot(d, sun), 0.0);
    float up = max(d.y, 0.0);
    float side = max(length(d.xz), 0.08);
    vec2 ring = d.xz / side;
    float el = d.y / side;
    float bright = 0.5 + 0.5 * dot(ring, LOW) * smoothstep(1.0, 0.6, d.y);
    vec3 col = gradient(d.y, mix(Horizon.rgb, vec3(0.014, 0.175, 0.225), 0.55), vec3(0.016, 0.255, 0.325), vec3(0.045, 0.42, 0.49));
    col *= 0.72 + 0.48 * bright;
    col += vec3(0.04, 0.26, 0.26) * pow(to, 4.0);
    if (d.y > -0.07) {
        vec3 sum = col;

        // the surface from below
        float high = smoothstep(0.24, 0.72, up);
        if (high > 0.0) {
            vec2 p = d.xz / (up + 0.12) * 2.1;
            float h = swell(p, t);
            vec2 tilt = vec2(swell(p + vec2(0.09, 0.0), t), swell(p + vec2(0.0, 0.09), t)) - h;
            tilt += (vec2(noise3(vec3(p * 9.0 + t * 0.2, 60.0 + t * 0.7)), noise3(vec3(p * 9.0 + 31.0 - t * 0.15, 80.0 + t * 0.6))) - 0.5) * 0.036;
            vec2 r = SPIN * p * 21.0;
            tilt += (vec2(noise3(vec3(r - t * 0.3, 90.0 + t * 0.9)), noise3(vec3(r + 17.0 + t * 0.25, 110.0 + t * 0.8))) - 0.5) * 0.026;
            // where the light bends through to the sky it is bright, past that the surface mirrors the deep
            vec3 n = normalize(vec3(-tilt.x * 3.0, 1.0, -tilt.y * 3.0));
            float face = dot(d, n);
            float window = smoothstep(0.46, 0.93, face);
            float spot = pow(to, 14.0);
            window = mix(window, 1.0, spot * 0.75);
            vec3 out1 = normalize(d + vec3(n.x, 0.0, n.z) * 0.9);
            float glare = max(dot(out1, sun), 0.0);
            vec3 skin = mix(vec3(0.014, 0.225, 0.295), vec3(0.10, 0.54, 0.60), window);
            skin = mix(skin, aqua * vec3(0.92, 0.97, 0.98), window * smoothstep(0.02, 0.10, length(tilt)) * 0.30);
            skin += vec3(0.24, 0.62, 0.56) * (pow(glare, 12.0) * 0.30 + spot * 0.35);
            skin += vec3(0.62, 0.72, 0.62) * (pow(glare, 60.0) * 0.40 + pow(to, 90.0) * 0.55);
            sum = mix(sum, skin, high * 0.92);
        }

        // soft murk, slowly rolling
        vec3 q = d * vec3(2.0, 3.0, 2.0) + vec3(t * 0.02, -t * 0.012, 0.0);
        float murk = noise3(q) * 0.62 + noise3(q * 2.3 + 4.0) * 0.38;
        sum += aqua * vec3(0.06, 0.16, 0.17) * (murk - 0.45) * (1.0 - high * 0.7) * smoothstep(0.02, 0.34, up);

        // wide shafts of light: planes that all hang from the sun, softer and dimmer with depth
        vec3 e1 = normalize(vec3(-sun.z, 0.0, sun.x));
        vec3 e2 = cross(sun, e1);
        vec2 fan = vec2(dot(d, e1), dot(d, e2));
        fan /= max(length(fan), 0.05);
        float ray = noise3(vec3(fan * 3.1, 5.0 + t * 0.05)) * 0.55 + noise3(vec3(fan * 7.5, 25.0 - t * 0.08)) * 0.30 + noise3(vec3(fan * 17.0, 45.0 + t * 0.12)) * 0.15;
        ray = smoothstep(0.42, 0.78, ray);
        float reach = smoothstep(0.02, 0.50, up) * smoothstep(0.985, 0.88, to) * smoothstep(sun.y + 0.02, sun.y - 0.16, d.y) * pow(sat(0.5 + 0.5 * dot(d, sun)), 2.5);
        sum += vec3(0.20, 0.62, 0.60) * mix(vec3(1.0), aqua, 0.4) * ray * reach * 0.55;

        // hills of the sea floor in the haze, the far ones paler
        if (el < 0.36) {
            vec3 haze = mix(Horizon.rgb, vec3(0.014, 0.185, 0.235), 0.70) * (0.75 + 0.45 * bright);
            for (int i = 0; i < 3; i++) {
                float k = float(i);
                float f = 1.5 + 0.5 * k;
                float ridge = noise3(vec3(ring * f, 3.0 + k * 9.0)) * 0.60 + noise3(vec3(ring * f * 2.7, 8.0 + k * 9.0)) * 0.26 + noise3(vec3(ring * f * 7.7, 1.0 + k * 9.0)) * 0.10 + noise3(vec3(ring * f * 21.0, 6.0 + k * 9.0)) * 0.04;
                float top = (0.30 - 0.085 * k) * smoothstep(0.34, 0.80, ridge);
                float soft = 0.022 - 0.007 * k;
                float a = smoothstep(soft, -soft, el - top) * step(0.004, top);
                vec3 rock = mix(haze, deep, 0.28 + 0.24 * k);
                rock = mix(rock, haze, smoothstep(0.12, 0.0, el) * 0.45);
                sum = mix(sum, rock, a * (0.72 + 0.10 * k));
            }
        }

        // a school of small fish far away, swimming together past the hills
        {
            float turn = 0.95 - t * 0.010;
            vec2 mid = vec2(cos(turn), sin(turn));
            float x = dot(ring, vec2(-mid.y, mid.x));
            float y = el - 0.36 - 0.02 * sin(t * 0.21) - x * 0.10;
            if (dot(ring, mid) > 0.0 && abs(x) < 0.34 && abs(y) < 0.11) {
                vec2 p = vec2(x, y) * 31.0;
                for (int i = 0; i < 2; i++) {
                    float k = float(i);
                    float row = floor(p.y / 1.10 + 0.5 * k);
                    float push = hash1(row + 40.0 + 9.0 * k) * 5.0 + 0.3 * sin(t * 0.4 + row * 1.7 + k * 2.0);
                    float cx = floor((p.x + push) / 2.3);
                    float r = hash2(vec2(cx, row) + 70.0 + 31.0 * k);
                    vec2 at = vec2((cx + 0.5) * 2.3 - push + (r - 0.5) * 1.1, (row + 0.5 - 0.5 * k) * 1.10 + (fract(r * 17.0) - 0.5) * 0.55);
                    if (length(at / vec2(8.0, 2.4)) + fract(r * 7.0) * 0.45 < 1.0) {
                        vec2 o = (p - at) / (0.50 + 0.28 * fract(r * 31.0));
                        float f = fish(o, sin(t * (5.0 + r) + r * 40.0));
                        sum = mix(sum, mix(deep, vec3(0.030, 0.27, 0.32), 0.25 + 0.3 * smoothstep(-0.05, 0.08, o.y)), f * 0.55);
                    }
                }
            }
        }

        col = mix(col, sum, Clock.y);
        col = mix(col, Horizon.rgb, smoothstep(0.09, 0.0, d.y) * 0.9);

        // plankton, drifting, some close and out of focus
        float low = smoothstep(-0.02, 0.12, d.y) * Clock.y;
        vec4 g = fleck(d, 70.0, vec3(t * 0.22, 0.4 * sin(t * 0.2) - t * 0.10, -t * 0.16), 0.24);
        if (g.z > 0.0) {
            float r = length(g.xy) / 0.15;
            col += mix(aqua, vec3(0.85, 1.0, 0.85), g.w) * exp(-r * r * 4.0) * g.z * (0.30 + 0.20 * sin(t * (0.6 + g.w) + g.w * 70.0)) * low;
        }
        g = fleck(d.zyx, 17.0, vec3(t * 0.12, 0.3 * sin(t * 0.17) - t * 0.06, t * 0.09), 0.16);
        if (g.z > 0.0) {
            float r = length(g.xy) / (0.08 + 0.08 * g.w);
            col += aqua * vec3(0.8, 1.0, 1.0) * smoothstep(1.0, 0.45, r) * g.z * 0.10 * low;
        }
    }
    finish(col, d);
}
