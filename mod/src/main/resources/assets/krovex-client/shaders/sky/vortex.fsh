#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Even cells over the whole sky (a cube with bent faces), so every star is round and never cut. xy = place on the face -1..1, z = face
vec3 cube(vec3 d) {
    vec3 a = abs(d);
    vec3 q;
    if (a.x >= a.y && a.x >= a.z) q = vec3(d.y / a.x, d.z / a.x, d.x > 0.0 ? 0.0 : 1.0);
    else if (a.y >= a.z) q = vec3(d.x / a.y, d.z / a.y, d.y > 0.0 ? 2.0 : 3.0);
    else q = vec3(d.x / a.z, d.y / a.z, d.z > 0.0 ? 4.0 : 5.0);
    q.xy = atan(q.xy) * 1.2732395;
    return q;
}

vec3 uncube(vec3 q) {
    vec2 u = tan(q.xy * 0.7853982);
    float s = mod(q.z, 2.0) < 0.5 ? 1.0 : -1.0;
    return normalize(q.z < 1.5 ? vec3(s, u.x, u.y) : q.z < 3.5 ? vec3(u.x, s, u.y) : vec3(u.x, u.y, s));
}

vec3 starTint(float k) {
    vec3 c = mix(vec3(0.62, 0.77, 1.0), vec3(1.0, 0.98, 0.95), smoothstep(0.05, 0.50, k));
    return mix(c, vec3(1.0, 0.70, 0.44), smoothstep(0.62, 1.0, k));
}

