#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Nebula: you stand inside a star nursery. Huge pillars of dark dust rise from a bank of cloud, their edges burn where young stars shine on
// them, behind them glows coloured gas in folds. Other pillars stand on the other sides.

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 sheet(vec3 d, vec3 c, float az) {
    vec3 e = vec3(-sin(az), 0.0, cos(az));
    return vec2(dot(d, e), dot(d, cross(e, c))) / max(dot(d, c), 0.12);
}

float meltMax(float a, float b, float k) {
    float h = sat(0.5 + 0.5 * (a - b) / k);
    return mix(b, a, h) + k * h * (1.0 - h);
}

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

// one pillar: foot = x at the bottom, lean = sideways per height, top = height of its tip, wide = half width. It is torn into fingers.
float pillar(vec2 q, float foot, float lean, float top, float wide, float seed) {
    float y = q.y;
    float k = (top - y) / 0.80;
    if (k < -0.80 || abs(q.x - foot) > 0.62) return -0.3;
    float x = q.x - foot - lean * (y + 0.2);
    x += (noise2(vec2(y * 4.0 + seed, seed * 3.0)) - 0.5) * 0.12 + (noise2(vec2(y * 11.0 + seed, x * 6.0 + seed)) - 0.5) * 0.050;
    float comb = noise2(vec2(x * 17.0 + seed * 7.0, y * 1.6 + seed)) - 0.5;
    float comb2 = noise2(vec2(x * 41.0 + seed * 3.0, y * 4.0 + seed)) - 0.5;
    k += comb * 0.42 + comb2 * 0.12;
    float kk = max(k, 0.0);
    float w = wide * (0.30 + 0.95 * kk + 1.0 * kk * kk) * smoothstep(-0.06, 0.26, k);
    w *= 0.75 + 0.5 * noise2(vec2(y * 9.0 + x * 5.0, seed + 5.0));
    w += (noise2(q * 17.0 + seed) - 0.5) * 0.055 * smoothstep(0.0, 0.3, k);
    return min(w - x * x / max(w, 0.03), k * 0.45);
}

float group(vec3 d, float az, float f, vec4 one, vec4 two, vec4 three, float seed) {
    vec3 m = aim(az, 0.42);
    float c = dot(d, m);
    if (c < 0.60) return f;
    vec2 q = sheet(d, m, az);
    float rim = 0.25 * smoothstep(0.72, 0.60, c);
    float p = pillar(q, one.x, one.y, one.z, one.w, seed);
    p = max(p, pillar(q, two.x, two.y, two.z, two.w, seed + 7.0));
    p = max(p, pillar(q, three.x, three.y, three.z, three.w, seed + 13.0));
    return meltMax(f, p - rim, 0.045);
}

