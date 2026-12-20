#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Northern lights: long folded curtains at different distances, crossing the sky in different directions. They are drawn on a
// wide flat ceiling, where the rays of one curtain run side by side, so nothing points at the spot straight above.

// smooth noise along a line, 0..1
float wave(float x) {
    float i = floor(x);
    float f = x - i;
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(hash1(i), hash1(i + 1.0), f);
}

// one curtain: x = light, y = height in it 0..1
vec2 curtain(vec2 q, float angle, float away, float tall, float wide, float seed, float t) {
    vec2 n = vec2(cos(angle), sin(angle));
    float s = dot(q, vec2(-n.y, n.x));
    float v = away - dot(q, n);
    if (abs(s) > wide || v < -0.75 || v > tall * 1.5 + 0.75) return vec2(0.0);
    v += (wave(s * 0.95 + seed + t * 0.045) - 0.5) * 0.95 + (wave(s * 2.1 + seed * 2.0 - t * 0.08) - 0.5) * 0.30
            + 0.030 * sin(s * 8.0 + t * 0.55 + seed);
    float top = tall * (0.55 + 0.9 * wave(s * 1.1 + seed * 5.0 + t * 0.07));
    float h = v / top;
    if (h < -0.12 || h > 1.5) return vec2(0.0);
    float lean = s + v * 0.10;
    float rays = 0.30 + 1.25 * wave(lean * 15.0 + seed + t * 0.30) * wave(lean * 37.0 - t * 0.45) + 0.30 * wave(lean * 83.0 + t * 0.8);
    float swell = 0.28 + 0.85 * smoothstep(0.20, 0.72, wave(s * 0.90 - t * 0.11 + seed * 7.0));
    float light = smoothstep(-0.05, 0.03, h) * (1.15 * exp(-max(h, 0.0) * 2.3) + 0.55 * exp(-max(h, 0.0) * 26.0)) * smoothstep(1.5, 0.4, h);
    light *= mix(1.0, rays, smoothstep(0.0, 0.14, h) * 0.85) * swell;
    return vec2(light * smoothstep(wide, wide * 0.45, abs(s)), sat(h));
}

// noise with sharp crests, 0..1
float ridge(vec3 p) {
    return 1.0 - abs(noise3(p) * 2.0 - 1.0);
}

