#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Pastel Dawn: the sun comes up behind a sea of soft clouds. Towers in cream, peach and lavender stand in rings around you and
// flocks of birds pass.

const vec3 SUN = vec3(0.7766, 0.1987, 0.5978);

// Cauliflower noise: round bumps with sharp creases between them, bumps on bumps. 0..1
float billow(vec3 p, int octaves) {
    float sum = 0.0;
    float amp = 0.5;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        float n = noise3(p) * 2.0 - 1.0;
        sum += amp * sqrt(n * n + 0.004);
        total += amp;
        p = TURN * p * 2.13 + 5.3;
        amp *= 0.52;
    }
    return sum / total;
}

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 sheet(vec3 d, vec3 c, float az) {
    vec3 e = vec3(-sin(az), 0.0, cos(az));
    return vec2(dot(d, e), dot(d, cross(e, c))) / max(dot(d, c), 0.05);
}

// a gull far away: 1 on the line of its wings. p in half wing spans
float bird(vec2 p, float flap, float soft) {
    float x = abs(p.x);
    if (x > 1.1 || abs(p.y) > 0.9) return 0.0;
    float line = flap * x * (1.5 - x) + 0.16 * sin(min(x, 1.0) * 3.14) - 0.06;
    float thick = 0.105 * (1.0 - x) + 0.028;
    float wing = (1.0 - smoothstep(thick - soft * 0.5, thick + soft, abs(p.y - line))) * (1.0 - smoothstep(1.0 - soft, 1.0 + soft, x));
    float body = 1.0 - smoothstep(0.8, 1.25, length((p + vec2(0.0, 0.05)) * vec2(6.0, 7.0)));
    return max(wing, body);
}

