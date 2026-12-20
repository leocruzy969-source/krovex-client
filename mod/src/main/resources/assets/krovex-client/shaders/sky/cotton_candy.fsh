#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Cotton candy: fluffy spun sugar clouds in pink, baby blue and lilac, soap bubbles rising between them, sugar sparkle.

const vec3 SUN = vec3(0.55, 0.62, 0.56);

// Small things floating in the air, evenly spread at every height: snow, petals, embers, bubbles. They travel against "move"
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

vec3 toward(float az, float el) {
    return vec3(cos(az) * cos(el), sin(el), sin(az) * cos(el));
}

// small round puffs: xy = which way they face, z = how far they bulge
vec3 puffs(vec2 p) {
    vec2 cell = floor(p);
    vec4 sum = vec4(0.0, 0.0, 0.0, 0.0001);
    for (int i = 0; i < 9; i++) {
        vec2 c = cell + vec2(float(i % 3) - 1.0, float(i / 3) - 1.0);
        vec2 o = p - c - 0.2 - texelFetch(NoiseSampler, ivec2(c) & 255, 0).rg * 0.6;
        float far = dot(o, o);
        float room = max(1.0 - far * 0.80, 0.0);
        float w = exp(-far * 6.0) * room * room;
        sum += vec4(o, far, 1.0) * w;
    }
    return vec3(sum.xy / sum.w, 1.0 - 1.6 * sum.z / sum.w);
}

