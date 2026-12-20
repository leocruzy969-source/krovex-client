#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Galaxy: you float right next to a huge tilted spiral. Its disc is a real plane in space that the view ray meets, so the near edge is
// bigger than the far one. Opposite hangs a galaxy seen from the edge, and far ones are scattered everywhere.

const vec3 MAIN = vec3(0.6402, 0.6133, 0.4625);

// the disc at place q (in galaxy radii); returns light, a = how much it hides
vec4 spiral(vec2 q, float turn, float seed) {
    float r = length(q);
    if (r > 1.35) return vec4(0.0);
    float lr = log(max(r, 0.02));
    // swirled copy of the plane: noise drawn in it is pulled out along the arms
    float a = -lr * 2.55 + turn;
    float cs = cos(a);
    float sn = sin(a);
    vec2 w = vec2(q.x * cs - q.y * sn, q.x * sn + q.y * cs) / max(r, 0.02);
    float s1 = noise3(vec3(w * 2.6, lr * 3.0 + seed));
    float s2 = noise3(vec3(w * 6.0, lr * 8.0 + seed + 20.0));
    float s3 = noise3(vec3(w * 13.0, lr * 18.0 + seed + 40.0));
    float s4 = noise3(vec3(w * 25.0, lr * 36.0 + seed + 60.0));
    float rough = s1 * 0.40 + s2 * 0.30 + s3 * 0.20 + s4 * 0.10;
    // two main arms plus weaker ones between
    float wob = (s1 - 0.5) * 1.1 + (s2 - 0.5) * 0.5;
    vec2 w1 = vec2(w.x * cos(wob) - w.y * sin(wob), w.x * sin(wob) + w.y * cos(wob));
    float two = 0.5 + 0.5 * (w1.x * w1.x - w1.y * w1.y);
    float c2 = w1.x * w1.x - w1.y * w1.y;
    float four = 0.5 + 0.5 * (2.0 * c2 * c2 - 1.0);
    float arm = pow(two, 2.6) + 0.38 * pow(four, 3.0) * smoothstep(0.25, 0.6, r);
    // dust on the inner edge of each arm: the same arm, a bit further round
    float sh = 0.46;
    vec2 w2 = vec2(w1.x * cos(sh) - w1.y * sin(sh), w1.x * sin(sh) + w1.y * cos(sh));
    float lane = pow(0.5 + 0.5 * (w2.x * w2.x - w2.y * w2.y), 7.0);
    float feather = smoothstep(0.48, 0.80, s2 * 0.45 + s3 * 0.35 + s1 * 0.30);
    // fine grain that is not pulled along the arms: single star clouds
    vec2 g0 = vec2(q.x * cos(turn) - q.y * sin(turn), q.x * sin(turn) + q.y * cos(turn));
    float grain = smoothstep(0.30, 0.85, noise2(g0 * 15.0 + 90.0) * 0.6 + noise2(g0 * 37.0 + 30.0) * 0.4);
    vec2 sg = g0 * 105.0;
    vec2 sc = floor(sg);
    float sr = hash2(sc + 7.0);
    vec2 so = sg - sc - 0.2 - 0.6 * vec2(fract(sr * 57.31), fract(sr * 91.17));
    float dots = smoothstep(0.22, 0.02, length(so)) * smoothstep(0.55, 1.0, fract(sr * 13.7)) * 1.25;
    float fade = exp(-r * 2.1) * smoothstep(1.30, 0.75, r + (rough - 0.5) * 0.7);
    float inner = exp(-r * r * 46.0);
    vec3 blue = mix(vec3(0.36, 0.52, 1.0), vec3(0.62, 0.62, 1.0), s1);
    vec3 hue = mix(blue, Primary.rgb * vec3(1.0, 0.92, 0.82), exp(-r * 4.2));
    float light = fade * (0.22 + dots * (0.55 + 2.6 * arm) + 2.9 * arm * smoothstep(0.02, 0.30, r) * (0.22 + 1.2 * rough * rough * 1.6)) + exp(-r * 7.5) * 0.42;
    vec3 col = hue * light;
    // star clusters and pink gas knots strung along the arms
    float knots = smoothstep(0.60, 0.95, s3 * 0.4 + s2 * 0.35 + grain * 0.35) * arm;
    col += vec3(0.62, 0.80, 1.0) * knots * fade * 2.4;
    float pink = smoothstep(0.63, 0.82, s4 * 0.40 + s2 * 0.62) * arm * smoothstep(0.16, 0.3, r) * (0.25 + 1.2 * grain);
    col += vec3(1.0, 0.25, 0.50) * pink * fade * 2.6;
    float dust = sat(lane * (0.45 + 0.9 * feather) + feather * 0.42 * arm) * smoothstep(0.05, 0.16, r) * smoothstep(1.1, 0.5, r);
    col *= 1.0 - dust * vec3(0.72, 0.82, 0.90);
    col += mix(Primary.rgb, vec3(1.0, 0.80, 0.50), 0.4) * inner * 0.75;
    return vec4(col, sat(light * 1.3 + dust * fade * 2.0));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.4;
    vec3 col = gradient(d.y * 1.1, Horizon.rgb, vec3(0.016, 0.022, 0.066), vec3(0.005, 0.007, 0.026));
    if (d.y > -0.06 && power > 0.0) {
        vec3 light = vec3(0.0);
        float hide = 0.0;
        // faint coloured clouds of gas behind everything
        float n = fbm(d * 2.3 + vec3(4.0, t * 0.006, 0.0), 4);
        float m = noise3(d * 2.9 + 40.0);
        float fold = 1.0 - abs(noise3(d * 6.0 + n * 4.0) * 2.0 - 1.0);
        light += mix(vec3(0.050, 0.085, 0.240), vec3(0.210, 0.070, 0.210), smoothstep(0.35, 0.72, m)) * smoothstep(0.40, 0.82, n) * (0.45 + 0.9 * fold * fold);

        // the big one
        vec3 e1 = normalize(vec3(-MAIN.z, 0.0, MAIN.x));
        vec3 e2 = cross(e1, MAIN);
        vec3 lean = normalize(e2 * 0.83 + e1 * 0.42);
        vec3 up = normalize(lean * 0.90 - MAIN * 0.52);
        vec3 ex = normalize(cross(up, MAIN));
        vec3 ez = cross(ex, up);
        const float FAR = 1.22;
        float down = dot(d, up);
        float c = dot(d, MAIN);
        if (c > 0.1) {
            float turn = -t * 0.020;
            float hitAt = dot(MAIN * FAR, up) / (abs(down) < 0.0001 ? 0.0001 : down);
            if (hitAt > 0.0 && hitAt < 6.0) {
                vec3 hit = d * hitAt - MAIN * FAR;
                vec4 g = spiral(vec2(dot(hit, ex), dot(hit, ez)), turn, 3.0);
                light += g.rgb * 0.92;
                hide = g.a;
            }
            // the ball of old stars in the middle stands out of the disc
            vec3 near = d * (c * FAR) - MAIN * FAR;
            float h = dot(near, up);
            float b = sqrt(dot(near - up * h, near - up * h) + h * h * 2.2);
            light += vec3(1.0, 0.78, 0.50) * (exp(-b * 15.0) * 0.75 + exp(-b * 4.6) * 0.17) * (0.95 + 0.05 * sin(t * 0.6));
            light += vec3(1.0, 0.95, 0.84) * exp(-b * b * 700.0) * 0.8;
        }

        // the one seen from the edge, on the other side
        vec3 c2 = normalize(vec3(-0.80, 0.47, -0.42));
        if (dot(d, c2) > 0.85) {
            vec3 f1 = normalize(vec3(-c2.z, 0.0, c2.x));
            vec3 f2 = cross(f1, c2);
            vec2 q = vec2(dot(d, f1), dot(d, f2)) / dot(d, c2);
            q = vec2(q.x * 0.91 - q.y * 0.42, q.x * 0.42 + q.y * 0.91);
            float bow = q.y + 0.10 * q.x * q.x;
            float nn = fbm(vec3(q.x * 26.0, q.y * 70.0, 5.0), 4);
            float x = abs(q.x);
            float thin = exp(-abs(bow) * (62.0 + x * 60.0)) * smoothstep(0.40, 0.10, x + (nn - 0.5) * 0.12) * exp(-x * 2.4);
            float ball = exp(-length(q * vec2(1.0, 1.75)) * 19.0);
            float lane = exp(-pow(abs(bow + 0.004 + (nn - 0.5) * 0.012) * 165.0, 2.0)) * smoothstep(0.34, 0.16, x);
            vec3 g = mix(vec3(0.52, 0.58, 1.0), vec3(1.0, 0.78, 0.55), exp(-x * 9.0)) * thin * (0.50 + 0.95 * nn) * 1.5;
            g += vec3(1.0, 0.82, 0.60) * (ball * 1.35 + exp(-length(q) * 7.0) * 0.10);
            g *= 1.0 - lane * vec3(0.80, 0.88, 0.93) * (0.55 + 0.6 * nn);
            light += g;
            hide = max(hide, sat(thin + ball + lane * 0.7));
        }

        // many far galaxies, each a small leaning disc
        vec3 p = d * 5.5;
        vec3 cell = floor(p);
        vec3 rnd = hash33(cell + 2.0);
        if (rnd.x < 0.42) {
            vec3 mid = normalize(cell + 0.5 + (hash33(cell + 9.7) - 0.5) * 0.4);
            vec3 e = normalize(vec3(-mid.z, 0.0, mid.x) + vec3(0.0001, 0.0, 0.0));
            vec2 q = vec2(dot(d, e), dot(d, cross(mid, e))) * 5.5;
            float a = rnd.y * TAU;
            q = vec2(q.x * cos(a) - q.y * sin(a), q.x * sin(a) + q.y * cos(a));
            float size = 0.035 + 0.075 * rnd.z * rnd.z;
            float r = length(q * vec2(1.0, 1.4 + 2.8 * fract(rnd.y * 7.0))) / size;
            float th = atan(q.y * 2.0, q.x + 0.00001) * 2.0 + log(r + 0.05) * 3.0;
            float g = exp(-r * 1.9) * (0.75 + 0.45 * sin(th) * smoothstep(0.2, 1.0, r)) + exp(-r * r * 14.0) * 0.8;
            g *= 1.0 - smoothstep(0.22, 0.30, length(q));
            light += g * 0.62 * mix(vec3(0.55, 0.68, 1.0), vec3(1.0, 0.74, 0.55), rnd.z) * (1.0 - hide) * smoothstep(0.05, 0.2, d.y);
        }

        // stars of our own in front
        vec2 s1 = stars(d, 210.0, 0.17, 0.0);
        vec2 s2 = stars(d.zxy, 110.0, 0.14, 0.35);
        vec2 s3 = stars(d, 42.0, 0.09, 0.35);
        vec3 star = s1.x * vec3(0.80, 0.86, 1.0) * 0.50 * (1.0 - 0.6 * hide);
        star += s2.x * mix(vec3(0.72, 0.84, 1.0), vec3(1.0, 0.85, 0.68), step(0.6, s2.y)) * 0.85;
        star += s3.x * s3.x * mix(vec3(0.70, 0.84, 1.0), vec3(1.0, 0.82, 0.62), step(0.6, s3.y)) * 1.4;
        // supernovae: now and then a star swells up and sends out a ring
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float clock = t / 13.0 + k * 0.27;
            float s = fract(clock);
            float lap = mod(floor(clock), 900.0);
            float az = (k + 0.2 + 0.6 * hash2(vec2(lap, k))) * TAU * 0.25;
            float el = 0.35 + 0.65 * hash2(vec2(lap, k + 5.0));
            vec3 m3 = vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az));
            float r = length(d - m3);
            if (r > 0.12) continue;
            float on = smoothstep(0.0, 0.07, s) * exp(-s * 4.5) * smoothstep(1.0, 0.8, s);
            float z = (r - 0.008 - 0.050 * sqrt(s)) / 0.0045;
            star += on * (vec3(1.0, 0.96, 0.90) * exp(-r * r * 70000.0) * 1.6 + vec3(0.65, 0.78, 1.0) * (exp(-r * 110.0) * 0.6 + exp(-z * z) * 0.28));
        }
        light += star * smoothstep(0.0, 0.16, d.y);
        light *= smoothstep(-0.02, 0.24, d.y);
        light = light / (1.0 + 0.42 * max(max(light.r, light.g), light.b));
        col += light * 1.22 * power;
    }
    finish(col, d);
}
