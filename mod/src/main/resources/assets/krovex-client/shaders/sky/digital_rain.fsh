#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Digital Rain: streams of glowing signs fall round you at four depths. The signs stand still and the light runs down over them, a
// white one leads each stream. Above, the streams thin out into calm dark green air.

const int SIGNS = 23;
// every sign is four strokes on a grid of 5 by 7 points, two strokes in one number
const ivec2 STROKES[SIGNS] = ivec2[SIGNS](
    ivec2(1224745, 1225003), ivec2(7473968, 1081608), ivec2(1048624, 9537816), ivec2(11700914, 706088), ivec2(11703857, 442476), ivec2(2796328, 3179272),
    ivec2(7441192, 1056946), ivec2(7022880, 106522), ivec2(3181289, 3179272), ivec2(6756640, 374515), ivec2(8588592, 378676), ivec2(9571569, 401506),
    ivec2(731424, 3256857), ivec2(1048626, 1126675), ivec2(7260952, 725169), ivec2(478512, 475252), ivec2(216368, 1048832), ivec2(1231656, 1048832),
    ivec2(207136, 274660), ivec2(998641, 1050392), ivec2(9568304, 1196324), ivec2(9118768, 378676), ivec2(199984, 7176448)
);

// how far p is from one stroke
float stroke(vec2 p, int code) {
    vec2 a = vec2(float(code & 7), float((code >> 3) & 7));
    vec2 b = vec2(float((code >> 6) & 7), float((code >> 9) & 7));
    vec2 pa = p - a;
    vec2 ba = b - a;
    return length(pa - ba * clamp(dot(pa, ba) / max(dot(ba, ba), 0.01), 0.0, 1.0));
}

// one sign, p in 0..1 of its cell. soft = size of a pixel in grid steps. x = the sign, y = its shine
vec2 sign2(vec2 p, float pick, float soft) {
    float turn = fract(pick * 7.13) < 0.5 ? p.x : 1.0 - p.x;
    vec2 g = vec2(turn * 7.0 - 1.5, p.y * 8.6 - 1.3);
    ivec2 code = STROKES[int(pick * float(SIGNS)) % SIGNS];
    float m = min(min(stroke(g, code.x & 4095), stroke(g, code.x >> 12)), min(stroke(g, code.y & 4095), stroke(g, code.y >> 12)));
    return vec2(smoothstep(0.36 + soft, 0.36 - soft, m), exp(-m * 1.5));
}

// one depth of streams. rgb = light, w = how much it hides what is behind
vec4 rain(vec2 at, float up, float columns, float speed, float filled, float seed, float soft, float shine) {
    vec2 p = at * columns;
    p.y /= 1.22;
    vec2 cell = floor(p);
    vec2 in1 = p - cell;
    float r = hash2(vec2(cell.x, seed));
    float r2 = hash2(vec2(cell.x + 17.0, seed * 3.0));
    // the streams reach up to different heights
    float roof = 0.42 + 0.38 * r2;
    if (up > roof) return vec4(0.0);
    float reach = 15.0 + floor(r * 17.0);
    float place = (p.y + Clock.x * speed * (0.70 + 0.70 * r2)) / reach + r * 31.0;
    float lap = floor(place);
    if (hash2(vec2(cell.x + seed * 11.0, mod(lap, 977.0))) > filled) return vec4(0.0);
    float cells = (place - lap) * reach;
    float s = place - lap;
    float tail = exp(-s * 3.4) * (1.0 - smoothstep(0.55, 0.96, s));
    float head = 1.0 - smoothstep(0.7, 1.7, cells);
    float light = smoothstep(0.0, 0.35, cells) * smoothstep(roof, roof - 0.30, up);
    if (light * tail < 0.01) return vec4(0.0);
    float own = hash2(vec2(cell.x * 1.7 + seed, mod(cell.y, 977.0) + 400.0));
    // some signs change now and then
    float beat = floor(Clock.x * (0.12 + 0.75 * own * own) + own * 50.0);
    vec2 sign1 = sign2(in1, hash2(vec2(own * 511.0 + seed, mod(beat, 811.0))), soft);
    float mood = 0.55 + 0.45 * fract(own * 13.7);
    vec3 lead = mix(Primary.rgb, vec3(0.94, 1.0, 0.96), 0.82);
    vec3 col = mix(Primary.rgb * mix(vec3(0.55, 0.80, 0.70), vec3(1.0), tail), lead, head);
    vec2 middle = (in1 - 0.5) * vec2(1.0, 0.8);
    float air = exp(-dot(middle, middle) * 9.0);
    vec3 glow = light * (col * sign1.x * (tail * mood + head * 0.45) + Primary.rgb * (sign1.y * tail * 0.16 + air * (tail * 0.07 + head * 0.24)) * shine);
    return vec4(glow, light * sat(tail * 1.3) * (0.55 + 0.45 * sign1.x));
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.003, 0.050, 0.027), vec3(0.001, 0.012, 0.008));

    if (d.y > -0.08 && Clock.y > 0.0) {
        vec3 sky = col;
        float up = max(d.y, 0.0);
        // slow green air with soft light places, brighter low down where the streams end
        vec3 q = d * 1.9 + vec3(t * 0.018, t * 0.026, 0.0);
        float fog = fbm(q + (noise3(q * 0.8 + 7.0) - 0.5) * 0.9, 4);
        sky *= 0.72 + 0.56 * fog;
        sky += Primary.rgb * vec3(0.30, 0.42, 0.36) * smoothstep(0.38, 0.85, fog) * (0.12 * exp(-up * 2.2) + 0.060);
        sky += Primary.rgb * vec3(0.16, 0.30, 0.22) * exp(-up * 5.5) * 0.30;

        if (d.y < 0.80 && d.y > 0.0) {
            float level = max(length(d.xz), 0.05);
            vec2 at = vec2(atan(d.z, d.x) / TAU + 0.5, log((1.0 + d.y) / level) / TAU);
            // size of a pixel, larger where the columns stand closer
            float px = 0.0062 / TAU / level;
            vec4 a = rain(at, up, 104.0, 5.2, 0.34, 1.0, 104.0 * px, 1.2);
            vec4 b = rain(at + vec2(0.0, 0.17), up, 180.0, 5.4, 0.56, 2.0, 180.0 * px, 1.0);
            vec4 c = rain(at + vec2(0.0, 0.31), up, 290.0, 5.0, 0.66, 3.0, 290.0 * px, 0.8);
            vec4 e = rain(at, up, 450.0, 4.6, 0.72, 4.0, 450.0 * px, 0.5);
            vec3 sum = a.rgb * 1.15 + (1.0 - 0.80 * a.w) * (b.rgb * 0.98 + (1.0 - 0.80 * b.w) * (c.rgb * vec3(0.52, 0.62, 0.60) + (1.0 - 0.75 * c.w) * e.rgb * vec3(0.20, 0.30, 0.31)));
            sky += sum * smoothstep(0.0, 0.10, d.y);
        }
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-up * 22.0));
        vec3 over = max(sky - 0.85, 0.0);
        sky = min(sky, 0.85) + 0.15 * over / (over + 0.15);
        col = mix(col, sky, Clock.y);
    }
    finish(col, d);
}
