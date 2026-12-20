#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Digital Rain: columns of small glowing signs falling at several depths, with a ceiling of drifting code above.

float bitOf(float value, float place) { return step(0.5, fract(floor(value / place) * 0.5)); }

float bar(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a;
    vec2 ba = b - a;
    return length(pa - ba * clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0));
}

// a made-up sign built from a few strokes, p in 0..1; soft = blur in cell units
float sign2(vec2 p, float seed, float soft) {
    p = (p - 0.5) * 1.28 + 0.5;
    if (p.x < 0.0 || p.x > 1.0 || p.y < 0.0 || p.y > 1.0) return 0.0;
    float h = floor(hash1(seed * 0.731 + 0.17) * 4096.0);
    float m = 9.0;
    float form = hash1(seed * 1.37 + 5.1);
    if (form < 0.34) {
        m = min(m, bar(p, vec2(0.18, 0.80), vec2(0.82, 0.80)));
        m = min(m, bar(p, vec2(0.50, 0.94), vec2(0.50 - 0.28 * bitOf(h, 1.0), 0.10)));
    } else if (form < 0.67) {
        m = min(m, bar(p, vec2(0.22, 0.88), vec2(0.22, 0.12)));
        m = min(m, bar(p, vec2(0.22, 0.50 + 0.38 * bitOf(h, 2.0)), vec2(0.80, 0.50 + 0.38 * bitOf(h, 2.0))));
    } else {
        m = min(m, bar(p, vec2(0.80, 0.88), vec2(0.28, 0.12)));
        m = min(m, bar(p, vec2(0.20, 0.62), vec2(0.80, 0.62)));
    }
    if (bitOf(h, 4.0) > 0.5) m = min(m, bar(p, vec2(0.18, 0.12), vec2(0.82, 0.12)));
    if (bitOf(h, 8.0) > 0.5) m = min(m, bar(p, vec2(0.80, 0.88), vec2(0.80, 0.30)));
    if (bitOf(h, 16.0) > 0.5) m = min(m, bar(p, vec2(0.30, 0.38), vec2(0.70, 0.38)));
    if (bitOf(h, 32.0) > 0.5) m = min(m, bar(p, vec2(0.66, 0.30), vec2(0.86, 0.12)));
    return 1.0 - smoothstep(0.050 - soft * 0.4, 0.065 + soft, m);
}

// one depth of falling columns: x = light of the signs, y = how white (head of the stream)
vec2 rain(float around, float tall, float columns, float speed, float seed, float soft) {
    float x = around * columns;
    float y = tall * columns / TAU;
    float column = floor(x);
    float row = floor(y);
    float r = hash2(vec2(column, seed));
    float r2 = hash2(vec2(column + 17.0, seed * 3.0));
    float reach = 26.0 + floor(r * 22.0);
    float place = (row + Clock.x * speed * (0.65 + 0.8 * r2)) / reach + r * 31.0;
    float lap = floor(place);
    float s = fract(place);
    if (hash2(vec2(column + seed * 11.0, mod(lap, 977.0))) > 0.80) return vec2(0.0);
    float cells = s * reach;
    float tail = exp(-s * 4.6) * (1.0 - smoothstep(0.80, 1.0, s));
    float head = (1.0 - smoothstep(0.6, 1.8, cells));
    float birth = smoothstep(0.0, 0.5, cells);
    float own = hash2(vec2(column * 1.7 + seed, row + 400.0));
    float beat = floor(Clock.x * (0.25 + 0.9 * own) + own * 50.0);
    float shape = sign2(fract(vec2(x, y)), own * 711.0 + mod(beat, 811.0) + seed, soft);
    float mood = 0.65 + 0.35 * own;
    return vec2(shape * birth * (tail * mood + head * 0.55), head);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x * 0.05;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.006, 0.072, 0.036), vec3(0.002, 0.022, 0.012));

    if (d.y > -0.10 && power > 0.0) {
        // slow green fog with soft bright places
        float fog = fbm(vec3(d.x * 2.2 + t, d.y * 2.6 + t * 1.4, d.z * 2.2), 3);
        float glow = smoothstep(0.42, 0.80, fog);
        col += power * Primary.rgb * glow * vec3(0.06, 0.085, 0.07) * (1.0 - 0.4 * d.y);
        col *= 0.80 + 0.40 * fog;

        float flatLen = max(length(d.xz), 0.04);
        float around = atan(d.z, d.x) / TAU + 0.5;
        float side = 1.0 - smoothstep(0.34, 0.66, d.y);
        vec3 tint = Primary.rgb;
        vec3 white = mix(Primary.rgb, vec3(0.92, 1.0, 0.95), 0.78);
        if (side > 0.0) {
            float tall = log((1.0 + d.y) / flatLen);
            vec2 far = rain(around, tall, 400.0, 5.0, 3.0, 0.16);
            vec2 mid = rain(around, tall, 250.0, 6.0, 2.0, 0.09);
            vec2 close = rain(around, tall, 140.0, 6.5, 1.0, 0.05);
            float low = 0.45 + 0.55 * smoothstep(0.0, 0.16, d.y);
            col += power * low * side * far.x * mix(tint, white, far.y * 0.4) * 0.34;
            col += power * low * side * mid.x * mix(tint, white, mid.y * 0.8) * 0.62;
            float edge = 1.0 - smoothstep(0.32, 0.60, d.y);
            col += power * low * edge * close.x * mix(tint, white, close.y) * 0.95;
            // light of the close streams in the air around them
            float cx = around * 140.0;
            float lit = hash2(vec2(floor(cx), 1.0));
            col += power * edge * low * tint * 0.020 * lit;
        }
        // ceiling: rows of code far above, waves of light pass through it
        float above = smoothstep(0.36, 0.72, d.y);
        if (above > 0.0) {
            vec2 p = d.xz / max(d.y, 0.3) * 17.0;
            p += vec2(t * 3.0, t * 5.0);
            vec2 cell = floor(p);
            float own = hash2(cell + 9.0);
            float wave = smoothstep(0.46, 0.80, noise3(vec3(cell * 0.21, Clock.x * 0.22)));
            float spark = pow(0.5 + 0.5 * sin(Clock.x * (0.4 + own) + own * 60.0), 6.0);
            float beat = floor(Clock.x * (0.2 + 0.5 * own) + own * 50.0);
            float shape = sign2(fract(p), own * 533.0 + mod(beat, 811.0), 0.09);
            float shown = step(0.38, hash2(cell.yx + 71.0));
            col += power * above * shown * shape * mix(tint, white, spark * wave * 0.5) * (0.05 + 0.30 * wave + 0.45 * spark * wave) * (0.4 + 0.6 * own);
        }
        col = mix(col, Horizon.rgb, 0.65 * exp(-max(d.y, 0.0) * 13.0));
    }
    finish(col, d);
}
