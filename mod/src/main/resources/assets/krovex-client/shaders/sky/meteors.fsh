#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Meteor Shower: deep starry night with a faint milky way, a warm horizon and elegant meteors from one radiant.

const vec3 RADIANT = vec3(0.4456, 0.7833, 0.4339);
const vec3 BAND = vec3(0.66, -0.42, 0.623);

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.055, 0.062, 0.190), vec3(0.010, 0.014, 0.060));

    if (d.y > -0.10 && power > 0.0) {
        // warm afterglow, stronger on one side
        vec2 flat2 = d.xz / max(length(d.xz), 0.05);
        float warm = 0.5 + 0.5 * dot(flat2, vec2(0.82, 0.57));
        float low = exp(-max(d.y, 0.0) * 6.5);
        col += power * low * smoothstep(-0.02, 0.26, d.y) * warm * mix(Primary.rgb, vec3(1.0, 0.46, 0.40), 0.55) * 0.50;

        // milky way
        float off = dot(d, BAND);
        float river = exp(-off * off * 13.0);
        float n = fbm(d * 3.9 + 4.0, 3);
        float core = exp(-off * off * 70.0);
        float lane = smoothstep(0.44, 0.68, fbm(d * 6.2 + 40.0, 3)) * core;
        float high = smoothstep(0.04, 0.40, d.y);
        float milk = river * smoothstep(0.28, 0.76, n) * (1.0 - 0.78 * lane) * high;
        col += power * milk * mix(vec3(0.13, 0.15, 0.36), vec3(0.42, 0.36, 0.42), core * n * 1.35);

        // stars
        float clear = smoothstep(0.0, 0.24, d.y);
        vec2 dust = stars(d, 175.0, 0.12 + 0.34 * river, 0.2);
        vec2 mid = stars(d, 98.0, 0.19, 0.5);
        vec2 big = stars(d, 35.0, 0.09, 0.45);
        vec3 star = dust.x * 0.45 * vec3(0.82, 0.88, 1.0);
        star += mid.x * mix(vec3(0.72, 0.84, 1.0), vec3(1.0, 0.90, 0.78), step(0.65, mid.y));
        star += big.x * big.x * big.x * 1.6 * mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.86, 0.70), step(0.6, big.y));
        col += power * clear * star;

        // thin cloud strokes low down, lit by the glow
        if (d.y < 0.50) {
            float s = t * 0.012;
            vec3 p = vec3(d.x, d.y * 4.2, d.z) * 2.6;
            float w = noise3(p * 0.8 + vec3(s, 3.0, 0.0));
            float a = fbm(p + vec3(w * 1.8 + s * 2.0, w, -s), 4);
            float cover = smoothstep(0.50, 0.78, a) * (1.0 - smoothstep(0.16, 0.50, d.y));
            vec3 cloud = mix(vec3(0.075, 0.062, 0.160), mix(Primary.rgb, vec3(0.98, 0.45, 0.50), 0.72) * 0.95, warm * exp(-max(d.y, 0.0) * 5.0) * 0.85);
            col = mix(col, cloud, cover * 0.72 * power);
        }

        // meteors: every slot waits, then one slides away from the radiant
        vec3 side = normalize(cross(RADIANT, vec3(0.0, 1.0, 0.0)));
        vec3 lift = cross(side, RADIANT);
        for (int i = 0; i < 10; i++) {
            float k = float(i);
            float big2 = i == 0 ? 1.0 : 0.0;
            float period = i == 0 ? 13.0 : 4.4 + 2.6 * fract(k * 0.618);
            float clock = t / period + fract(k * 0.381 + 0.2);
            float seconds = fract(clock) * period;
            if (seconds > 3.0) continue;
            float lap = mod(floor(clock), 1000.0);
            float r1 = hash2(vec2(lap + 3.0, k));
            float r2 = hash2(vec2(lap + 5.0, k + 31.0));
            float lasts = mix(1.1 + 0.9 * r2, 3.0, big2);
            if (seconds > lasts) continue;
            float life = seconds / lasts;
            // neighbours in time leave in different directions
            float way = (k * 0.618 + r1 * 0.8 + lap * 0.37) * TAU;
            vec3 toward = side * cos(way) + lift * sin(way);
            float begin = 0.16 + 0.95 * r2;
            float travel = mix(0.42 + 0.35 * r1, 0.80, big2);
            float at = begin + travel * (life * (1.15 - 0.15 * life));
            vec3 head = RADIANT * cos(at) + toward * sin(at);
            if (dot(d, head) < 0.55) continue;
            vec3 ahead = toward * cos(at) - RADIANT * sin(at);
            float along = -dot(d, ahead);
            float across = abs(dot(d, cross(head, ahead)));
            float longTail = mix(0.28 + 0.20 * r1, 0.62, big2) * smoothstep(0.0, 0.35, life);
            longTail = min(longTail, at - begin + 0.02);
            float shine = smoothstep(0.0, 0.18, life) * (1.0 - smoothstep(0.62, 1.0, life)) * mix(0.70 + 0.45 * r2, 1.25, big2);
            shine *= smoothstep(0.02, 0.14, head.y);
            float wide = mix(0.0023 + 0.0013 * r2, 0.0055, big2);
            float x = sat(along / max(longTail, 0.001));
            float inTail = step(0.0, along) * step(along, longTail);
            float taper = wide * (1.0 - 0.75 * x);
            float body = exp(-pow(across / taper, 2.0)) * inTail * pow(1.0 - x, 1.7);
            float veil = exp(-pow(across / (taper * 3.8), 2.0)) * inTail * pow(1.0 - x, 2.4);
            float gap = length(vec2(along, across));
            float dot2 = exp(-pow(gap / (wide * 1.25), 2.0));
            float halo = exp(-gap / (wide * 4.5)) * 0.30;
            vec3 tailHue = mix(mix(Primary.rgb, vec3(0.72, 0.92, 1.0), step(0.6, r1) * 0.8), vec3(0.55, 0.60, 1.0), x * 0.6);
            col += power * shine * (vec3(1.0, 0.98, 0.94) * dot2 * 1.1 + tailHue * (body * 0.85 + veil * 0.28 + halo));
        }
        col = mix(col, Horizon.rgb, 0.60 * exp(-max(d.y, 0.0) * 14.0));
    }
    finish(col, d);
}
