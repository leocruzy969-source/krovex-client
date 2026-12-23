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

// Comet: the great comet of a lifetime. A small bright head low over the horizon, a broad soft dust tail that bends across the sky,
// a thin straight blue gas tail beside it, a deep field of stars and a calm line of thin clouds far below.

const float AZ = 1.02;
const float EL = 0.31;

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 sheet(vec3 d, vec3 c, float az) {
    vec3 e = vec3(-sin(az), 0.0, cos(az));
    return vec2(dot(d, e), dot(d, cross(e, c))) / max(dot(d, c), 0.05);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.3;
    vec3 col = gradient(d.y * 1.15, Horizon.rgb, vec3(0.022, 0.048, 0.132), vec3(0.007, 0.012, 0.042));
    if (d.y > -0.07 && power > 0.0) {
        vec3 light = vec3(0.0);
        float clear = smoothstep(0.0, 0.18, d.y);
        // last light over the horizon and slow airglow above it
        float low = max(d.y, 0.0);
        float air = noise3(vec3(d.x * 1.8, d.y * 4.0, d.z * 1.8) + vec3(t * 0.012, 0.0, -t * 0.008)) * 0.65 + noise3(vec3(d.x * 4.6, d.y * 11.0, d.z * 4.6) - vec3(t * 0.016, 0.0, 0.0)) * 0.35;
        light += vec3(0.050, 0.150, 0.230) * exp(-low * 5.0) * (0.55 + 0.55 * air);
        light += vec3(0.30, 0.17, 0.13) * exp(-low * 11.0) * 0.22 * smoothstep(-0.2, 0.9, dot(normalize(d.xz + vec2(0.0001)), vec2(cos(AZ), sin(AZ))));

        // a faint river of stars overhead
        vec3 w = d * 2.8 + 0.35 * sin(d.yzx * 4.0 + vec3(1.0, 4.0, 2.0)) + 8.0;
        float off = dot(d, vec3(0.5400, 0.5100, 0.6700));
        float river = exp(-off * off * 13.0);
        float n = fbm(w, 5);
        float n2 = noise3(w * 2.7 + 30.0);
        light += mix(vec3(0.070, 0.100, 0.230), vec3(0.230, 0.150, 0.200), n2) * smoothstep(0.30, 0.78, n) * (0.06 + 0.95 * river) * clear * 0.85;

        vec3 cq = cube(d);
        vec3 star = starDust(d, cq, 230.0, 0.22 + 0.45 * river * n, 0.00108, 4.0, 0.0) * 0.75;
        star += starDust(d, cq, 88.0, 0.25, 0.00145, 5.0, 0.35) * 1.25;
        star += starBright(d, cq, 15.0, 0.20) * 1.05;
        light += star * clear;

        vec3 head = aim(AZ, EL);
        float c = dot(d, head);
        vec3 gas = mix(Primary.rgb, vec3(0.20, 0.46, 1.0), 0.62);
        if (c > 0.12) {
            vec2 q = sheet(d, head, AZ);
            float r = length(q);
            // s = along the straight tail away from the sun, x = to the left of it
            vec2 u = vec2(-0.620, 0.7846);
            float s = dot(q, u);
            float x = -dot(q, vec2(u.y, -u.x));
            float sh = s + 0.012;
            float end = smoothstep(1.75, 0.55, r) * smoothstep(0.12, 0.35, c);
            if (sh > 0.0) {
                // dust: the bright front edge starts beside the gas tail and bends away; behind it the dust thins out softly
                float front = 0.36 * pow(sh, 1.60) - 0.014 * sqrt(sh);
                float wide = 0.034 * sqrt(sh) + 0.30 * sh;
                float y = (x - front) / wide;
                if (y > -0.8 && y < 4.5) {
                    float edge = smoothstep(-0.55 + 0.15 * sat(sh * 3.0), 0.20, y);
                    float body = edge * exp(-max(y, 0.0) * 1.15) * smoothstep(4.4, 1.2, y);
                    float fall = (exp(-sh * 1.7) * 0.85 + 0.15 * exp(-sh * 0.6)) * smoothstep(0.0, 0.030, sh);
                    // very soft streamers, wider with distance
                    float k = y / (1.0 + 0.55 * sh) + sh * 0.35;
                    float lane = noise2(vec2(k * 2.6 + 4.0, sh * 0.8 - t * 0.018)) * 0.60 + noise2(vec2(k * 6.5 + 19.0, sh * 1.3 - t * 0.030)) * 0.30 + noise2(vec2(k * 15.0 + 43.0, sh * 2.0 - t * 0.040)) * 0.10;
                    float lines = mix(1.0, 0.45 + 1.10 * smoothstep(0.20, 0.82, lane), smoothstep(0.05, 0.45, sh) * 0.85);
                    float cloud = 0.70 + 0.60 * noise3(vec3(q * 5.0 - u * t * 0.020, 4.0));
                    vec3 hue = mix(Secondary.rgb * vec3(1.0, 0.95, 0.90), vec3(1.0, 0.73, 0.56), sat(y * 0.40 + sh * 0.35));
                    hue = mix(hue, vec3(1.0, 0.98, 0.94), exp(-sh * 7.0) * 0.75);
                    light += hue * body * fall * lines * cloud * 1.75 * end;
                }
                // gas tail: straight and thin, a few fine rays that open like a fan; bright knots run outward along it
                float width = 0.0045 + 0.030 * sh;
                float z = (x + 0.0015 + 0.055 * sh) / width;
                if (abs(z) < 3.2) {
                    float ray = exp(-z * z * 1.1) * 0.42;
                    float fine = noise2(vec2(z * 1.9 + 7.0, sh * 1.2 - t * 0.05)) * 0.6 + noise2(vec2(z * 4.6 + 31.0, sh * 2.0 - t * 0.08)) * 0.4;
                    ray += exp(-z * z * 0.7) * smoothstep(0.38, 0.80, fine) * 1.05;
                    float knots = 0.60 + 0.85 * smoothstep(0.35, 0.85, noise2(vec2(sh * 6.5 - t * 0.17, 3.0 + z * 0.35)));
                    light += gas * ray * knots * (exp(-sh * 1.25) * 0.95 + 0.10) * 1.25 * end * smoothstep(0.0, 0.05, sh);
                }
            }
            // head: a small white core in a soft blue green coma that is blown back a little
            float rr = length(vec2(x, s * (0.82 + 0.28 * smoothstep(0.02, -0.02, s))));
            vec3 coma = mix(Primary.rgb, vec3(0.42, 1.0, 0.86), 0.35);
            float breath = 0.95 + 0.05 * sin(t * 1.0);
            light += coma * (exp(-rr * 52.0) * 1.35 + exp(-rr * 17.0) * 0.30 + exp(-rr * 5.0) * 0.060) * breath * smoothstep(0.12, 0.35, c);
            light += vec3(1.0, 0.99, 0.96) * (exp(-r * r * 12000.0) * 2.8 + exp(-rr * 105.0) * 1.7);
        }

        // now and then a shooting star on another side
        {
            float clock = t / 9.0;
            float life = fract(clock) * 9.0 / 1.3;
            if (life < 1.0) {
                float lap = mod(floor(clock), 1000.0);
                float az = AZ + 1.1 + 4.0 * hash2(vec2(lap, 3.0));
                vec3 from = aim(az, 0.55 + 0.45 * hash2(vec2(lap, 9.0)));
                vec3 way = normalize(vec3(-sin(az), 0.0, cos(az)) * (hash2(vec2(lap, 5.0)) < 0.5 ? -1.0 : 1.0) - vec3(0.0, 0.5, 0.0));
                way = normalize(way - from * dot(way, from));
                float at = 0.42 * life;
                vec3 m = from * cos(at) + way * sin(at);
                if (dot(d, m) > 0.90) {
                    vec3 ahead = way * cos(at) - from * sin(at);
                    float along = -dot(d, ahead);
                    float v = sat(along / min(0.22, at + 0.01));
                    float y = dot(d, cross(m, ahead)) / (0.0020 * (1.0 - 0.7 * v));
                    light += vec3(0.80, 0.90, 1.0) * exp(-y * y) * step(0.0, along) * (1.0 - v) * (1.0 - v) * smoothstep(0.0, 0.15, life) * (1.0 - smoothstep(0.55, 1.0, life));
                }
            }
        }

        // thin clouds, very far away: long calm sheets, lit by the comet and the last light
        if (d.y < 0.30) {
            vec2 f = d.xz / (low + 0.085) * 0.50;
            f += vec2(t * 0.010, t * 0.004);
            vec2 bend = vec2(noise2(f * 0.45 + 10.0), noise2(f * 0.45 + 50.0)) - 0.5;
            vec2 g = f + bend * 0.9;
            float s1 = noise2(g * vec2(0.9, 0.9)) * 0.50 + noise2(g * 2.1 + 17.0) * 0.27 + noise2(g * 4.7 + 37.0) * 0.15 + noise2(g * 10.0 + 71.0) * 0.08;
            float body = smoothstep(0.42, 0.72, s1);
            float hold = smoothstep(0.0, 0.05, d.y) * smoothstep(0.30, 0.10, d.y);
            float toward = sat(c);
            vec3 lit = mix(vec3(0.070, 0.135, 0.260), vec3(0.34, 0.50, 0.66), body * 0.75) * (0.55 + 0.85 * toward * toward * toward);
            float cover = body * hold;
            light = mix(light, lit, cover * 0.72);
        }
        light = 1.0 - exp(-light * 1.4);
        col += light * power * (1.0 - col);
        col = mix(col, Horizon.rgb, 0.85 * exp(-low * 20.0));
    }
    finish(col, d);
}