void main() {
    vec3 d = normalize(skyPos);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.018, 0.070, 0.130), vec3(0.008, 0.018, 0.055));
    if (d.y > -0.07) {
        float t = Clock.x;
        vec3 green = Primary.rgb;
        vec3 blue = Secondary.rgb;
        vec3 violet = mix(blue, vec3(0.72, 0.22, 1.0), 0.62);

        // fine stars and a little dust band
        float dust = smoothstep(0.40, 0.80, noise3(d * 3.0 + 5.0) * 0.6 + noise3(d * 7.0) * 0.4);
        vec2 st = stars(d, 150.0, 0.16 + 0.20 * dust, 0.5);
        vec2 big = stars(d, 58.0, 0.07, 0.35);
        float clear = smoothstep(0.0, 0.25, d.y);
        col += vec3(0.030, 0.045, 0.085) * dust * clear;
        vec3 starlight = mix(vec3(0.75, 0.86, 1.0), vec3(1.0, 0.92, 0.80), st.y) * st.x * 0.60 + mix(vec3(0.80, 0.90, 1.0), vec3(1.0, 0.88, 0.75), big.y) * big.x * 0.85;

        // curtains, far to near
        vec3 glow = vec3(0.0);
        float sum = 0.0;
        vec2 q = d.xz / (max(d.y, 0.0) + 0.36);
        float reach = smoothstep(2.65, 1.75, length(q));
        if (reach > 0.0) {
            q += 0.16 * sin(q.yx * 2.3 + vec2(0.7, 2.9) + t * 0.06);
            for (int i = 0; i < 6; i++) {
                float k = float(i);
                float away = i == 4 ? 0.40 : (i == 5 ? -0.25 : 1.50 - 0.08 * k);
                vec2 c = curtain(q, 0.95 + k * 1.57 + 0.22 * sin(k * 4.0), away, i > 3 ? 0.70 : 1.15, i > 3 ? 2.0 : 1.45, 3.7 + k * 17.3, t);
                c.x *= i > 3 ? 0.62 : 1.0;
                vec3 tint = mix(green, blue, smoothstep(0.10, 0.42, c.y));
                tint = mix(tint, violet, smoothstep(0.25, 0.65, c.y));
                tint = mix(tint, mix(green, vec3(1.0), 0.35), smoothstep(0.10, 0.0, c.y) * 0.5);
                glow += tint * c.x * reach;
                sum += c.x * reach;
            }
        }

        // light the curtains throw into the air around them
        float air = exp(-pow((d.y - 0.34) * 3.2, 2.0)) * (0.45 + 0.55 * noise3(d * 1.6 + vec3(t * 0.03, 0.0, 0.0)));
        glow += mix(green, blue, 0.35) * air * 0.15;

        // where curtains cross they share their light instead of burning out
        glow /= 1.0 + 0.55 * max(sum - 0.55, 0.0);

        // far away, low over the mountains: the feet of more curtains
        vec2 ring = d.xz / max(length(d.xz), 0.1);
        float el = d.y / max(length(d.xz), 0.1);
        if (el < 0.55) {
            vec3 at = vec3(ring * 2.4, t * 0.045);
            float foot = 0.085 + 0.16 * noise3(at);
            float h = el - foot;
            float ray = noise3(vec3(ring * 26.0, t * 0.22)) * 0.6 + noise3(vec3(ring * 60.0, 7.0 - t * 0.35)) * 0.4;
            float there = smoothstep(0.40, 0.66, noise3(vec3(ring * 1.9, 11.0 + t * 0.035)));
            float far = smoothstep(-0.012, 0.012, h) * (exp(-max(h, 0.0) * 9.0) * (0.30 + 1.1 * ray * ray) + 0.5 * exp(-max(h, 0.0) * 70.0)) * smoothstep(0.55, 0.30, el);
            glow += mix(green, blue, smoothstep(0.03, 0.20, h)) * far * there * 0.48 * (1.0 - 0.6 * sat(sum));
            glow += mix(green, blue, 0.4) * 0.10 * exp(-abs(el - 0.09) * 14.0);
        }

        glow *= Clock.y;
        col += starlight * clear * (1.0 - 0.65 * sat(sum));
        glow /= 1.0 + 0.38 * max(glow.r, max(glow.g, glow.b));
        col += glow * 0.95;
        if (el < 0.30) {
            // two ranges of mountains, the near one with a little green light on its slopes
            float m1 = ridge(vec3(ring * 2.7 + 0.4, 2.0)) * 0.56 + ridge(vec3(ring * 6.7 + 0.3, 5.0)) * 0.29 + ridge(vec3(ring * 17.0 + 0.2, 8.0)) * 0.15;
            float m2 = ridge(vec3(ring * 3.9 + 0.6, 40.0)) * 0.55 + ridge(vec3(ring * 9.3 + 0.3, 43.0)) * 0.29 + ridge(vec3(ring * 23.0 + 0.2, 46.0)) * 0.16;
            float r1 = 0.02 + 0.20 * smoothstep(0.30, 1.05, m1);
            float r2 = 0.13 * smoothstep(0.32, 1.05, m2);
            vec3 rock1 = mix(Horizon.rgb, vec3(0.022, 0.085, 0.125), smoothstep(0.0, 0.11, el) * 0.85);
            vec3 rock2 = mix(Horizon.rgb, vec3(0.010, 0.040, 0.066), smoothstep(-0.01, 0.07, el) * 0.90);
            col = mix(col, rock1 + green * 0.05 * exp(-(r1 - el) * 60.0), smoothstep(0.0025, -0.0025, el - r1) * Clock.y);
            col = mix(col, rock2 + green * 0.035 * exp(-(r2 - el) * 80.0), smoothstep(0.0020, -0.0020, el - r2) * Clock.y);
        }
    }
    finish(col, d);
}