// spun sugar: many soft curls, about -0.5..0.5
float fluff(vec3 p, float t) {
    p += vec3(0.0, -t * 0.05, 0.0);
    float a = noise3(p);
    float b = noise3(TURN * p * 2.1 + a * 0.9 + 4.0);
    float c = noise3(p * 4.3 + b * 1.2);
    float e = noise3(TURN * p * 9.0 + c);
    return a * 0.40 + b * 0.30 + c * 0.19 + e * 0.11 - 0.5;
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 sun = normalize(SUN);
    float toSun = 0.5 + 0.5 * dot(d, sun);
    vec3 col = gradient(d.y * 1.1, vec3(1.0, 0.86, 0.90), vec3(0.73, 0.80, 0.98), vec3(0.45, 0.63, 0.93));
    col = mix(col, vec3(1.0, 0.95, 0.90), pow(toSun, 10.0) * 0.45);
    if (d.y > -0.07) {
        float side = max(length(d.xz), 0.05);
        float el = d.y / side;
        vec2 ring = d.xz / side;
        // sugar sparkle behind the clouds
        vec2 st = d.y > 0.1 ? stars(d, 70.0, 0.16, 0.9) : vec2(0.0);
        col += vec3(1.0, 0.97, 1.0) * st.x * 0.45 * smoothstep(0.1, 0.5, d.y) * Clock.y;

        float high = asin(clamp(d.y, -1.0, 1.0));
        vec3 sum = vec3(0.0);
        float open = 1.0;
        // clouds, near ones first: a heap of round puffs on a soft flat base
        for (int i = 0; i < 19; i++) {
            if (open < 0.02) break;
            float k = float(i);
            float h1 = hash1(k * 1.7 + 2.0);
            float h2 = hash1(k * 2.3 + 11.0);
            // 0..5 big and near, 6..12 floating higher, 13..18 small and far
            float group = i < 6 ? 0.0 : (i < 13 ? 1.0 : 2.0);
            float az = i < 6 ? k * 1.047 + h1 * 0.45 : (i < 13 ? (k - 6.0) * 2.4 + 1.35 + h1 * 0.5 : (k - 13.0) * 1.047 + h1 * 0.5);
            float lift = i < 6 ? 0.17 + 0.10 * h2 : (i < 13 ? 0.46 + 0.14 * (k - 6.0) + 0.06 * h2 : 0.085 + 0.05 * h2);
            float size = i < 6 ? 0.27 + 0.09 * h1 : (i < 13 ? 0.12 + 0.10 * h1 : 0.10 + 0.05 * h1);
            if (abs(high - lift) > size * 0.98) continue;
            vec3 mid = toward(az + t * (0.0060 - 0.0018 * group), lift + 0.008 * sin(t * 0.13 + k * 2.0));
            float turn = dot(d, mid);
            if (turn < 1.0 - size * size * 0.74) continue;
            vec3 across = normalize(vec3(-mid.z, 0.0, mid.x));
            vec3 above = cross(across, mid);
            if (above.y < 0.0) above = -above;
            vec2 p = vec2(dot(d, across), dot(d, above)) / size;
            if (p.y < -0.50 || abs(p.x) > 1.18 || p.y > 0.86 - 0.45 * p.x * p.x) continue;
            float curl = fluff(vec3(p * 2.5, k * 7.0), t);
            vec2 q = p + vec2(curl, curl * 0.6) * 0.10;
            float total = 0.0;
            vec3 lean = vec3(0.0);
            for (int j = 0; j < 8; j++) {
                float n = float(j);
                float r1 = hash1(n * 3.1 + k * 5.3);
                float r2 = hash1(n * 7.7 + k * 2.9);
                // six puffs along the base, three on top
                vec2 c = j < 6 ? vec2((n - 2.5) * 0.30 + (r1 - 0.5) * 0.14, -0.10 + 0.10 * r2) : vec2((n - 6.5) * 0.36 + (r1 - 0.5) * 0.24 + (h2 - 0.5) * 0.3, 0.18 + 0.20 * r2);
                float wide = j < 6 ? 0.38 - 0.016 * (n - 2.5) * (n - 2.5) + 0.06 * r1 : 0.25 + 0.12 * r2;
                vec2 o = (q - c) / wide;
                float g = exp(5.0 * (1.0 - dot(o, o)));
                total += g;
                lean += vec3(o, 1.0 - dot(o, o)) * g;
            }
            float f = log(total + 0.0001) / 5.0;
            lean /= total + 0.0001;
            // the underside is nearly flat and soft
            f = min(f, (q.y + 0.40) * 2.6);
            if (f < -0.62) continue;
            vec3 small = puffs(p * 4.3 + k * 11.0 + vec2(curl, 0.4 * sin(p.x * 4.0 + k * 2.0) - curl) * 1.5);
            f += curl * 0.80 + (small.z - 0.45) * 0.30 - 0.05;
            float cover = smoothstep(0.0, 0.30, f);
            cover *= 0.35 + 0.65 * cover;
            cover = sat(cover * 1.15);
            if (cover <= 0.0) continue;
            vec3 face = across * lean.x + above * lean.y - mid * sqrt(max(lean.z, 0.0));
            float light = sat(0.56 + dot(face, sun) * 0.34 + lean.y * 0.12 + curl * 0.78 + (small.z - 0.5) * 0.10 + dot(small.xy, vec2(0.25, 0.50)) * 0.26 + 0.20 * p.y);
            float hue = smoothstep(0.30, 0.70, noise3(vec3(p * 1.25 + k * 3.0, t * 0.03 + k)) * 0.75 + 0.25 * step(0.5, fract(k * 0.5 + 0.25 * group)));
            vec3 low = mix(vec3(0.93, 0.62, 0.80), vec3(0.60, 0.72, 0.96), hue);
            vec3 mid1 = mix(vec3(1.0, 0.78, 0.88), vec3(0.75, 0.88, 1.0), hue);
            vec3 body = mix(low, mid1, smoothstep(0.0, 0.50, light));
            body = mix(body, vec3(1.0, 0.975, 0.985), smoothstep(0.45, 1.0, light) * 0.88);
            body = mix(body, vec3(0.98, 0.86, 0.93), 0.22 * group * step(1.5, group));
            body = mix(body, Horizon.rgb, 0.85 * smoothstep(0.13, 0.0, d.y));
            sum += body * cover * open;
            open *= 1.0 - cover;
        }
        // a low far bank all the way round
        if (open > 0.02 && el < 0.30) {
            vec3 p = vec3(ring.x, el * 1.3 - t * 0.005, ring.y) * 9.0;
            float curl = noise3(p) * 0.50 + noise3(TURN * p * 2.1) * 0.30 + noise3(p * 4.3) * 0.20 - 0.5;
            float top = 0.05 + 0.20 * noise3(vec3(ring * 2.6 + t * 0.004, 3.0)) + 0.05 * noise3(vec3(ring * 7.0, 8.0));
            float f = (top - el) * 9.0 + curl * 1.3;
            float cover = smoothstep(0.0, 0.45, f) * 0.92;
            float light = sat(0.70 + curl * 1.2 - 0.45 * smoothstep(0.1, 1.1, f));
            float hue = smoothstep(0.35, 0.65, noise3(vec3(ring * 2.0, 20.0 + t * 0.02)));
            vec3 body = mix(mix(vec3(0.96, 0.72, 0.85), vec3(0.72, 0.80, 0.98), hue), vec3(1.0, 0.95, 0.97), light * 0.8);
            body = mix(body, Horizon.rgb, 0.12 + 0.8 * smoothstep(0.10, 0.0, d.y));
            sum += body * cover * open;
            open *= 1.0 - cover;
        }
        col = mix(col, sum + col * open, Clock.y);
        // bubbles, two depths
        for (int i = 0; i < 2; i++) {
            float k = float(i);
            vec4 f = fleck(i == 0 ? d : d.zyx, 13.0 - 6.5 * k, vec3(0.4 * sin(t * 0.37 + k), -t * (0.42 - 0.17 * k), 0.4 * cos(t * 0.31)), 0.17 + 0.05 * k);
            if (f.z > 0.0) {
                float size = 0.12 + 0.16 * f.w;
                vec2 p = f.xy / size;
                float r = length(p);
                if (r < 1.05) {
                    float rim = smoothstep(0.62, 0.98, r);
                    vec3 rainbow = 0.78 + 0.30 * cos(vec3(0.0, 2.1, 4.2) + p.x * 2.2 + p.y * 3.0 + r * 4.0 + t * 0.6 + f.w * 9.0);
                    vec2 h = p - vec2(-0.40, 0.45);
                    float glint = smoothstep(0.20, 0.10, length(h * vec2(1.0, 1.5))) + 0.5 * smoothstep(0.10, 0.05, length(p + vec2(-0.42, 0.48)));
                    float inside = smoothstep(1.0, 0.96, r) * f.z * smoothstep(0.0, 0.1, d.y) * Clock.y;
                    col = mix(col, rainbow, inside * (0.10 + 0.80 * rim * rim));
                    col = mix(col, vec3(1.0), sat(glint) * inside * 0.9);
                }
            }
        }
    }
    finish(col, d);
}