// n = cells along a face, amount = share of cells with a star, size = radius in radians, steep = how few of them are bright
vec3 starDust(vec3 d, vec3 q, float n, float amount, float size, float steep, float twinkle) {
    vec2 cell = floor((q.xy * 0.5 + 0.5) * n);
    vec3 rnd = hash33(vec3(cell + 3.0, q.z * 31.0 + n));
    if (rnd.x > amount) return vec3(0.0);
    vec2 mid = (cell + 0.32 + 0.36 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / n * 2.0 - 1.0;
    float off = length(d - uncube(vec3(mid, q.z)));
    float s = size * (0.80 + 0.55 * rnd.y * rnd.y);
    float shine = exp(-off * off / (s * s)) * (0.10 + 0.90 * pow(rnd.y, steep));
    shine *= 1.0 - twinkle * (0.5 + 0.5 * sin(Clock.x * (1.2 + 2.6 * rnd.z) + rnd.y * 40.0));
    return starTint(rnd.z) * shine;
}

// a few bright stars with a small soft glow
vec3 starBright(vec3 d, vec3 q, float n, float amount) {
    vec2 cell = floor((q.xy * 0.5 + 0.5) * n);
    vec3 rnd = hash33(vec3(cell + 11.0, q.z * 37.0 + n));
    if (rnd.x > amount) return vec3(0.0);
    vec2 mid = (cell + 0.36 + 0.28 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / n * 2.0 - 1.0;
    float off = length(d - uncube(vec3(mid, q.z)));
    float big = 0.25 + 0.75 * rnd.y * rnd.y;
    float wave = 0.88 + 0.12 * sin(Clock.x * (1.0 + 1.6 * rnd.z) + rnd.y * 50.0);
    float far = off * n;
    float shine = exp(-off * off * 330000.0 / (0.6 + big)) * 1.5 * (0.45 + 0.55 * big);
    float halo = (exp(-off * 360.0) * 0.42 + exp(-off * 110.0) * 0.085) * big * smoothstep(0.42, 0.10, far);
    return (vec3(shine) * mix(vec3(1.0), starTint(rnd.z), 0.35) + starTint(rnd.z) * halo) * wave;
}

// Vortex: a huge slow funnel of violet and blue gas hangs in one part of the sky. Its bands wind down into a deep glowing throat;
// the light down there falls on the inner walls. The rest of the sky is a quiet starry night.

const vec3 EYE = vec3(0.6120, 0.5600, 0.5584);

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.8;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.018, 0.020, 0.074), vec3(0.006, 0.006, 0.026));

    if (d.y > -0.10 && power > 0.0) {
        vec3 right = normalize(vec3(-EYE.z, 0.0, EYE.x));
        vec3 upper = cross(right, EYE);
        float c = dot(d, EYE);
        vec3 light = vec3(0.0);
        float hide = 0.0;

        // the quiet sky around: a few thin veils
        vec3 q = d * 2.0 + 0.30 * sin(d.yzx * 4.0 + vec3(1.0, 4.0, 2.0)) + vec3(31.0, t * 0.005, 0.0);
        float neb = fbm(q, 4);
        float neb2 = fbm(q * 2.8 + 50.0, 3);
        light += mix(vec3(0.05, 0.12, 0.40), vec3(0.22, 0.06, 0.40), smoothstep(0.40, 0.62, noise3(d * 1.9 + 5.0))) * smoothstep(0.38, 0.80, neb) * (0.25 + 0.9 * neb2) * 0.55;

        if (c > 0.35) {
            // plane that faces us, leaned back so the round funnel looks like an oval
            vec2 p = vec2(dot(d, right), dot(d, upper)) / c;
            p = mat2(0.940, -0.342, 0.342, 0.940) * p;
            vec2 e = vec2(p.x, p.y * 1.75);
            // the throat lies deeper: walls are pushed away, so the middle slides down as seen from here
            float r0 = length(e);
            for (int i = 0; i < 4; i++) {
                float depth = 0.130 / (0.27 + r0) - 0.10;
                r0 = length(vec2(e.x, e.y + depth * 0.42));
            }
            float sink = 0.130 / (0.27 + r0) - 0.10;
            e.y += sink * 0.42;
            float r = max(length(e), 0.0006);
            vec2 dir = e / r;
            float lr = log(r + 0.045);
            // the whole pattern turns as one piece and slides slowly down the walls: it never winds up
            float turn = -lr * 1.55 - t * 0.050;
            float cs = cos(turn);
            float sn = sin(turn);
            vec2 w = vec2(dir.x * cs - dir.y * sn, dir.x * sn + dir.y * cs);
            float slide = lr * 1.15 + t * 0.030;
            vec3 g = vec3(w * 0.95, slide);
            float n1 = fbm(g * 1.55 + 5.0, 5);
            vec3 g2 = vec3(w * 2.3, slide * 3.4) + (n1 - 0.5) * 0.8;
            float n2 = fbm(g2 + 20.0, 4);
            // same gas a little nearer to the light: tells which side of a fold is lit
            float n1b = fbm(vec3(w * 0.95, slide - 0.16) * 1.55 + 5.0, 3);
            float lit = sat((n1 - n1b) * 3.2 + 0.50);
            float arms = 0.5 + 0.5 * w.x;
            float calm = smoothstep(0.0, 0.16, r);
            n2 = mix(0.55, n2, calm);
            float dens = n1 * 0.78 + n2 * 0.34 + (arms - 0.5) * 0.17;

            float reach = smoothstep(1.02, 0.30, r + (n1 - 0.5) * 0.55 + (0.5 - arms) * 0.14);
            float gas = smoothstep(0.34, 0.80, dens) * reach;
            float deepGlow = exp(-r * 6.5);
            float wall = exp(-r * 2.6);
            vec3 inner = mix(Primary.rgb, vec3(1.0), 0.45);
            vec3 mid = mix(Primary.rgb, vec3(0.16, 0.34, 1.0), 0.55);
            vec3 outer = mix(Secondary.rgb, vec3(0.34, 0.12, 0.88), 0.62);
            vec3 body = mix(outer, mid, smoothstep(0.62, 0.16, r + (n2 - 0.5) * 0.30));
            body = mix(body, inner, smoothstep(0.30, 0.02, r));
            vec3 rose = mix(Secondary.rgb, vec3(1.0, 0.45, 0.75), 0.55);
            vec3 tone = body * (0.10 + 0.55 * lit * lit + 1.25 * wall * lit + 0.35 * wall);
            tone += rose * smoothstep(0.60, 0.86, dens) * lit * smoothstep(0.10, 0.42, r) * 0.40;
            tone *= 0.45 + 0.95 * smoothstep(0.25, 0.75, n2);
            light = mix(light, tone * 1.35, sat(gas * 1.25));
            hide = sat(gas * 1.2);
            // the light in the throat, breathing slowly
            float breath = 0.94 + 0.06 * sin(t * 0.45);
            light += breath * (inner * exp(-r * 17.0) * 1.5 + vec3(1.0, 0.98, 0.96) * exp(-r * r * 420.0) * 2.4 + mid * deepGlow * 0.40 + outer * wall * 0.10) * smoothstep(0.35, 0.60, c);
        }

        vec3 cq = cube(d);
        vec3 star = starDust(d, cq, 215.0, 0.26, 0.00110, 5.0, 0.0) * 0.8;
        star += starDust(d, cq, 86.0, 0.23, 0.00145, 5.5, 0.35) * 1.25;
        star += starBright(d, cq, 14.0, 0.18);
        light += star * smoothstep(0.0, 0.2, d.y) * (1.0 - 0.92 * hide);
        light = 1.0 - exp(-light * 1.4);
        col += light * power * (1.0 - col);
        col = mix(col, Horizon.rgb, 0.80 * exp(-max(d.y, 0.0) * 12.0));
    }
    finish(col, d);
}