// One ring of standing clouds. x = how much sunlight, y = cover, z = how thin (edge), w = big shape
vec4 bank(vec3 d, vec3 sun, float freq, float tall, float seed, float t) {
    vec3 p = vec3(d.x, d.y * 1.15, d.z) * freq + seed + vec3(t * 0.004, 0.0, -t * 0.003) * freq;
    float big = noise3(p * 0.36) * 0.70 + noise3(p * 0.85 + 5.0) * 0.30;
    float reach = tall * (0.25 + 1.65 * smoothstep(0.30, 0.72, big));
    float away = length(d - sun);
    reach -= 0.12 * exp(-away * away * 11.0) + 0.10 * exp(-away * away * 90.0);
    float rise = (reach - d.y) / (0.22 * tall + 0.05);
    if (rise < -1.3) return vec4(0.0);
    float s1 = noise3(p * 0.9) - 0.5;
    float s2 = noise3(p * 0.9 + 31.0) - 0.5;
    vec3 swirl = vec3(s1, s2, s2 - s1);
    vec3 q = p * 1.35 + swirl * 0.45 + vec3(0.0, -t * 0.010, 0.0);
    if (rise < -0.9) return vec4(0.0);
    float k = billow(q, 4);
    float dens = k * 1.15 + min(rise, 1.5) * 0.30;
    float cover = smoothstep(0.400, 0.465, dens);
    if (cover <= 0.0) return vec4(0.0);
    vec3 to = sun - d * dot(sun, d);
    to = normalize(to + vec3(0.0, 0.18, 0.0));
    float face = (k - billow(q + to * 0.10, 3)) * 2.6 + (k - billow(q + to * 0.34, 1)) * 1.5;
    float thin = 1.0 - smoothstep(0.40, 0.62, dens);
    return vec4(sat(0.46 + face + thin * 0.16), cover, thin, dens);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    float toSun = dot(d, SUN);
    float side = smoothstep(-0.6, 1.0, toSun);
    vec3 col = gradient(d.y * 1.05, Horizon.rgb, vec3(0.80, 0.70, 0.90), vec3(0.47, 0.62, 0.90));
    if (d.y > -0.07 && power > 0.0) {
        float up = max(d.y, 0.0);
        // morning air: cream and rose on the side of the sun, lavender and blue opposite
        vec3 warm = gradient(up * 1.15, vec3(1.0, 0.88, 0.70), vec3(1.0, 0.70, 0.68), vec3(0.52, 0.61, 0.90));
        vec3 cool = gradient(up * 1.35, vec3(1.0, 0.77, 0.77), vec3(0.75, 0.66, 0.91), vec3(0.42, 0.57, 0.89));
        vec3 sky = mix(cool, warm, side);
        float glow = exp(-length(d - SUN) * 3.2);
        sky = mix(sky, vec3(1.0, 0.90, 0.74), glow * 0.85);
        float ball = length(d - SUN);
        sky += vec3(1.0, 0.88, 0.66) * exp(-ball * 13.0) * 0.45;
        sky = mix(sky, vec3(1.0, 0.985, 0.92), smoothstep(0.062, 0.055, ball));

        // last pale stars and a thin moon on the far side
        vec2 s1 = stars(d, 70.0, 0.07, 0.4);
        sky += s1.x * 0.45 * smoothstep(0.45, 0.85, d.y - 0.25 * side);
        vec3 mo = aim(3.45, 0.62);
        if (dot(d, mo) > 0.98) {
            vec2 q = sheet(d, mo, 3.45) / 0.050;
            float disc2 = 1.0 - smoothstep(0.97, 1.03, length(q));
            float bite = smoothstep(0.97, 1.05, length(q - vec2(0.36, 0.18)));
            sky = mix(sky, vec3(1.0, 0.97, 0.93), disc2 * (0.10 + 0.82 * bite));
        }

        // long feathers of high cloud, lit rose
        vec2 f = d.xz / (up + 0.55) * 1.7;
        vec3 c3 = vec3(dot(f, vec2(0.85, -0.53)) * 0.75 + t * 0.006, t * 0.004, dot(f, vec2(0.53, 0.85)) * 1.9);
        vec3 wr = vec3(noise3(c3 * 0.8 + 3.0), 0.0, noise3(c3 * 0.8 + 33.0)) - 0.5;
        c3 += wr * vec3(1.5, 0.0, 1.5);
        float base2 = fbm(c3 * 0.8 + 9.0, 3);
        float hair = fbm(c3 * vec3(1.4, 1.0, 5.2), 4);
        float feather = smoothstep(0.40, 0.68, base2) * (0.30 + 0.95 * smoothstep(0.30, 0.75, hair)) * smoothstep(0.10, 0.36, d.y);
        float wave = 0.5 + 0.5 * sin(dot(d.xz, vec2(0.85, 0.52)) * 5.0 + wr.x * 5.0 + t * 0.5);
        vec3 fc = mix(vec3(1.0, 0.82, 0.88), vec3(1.0, 0.91, 0.82), side) + vec3(0.05) * wave;
        sky = mix(sky, fc, sat(feather) * (0.62 + 0.16 * wave));

        // clouds in two rings
        vec3 shadeFar = mix(vec3(0.76, 0.66, 0.88), vec3(0.92, 0.66, 0.72), side);
        vec3 shade = mix(Secondary.rgb * vec3(0.82, 0.80, 0.90), vec3(0.80, 0.58, 0.74), side);
        vec3 lit = mix(vec3(1.0, 0.87, 0.86), vec3(1.0, 0.93, 0.82), side);
        vec3 mid = mix(Primary.rgb, vec3(1.0, 0.72, 0.76), 0.5);
        for (int layer = 0; layer < 2; layer++) {
            float l = float(layer);
            if (d.y < 0.62) {
                vec4 b = layer == 0 ? bank(d, SUN, 6.6, 0.20, 23.0, t) : bank(d, SUN, 3.6, 0.215, 47.0, t * 1.6);
                if (b.y > 0.0) {
                    vec3 dark = mix(shadeFar, shade, l);
                    vec3 c = mix(dark, mid, smoothstep(0.18, 0.52, b.x));
                    c = mix(c, lit, smoothstep(0.45, 0.86, b.x));
                    c += vec3(1.0, 0.80, 0.55) * b.z * b.z * glow * 0.55;
                    // light from under the horizon
                    c = mix(c, mix(vec3(1.0, 0.78, 0.72), vec3(1.0, 0.86, 0.68), side), 0.42 * exp(-up * 7.0));
                    sky = mix(sky, c, b.y * 0.98);
                }
            }
        }
        // birds: loose arrows of nine
        if (d.y < 0.60)
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float s = fract(t / (34.0 + 3.0 * k) + k * 0.31 + 0.10);
            float way = mod(k, 2.0) < 0.5 ? 1.0 : -1.0;
            float az = 0.80 + k * 1.5708 + way * (s - 0.5) * 1.7;
            float el = 0.30 + 0.025 * k + 0.05 * sin(s * 5.0 + k);
            vec3 c = aim(az, el);
            if (dot(d, c) < 0.965) continue;
            float show = smoothstep(0.0, 0.10, s) * (1.0 - smoothstep(0.90, 1.0, s));
            vec2 g = sheet(d, c, az);
            if (dot(g, g) > 0.06) continue;
            g.x *= way;
            for (int j = 0; j < 9; j++) {
                float n = float(j);
                float arm = mod(n, 2.0) < 0.5 ? 1.0 : -1.0;
                float back = floor((n + 1.0) * 0.5);
                vec2 at = vec2(0.10 - back * 0.042, arm * back * 0.020 - 0.01 * back);
                at += vec2(0.010, 0.008) * (vec2(hash1(n + k * 9.0), hash1(n + k * 9.0 + 50.0)) - 0.5) + 0.004 * vec2(sin(t * 0.5 + n * 2.0), sin(t * 0.7 + n));
                float size = 0.0165 + 0.004 * hash1(n + 20.0);
                vec2 b = (g - at) / size;
                if (dot(b, b) > 2.0) continue;
                float flap = 0.10 + 0.50 * sin(t * 5.2 + n * 1.3 + k) * (0.55 + 0.45 * sin(t * 0.6 + n));
                float a = bird(b, flap, 0.0010 / size) * show * 0.82;
                sky = mix(sky, vec3(0.36, 0.27, 0.46), a);
            }
        }
        sky = mix(sky, Horizon.rgb, 0.90 * exp(-up * 24.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