// how deep inside the dust (above 0 = inside)
float dust(vec3 d) {
    vec3 p = d * 3.4;
    float big = noise3(p * 0.9 + 3.0);
    float teeth = noise3(vec3(d.x * 11.0, d.y * 3.0, d.z * 11.0) + 9.0);
    float f = 0.01 + 0.25 * big * big + 0.085 * teeth * teeth - d.y;
    f = group(d, 0.60, f, vec4(-0.30, 0.50, 0.40, 0.270), vec4(0.25, 0.42, 0.13, 0.200), vec4(-0.52, 0.30, 0.10, 0.130), 1.0);
    f = group(d, 2.60, f, vec4(0.20, -0.16, 0.40, 0.210), vec4(-0.14, -0.10, 0.14, 0.110), vec4(-0.48, -0.06, 0.02, 0.090), 23.0);
    f = group(d, 4.65, f, vec4(-0.25, 0.22, 0.20, 0.110), vec4(0.10, 0.16, 0.44, 0.210), vec4(0.46, 0.10, 0.05, 0.095), 41.0);
    return f;
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.5;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.050, 0.022, 0.120), vec3(0.016, 0.010, 0.050));
    if (d.y > -0.06 && power > 0.0) {
        // three young star clusters light it
        vec3 sunA = aim(0.80, 0.98);
        vec3 sunB = aim(3.05, 0.85);
        vec3 sunC = aim(5.00, 0.95);
        float a = dot(d, sunA);
        float b = dot(d, sunB);
        float c = dot(d, sunC);
        float na = exp((a - 1.0) * 4.6);
        float nb = exp((b - 1.0) * 5.0);
        float nc = exp((c - 1.0) * 5.0);
        vec3 sun = normalize(sunA * na * na + sunB * nb * nb + sunC * nc * nc);

        // glowing gas: folds inside folds
        vec3 p = d * 2.1;
        vec3 flow = vec3(t * 0.010, -t * 0.006, t * 0.008);
        vec3 w = vec3(noise3(p * 1.3 + flow), noise3(p * 1.3 + 20.0 - flow), noise3(p * 1.3 + 50.0)) - 0.5;
        vec3 q = p + w * 1.7;
        float n1 = fbm(q * 1.5 + flow, 4);
        float r1 = 1.0 - abs(noise3(q * 2.6 + n1 * 1.6 + 5.0) * 2.0 - 1.0);
        float r2 = 1.0 - abs(noise3(q * 5.8 + n1 * 2.4 - flow * 2.0) * 2.0 - 1.0);
        float fold = r1 * r1 * r1 * 0.62 + r2 * r2 * r2 * 0.38;
        float gas = smoothstep(0.28, 0.80, n1);
        float light = na + nb * 0.85 + nc * 0.85;
        vec3 teal = vec3(0.16, 0.56, 0.78);
        vec3 violet = mix(Primary.rgb, vec3(0.55, 0.20, 0.90), 0.45);
        vec3 rose = vec3(0.94, 0.30, 0.50);
        float pick = noise3(d * 1.9 + 33.0);
        vec3 hue = mix(violet, rose, smoothstep(0.42, 0.68, pick + (n1 - 0.5) * 0.5));
        hue = mix(hue, teal, smoothstep(0.45, 1.05, light) * 0.75);
        float shine = 0.92 + 0.16 * sin(t * 0.35 + n1 * 9.0);
        vec3 glow = hue * (gas * 0.30 + fold * gas * 0.72) * (0.62 + 1.0 * light) * shine * 1.15;
        glow += vec3(0.75, 0.92, 1.0) * (na * na * 0.16 + nb * nb * 0.12 + nc * nc * 0.12) * (0.5 + gas);
        // dark veils in the gas
        float veil = smoothstep(0.52, 0.74, fbm(q * 2.1 + 70.0, 3));
        glow *= 1.0 - 0.80 * veil;
        // fine grain so it is gas, not silk
        glow *= 0.70 + 0.60 * fbm(q * 9.0 + 12.0, 3);
        glow += vec3(0.50, 0.16, 0.24) * veil * (1.0 - veil) * 1.1 * light;

        // the dust in front is a soft body: long folds run up the pillars, light from the young stars wraps around them
        vec3 sway = w * vec3(2.6, 1.8, 2.6);
        vec3 fold1 = vec3(d.x * 8.2, d.y * 4.6 - t * 0.005, d.z * 8.2) + sway;
        vec3 toward = normalize(sun - d * dot(sun, d) + vec3(0.0, 0.001, 0.0));
        vec3 d2 = normalize(d + toward * 0.045);
        float g1 = billow(fold1, 4);
        float g2 = billow(vec3(d2.x * 8.2, d2.y * 4.6 - t * 0.005, d2.z * 8.2) + sway, 3);
        float torn = g1 - 0.36;
        float f1 = dust(d) + torn * 0.26;
        float f2 = dust(d2) + torn * 0.26;
        float depth = max(f1, 0.0);
        float thick = 1.0 - exp(-max(f1 + 0.026, 0.0) * 26.0);
        float inside = thick * smoothstep(-0.026, 0.022, f1);
        float slope = clamp((f1 - f2) / 0.045, -2.0, 2.0);
        float round2 = slope * 0.34 * exp(-depth * 12.0);
        float lit = sat(0.42 + round2 + (g1 - g2) * 1.35 * (0.50 + 0.50 * exp(-depth * 8.0)) - 0.10 * smoothstep(0.05, 0.30, depth));
        float strong = 0.50 + 0.70 * sat(light * 1.3);
        float edge = exp(-depth * 26.0) * sat(0.25 + slope * 0.75);
        vec3 body = mix(vec3(0.060, 0.022, 0.058), vec3(0.350, 0.115, 0.150), smoothstep(0.05, 0.55, lit));
        body = mix(body, vec3(0.930, 0.470, 0.340), smoothstep(0.42, 1.0, lit) * 0.85);
        body *= strong * (0.82 + 0.45 * g1);
        body += vec3(1.0, 0.70, 0.50) * edge * strong * 0.62;
        // gas boils off the lit edges in threads
        float off = exp(-max(-f1, 0.0) * 17.0) * (1.0 - inside) * sat(0.35 + slope * 0.6);
        glow += vec3(0.46, 0.76, 1.0) * off * (0.16 + 1.1 * smoothstep(0.30, 0.62, g1)) * 0.50 * strong;
        float haze = exp(-max(d.y, 0.0) * 5.0);
        body = mix(body, violet * 0.30, haze * 0.50);

        // stars shine through the gas, not through the dust
        float clear = smoothstep(0.02, 0.2, d.y) * (1.0 - inside);
        vec2 s1 = stars(d, 190.0, 0.14, 0.0);
        vec2 s2 = stars(d.zxy, 95.0, 0.12, 0.35);
        vec3 star = s1.x * vec3(0.85, 0.90, 1.0) * 0.5 + s2.x * mix(vec3(0.75, 0.87, 1.0), vec3(1.0, 0.82, 0.75), step(0.6, s2.y)) * 0.95;
        // young bright stars with a soft cross, crowded near the clusters; they swell and fade slowly
        vec3 g = d * 12.0;
        vec3 cell = floor(g);
        vec3 rnd = hash33(cell + 4.0);
        if (rnd.x < 0.10 + 0.55 * sat(na * na * na + nb * nb * nb + nc * nc * nc)) {
            vec3 m = normalize(cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.4);
            vec3 e = normalize(vec3(-m.z, 0.0, m.x) + vec3(0.0001, 0.0, 0.0));
            vec2 z = abs(vec2(dot(d, e), dot(d, cross(m, e)))) * 12.0;
            float wave = 0.75 + 0.25 * sin(t * (0.4 + 0.5 * rnd.z) + rnd.y * 40.0);
            float r = length(z);
            float shape = exp(-r * r * 900.0) * 1.7 + exp(-r * 15.0) * 0.42;
            shape += (exp(-z.x * 110.0 - z.y * 12.0) + exp(-z.y * 110.0 - z.x * 12.0)) * 0.7 * wave;
            star += shape * (1.0 - smoothstep(0.22, 0.34, r)) * (0.35 + 0.8 * rnd.y) * wave * mix(vec3(0.66, 0.86, 1.0), vec3(1.0, 0.78, 0.72), step(0.72, rnd.z));
        }
        vec3 sky = glow * smoothstep(-0.02, 0.15, d.y) + star * clear;
        sky = sky / (1.0 + 0.45 * max(max(sky.r, sky.g), sky.b)) * 1.25;
        vec3 all = mix(col + sky, body, inside);
        all = mix(all, Horizon.rgb, 0.80 * exp(-max(d.y, 0.0) * 14.0));
        col = mix(col, all, power);
    }
    finish(col, d);
}
