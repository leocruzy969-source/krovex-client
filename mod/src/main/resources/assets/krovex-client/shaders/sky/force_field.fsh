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

// Force Field: you stand under a dome of glass plates. Bolts come in from space and burst on it, and a wave of light runs outward from the
// plate that was struck, plate by plate. The plates are a grid on the faces of an icosahedron, so there is no seam and no pole.

const vec3 PLANET = vec3(0.3070, 0.6561, 0.6894);
const float ROUND = 0.052;

// the bolts: seconds between two hits, start, and two numbers that choose the direction. The first two always hit in front
const vec4 BOLT[5] = vec4[5](
    vec4(7.6, 0.61184, 0.6681, 0.0990), vec4(9.2, 0.91304, 0.2903, 0.9474), vec4(6.7, 0.35, 0.6274, 0.1475), vec4(8.1, 0.1479, 0.47, 0.80), vec4(7.1, 0.83, 0.79, 0.15)
);

// the middle of the plate, how far away its nearest edge is and how far its nearest corner, in radians
vec3 gMid;
float gEdge;
float gCorner;

void plates(vec3 d) {
    // the three corners of the face that d goes through: found for one eighth of the ball, then mirrored
    vec3 a = vec3(0.0, 0.5257311, 0.8506508);
    vec3 b = a.yzx;
    vec3 c = a.zxy;
    vec3 q = abs(d);
    if (dot(q, vec3(0.2763932, 0.7236068, -0.4472136)) < 0.0) b = a * vec3(1.0, -1.0, 1.0);
    else if (dot(q, vec3(0.7236068, -0.4472136, 0.2763932)) < 0.0) c = b * vec3(-1.0, 1.0, 1.0);
    else if (dot(q, vec3(-0.4472136, 0.2763932, 0.7236068)) < 0.0) a = c * vec3(1.0, 1.0, -1.0);
    vec3 s = step(0.0, d) * 2.0 - 1.0;
    a *= s;
    b *= s;
    c *= s;
    // the place on the face, 10 steps along each side; the nearest grid point is the middle of the plate
    vec3 p = vec3(dot(d, cross(b, c)), dot(d, cross(c, a)), dot(d, cross(a, b)));
    p *= 10.0 / (p.x + p.y + p.z);
    vec3 r = floor(p + 0.5);
    vec3 e = abs(p - r);
    if (e.x > e.y && e.x > e.z) r.x = 10.0 - r.y - r.z;
    else if (e.y > e.z) r.y = 10.0 - r.x - r.z;
    else r.z = 10.0 - r.x - r.y;
    gMid = normalize(a * r.x + b * r.y + c * r.z);
    // one step in radians, it is a little shorter near the corners of the face
    float near = dot(d, a + b + c) * 0.4194694;
    float size = 0.13232 * near * sqrt(near);
    e = p - r;
    gEdge = 0.5 * size * (1.0 - max(abs(e.x - e.y), max(abs(e.y - e.z), abs(e.z - e.x))));
    e = fract(p);
    e -= clamp(floor(e.x + e.y + e.z + 0.5), 1.0, 2.0) / 3.0;
    gCorner = size * sqrt(0.5 * dot(e, e));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.7;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.031, 0.110, 0.220), vec3(0.012, 0.031, 0.094));

    if (d.y > -0.08 && power > 0.0) {
        float high = max(d.y, 0.0);

        // the light in this plate: now and then one glimmers by itself, a faint band climbs up the dome
        plates(d);
        vec3 mid = gMid;
        float edge = gEdge;
        float corner = gCorner;
        vec3 id = floor(mid * 400.0 + 0.5) + 500.0;
        vec3 own = hash33(id);
        float beat = t / (5.0 + 4.0 * own.x) + own.y;
        float swell = sin(fract(beat) * 3.1415927);
        float idle = hash3(id + mod(floor(beat), 97.0) * vec3(3.0, 5.0, 7.0)) < 0.10 ? swell * swell * 0.20 : 0.0;
        float climb = fract(t / 17.0) * 1.2 - 0.1;
        float scan = mid.y - climb;
        vec3 plate = mix(Primary.rgb, Secondary.rgb, step(0.65, own.z)) * idle;
        plate += Primary.rgb * (0.16 * exp(-scan * scan * 500.0) * (1.0 - smoothstep(0.60, 0.90, climb)));
        // light that does not keep to the plates, and how far this plate bends the view
        vec3 light = vec3(0.0);
        vec3 bend = (own - 0.5) * 0.007;

        for (int i = 0; i < 5; i++) {
            vec4 k = BOLT[i];
            beat = t / k.x + k.y;
            // seconds since the hit; below 0 the bolt is still on its way
            float u = fract(beat) * k.x - 1.0;
            if (u > 2.6) continue;
            vec2 rnd = fract(mod(floor(beat), 97.0) * vec2(0.618034, 0.754878) + k.zw);
            vec2 a = i < 2 ? vec2(-0.0873, 0.2618) + vec2(1.5708, 0.5760) * rnd : vec2(1.4835, 0.2400) + vec2(4.7124, 0.9000) * rnd;
            vec3 hit = vec3(cos(a.y) * cos(a.x), sin(a.y), cos(a.y) * sin(a.x));
            if (dot(d, hit) < 0.30) continue;
            // it always strikes the middle of a plate, so the wave runs outward in even rings of plates
            plates(hit);
            hit = gMid;
            vec3 right = normalize(vec3(-hit.z, 0.0, hit.x));
            vec3 up = cross(right, hit);
            if (u < 0.2) {
                // far away and faint at first, then faster and brighter; after the hit its tail of light runs in
                float p = min(u + 1.0, 1.0);
                float from = 0.55 + 2.05 * fract(rnd.x * 2.0 + rnd.y * 3.0);
                vec3 way = right * cos(from) + up * sin(from);
                float left = 0.70 * (1.0 - p * p);
                float back = atan(dot(d, way), dot(d, hit)) - left;
                float side = dot(d, cross(hit, way));
                float tail = back > 0.0 ? exp(-back * 22.0) : exp(-back * back * 110000.0);
                float wide = 0.0020 + 0.0012 * p;
                float glow = exp(-abs(side) * 75.0) * tail * 0.30 + exp(-length(vec2(back, side)) * 40.0) * 0.45;
                p *= smoothstep(0.0, 0.30, p) * exp(-31.0 * max(u, 0.0));
                light += (mix(Secondary.rgb, vec3(1.0), 0.70) * (1.7 * exp(-side * side / (wide * wide)) * tail) + Secondary.rgb * (1.1 * glow)) * (0.25 + 0.75 * p) * p;
                // its light falls on the plates it passes
                plate += Secondary.rgb * (0.36 * p * exp(-length(mid - hit * cos(left) - way * sin(left)) * 9.0));
            }
            if (u > 0.0) {
                float r = length(d - hit);
                float reach = length(mid - hit);
                float gone = 1.0 - smoothstep(1.9, 2.6, u);
                float fade = exp(-u * 0.7) * gone * (0.60 + 0.40 * Clock.z);
                float front = 0.42 * u;
                // plate after plate lights up and is pushed as the wave arrives, white first, then it dies away in violet
                float since = front - reach;
                float pulse = fade * smoothstep(-0.015, 0.120 - 0.075 * Clock.z, since) * exp(-max(since, 0.0) * 6.5);
                vec3 c = mix(mix(Primary.rgb, vec3(1.0), 0.45), Secondary.rgb, smoothstep(0.02, 0.26, since));
                plate += c * (pulse * (1.10 + 0.70 * own.y));
                bend += (mid - hit) * (0.020 * pulse / max(reach, 0.08));
                // the plate that was struck stays hot for a while; without flashes it lights up slowly
                float hot = exp(-u * 1.2) * gone * (0.45 + 0.55 * Clock.z) * smoothstep(0.0, 0.42 - 0.38 * Clock.z, u);
                plate += mix(Secondary.rgb, vec3(1.0), 0.50) * (0.85 * hot * (1.0 - smoothstep(0.050, 0.085, reach)));
                // one thin smooth ring, and the small star of the burst
                float ring = (r - front) * 420.0;
                light += mix(Primary.rgb, vec3(1.0), 0.30) * (0.50 * fade * exp(-ring * ring) * smoothstep(0.0, 0.06, front));
                float x = dot(d, right);
                float y = dot(d, up);
                float burst = exp(-u * 6.0) * Clock.z + 0.22 * exp(-u * 1.6) * gone;
                float rays = exp(-x * x * 200000.0 - abs(y) * 24.0) + exp(-y * y * 200000.0 - abs(x) * 24.0);
                light += mix(Secondary.rgb, vec3(1.0), 0.65) * (burst * (1.4 * exp(-r * r * 9000.0) + 0.55 * exp(-r * 34.0) + 0.9 * rays));
            }
        }

        // space, seen through the plate: a river of violet gas with dark lanes, a cloud of it behind you, thin blue gas, stars
        vec3 look = normalize(d + bend);
        float off = dot(look, vec3(-0.1013, -0.7111, 0.6958)) + 0.05 * sin(dot(look, vec3(6.2, 3.4, 4.6)));
        float river = exp(-off * off * 9.0) + 0.90 * smoothstep(0.45, 0.96, dot(look, vec3(-0.2695, 0.6157, -0.7405)));
        vec3 q = look * 2.1 + 0.35 * sin(look.yzx * 4.1 + vec3(1.0, 4.0, 2.0));
        float gas = fbm(q + vec3(0.0, 5.0, t * 0.007), 5);
        float lane = fbm(q * 2.7 + 33.0, 4);
        vec3 sky = col * 0.55;
        sky += Secondary.rgb * vec3(0.60, 0.35, 0.75) * (0.36 * smoothstep(0.34, 0.78, gas) * (0.22 + 1.10 * river) * (1.0 - 0.60 * smoothstep(0.50, 0.72, lane)));
        sky += Primary.rgb * vec3(0.10, 0.28, 0.55) * (0.22 * smoothstep(0.38, 0.74, lane) * (0.30 + 0.70 * river));
        vec3 cq = cube(look);
        vec3 star = starDust(look, cq, 210.0, 0.26, 0.00110, 5.0, 0.0) * 0.80 + starDust(look, cq, 84.0, 0.24, 0.00145, 5.5, 0.35) * 1.25 + starBright(look, cq, 14.0, 0.18);
        star = 1.0 - exp(-star * 1.35 * smoothstep(0.0, 0.2, d.y));

        // a small planet far away, the sun stands to the left behind it
        vec3 o = (look - PLANET) / ROUND;
        float far = length(o);
        if (far < 2.2) {
            vec3 right = normalize(vec3(-PLANET.z, 0.0, PLANET.x));
            vec3 n = vec3(dot(o, right), dot(o, cross(right, PLANET)), sqrt(max(1.0 - far * far, 0.0)));
            float day = dot(n, vec3(-0.80, 0.56, -0.21));
            float disc = 1.0 - smoothstep(0.97, 1.03, far);
            float band = noise3(vec3(n.x * 1.2, n.y * 4.7 + n.x * 1.7, 3.0) + 0.6 * noise3(n * 3.0 + 9.0));
            vec3 ground = mix(vec3(0.42, 0.26, 0.62), vec3(0.94, 0.74, 0.80), smoothstep(0.25, 0.75, band)) * smoothstep(-0.05, 0.60, day);
            vec3 air = mix(Primary.rgb, Secondary.rgb, 0.45) * smoothstep(-0.30, 0.80, day / max(far, 1.0));
            star *= 1.0 - disc;
            sky = mix(sky, ground * 0.80 + air * 0.32 * smoothstep(0.62, 1.0, far), disc);
            sky += air * (0.30 * exp(-max(far - 1.0, 0.0) * 6.0) * smoothstep(2.2, 1.6, far) * (1.0 - disc)) * (1.0 - sky);
        }
        sky += star * (1.0 - sky);
        sky *= vec3(0.84, 0.92, 0.95);

        // the glass of the plates: a ground edge, a soft glow along it, small points where three plates meet
        float line = edge * 526.0;
        line = exp(-line * line);
        float bevel = (edge - 0.0085) * 590.0;
        bevel = exp(-bevel * bevel);
        float halo = exp(-edge * 85.0);
        float point = exp(-corner * corner * 75000.0);
        float ripple = 1.0 + 0.22 * cos(edge * 392.7 - t * 4.0);
        light += plate * ((0.34 + 0.66 * exp(-edge * 24.0)) * ripple * 0.90 + line + 0.30 * halo + 0.25 * bevel + 0.80 * point);
        // at rest the shield is only a hint, stronger where the generators stand on the ground
        float calm = (0.13 + 0.32 * exp(-high * 4.5)) * (0.55 + 0.90 * noise3(d * 3.1 - vec3(0.0, t * 0.06, 0.0)));
        light += Primary.rgb * (calm * (line + 0.22 * halo + 0.20 * bevel + 1.5 * point + 0.35 * exp(-corner * 110.0)));
        light += Primary.rgb * ((0.012 + 0.050 * own.z * own.z) * sat(0.5 + 7.0 * dot(d - mid, vec3(0.25, 0.85, -0.46))));
        sky += (1.0 - exp(-light * 1.3)) * (1.0 - sky);

        // light comes up from the ground
        sky += Primary.rgb * (0.16 * exp(-high * 7.0) + 0.10 * exp(-high * 24.0)) * (1.0 - sky);
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-high * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
