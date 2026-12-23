#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Moonlit Night: a great full moon over banks of towering cumulus. Their edges glow silver, their bodies are deep blue, thin fleece
// drifts high above and shines where it passes the moon.

const vec3 MOON = vec3(0.6040, 0.5440, 0.5825);
const float SIZE = 0.118;

// One size of craters on the ball n, lit from the side "sun". x = light and shade, y = bright dust around fresh ones
vec2 craters(vec3 n, vec3 sun, float scale, float amount) {
    vec3 p = n * scale;
    vec3 cell = floor(p);
    vec3 rnd = hash33(cell + scale);
    if (rnd.x > amount) return vec2(0.0);
    vec3 mid = normalize(cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.35);
    vec3 off = (n - mid) * scale;
    float size = 0.16 + 0.22 * rnd.y;
    float r = length(off) / size;
    if (r > 1.9) return vec2(0.0);
    float side = dot(off, sun) / (size * max(r, 0.05));
    float bowl = smoothstep(0.0, 0.75, r) * (1.0 - smoothstep(0.80, 1.0, r));
    float wall = smoothstep(0.85, 1.02, r) * (1.0 - smoothstep(1.05, 1.5, r));
    return vec2(side * (wall * 0.7 - bowl), (wall * 0.6 + (1.0 - smoothstep(0.4, 0.9, r)) * 0.2) * rnd.z);
}

// Cauliflower cloud surface: balls on balls, each a crisp dome. xyz = which way it faces, w = height 0..1.
vec4 balls(vec3 p) {
    vec3 base = floor(p - 0.5);
    vec4 sum = vec4(0.0, 0.0, 0.0, 0.00001);
    for (int i = 0; i < 8; i++) {
        vec3 cell = base + vec3(float(i & 1), float((i >> 1) & 1), float((i >> 2) & 1));
        vec2 rnd = texelFetch(NoiseSampler, (ivec2(cell.xy) + ivec2(37, 239) * int(cell.z)) & 255, 0).rg;
        vec3 o = p - cell - 0.2 - vec3(rnd, fract(rnd.x * 7.31 + rnd.y * 3.77)) * 0.6;
        float w = max(0.0, 1.0 - dot(o, o) * 1.9);
        w *= w;
        w *= w;
        w *= w;
        sum += vec4(o, 1.0) * w;
    }
    return vec4(sum.xyz / sum.w * 1.5, sqrt(sqrt(sqrt(sum.w))) * 0.95);
}

// big heads carrying smaller heads carrying fine curls. rough 0 = smooth, 1 = torn
vec4 cauli(vec3 p, float boil, float rough) {
    vec3 m = p * 1.1 + vec3(0.0, -boil, 0.0);
    p += (vec3(noise3(m), noise3(m + 31.0), noise3(m + 67.0)) - 0.5) * 0.6;
    vec3 fine = p * 4.6;
    float e1 = noise3(fine + vec3(0.0, boil, 0.0));
    vec4 a = balls(p * 0.55 + 1.3 + (e1 - 0.5) * 0.10 * rough);
    vec4 b = balls(TURN * p * 1.45 + 3.7 + (e1 - 0.5) * 0.75 * rough);
    float e2 = noise3(fine * 2.3 + b.xyz + 5.0);
    float e3 = noise3(fine * 5.1 + 9.0);
    float e = e1 * 0.50 + e2 * 0.31 + e3 * 0.19 - 0.5;
    return vec4(a.xyz * 0.78 + (b.xyz * TURN) * 0.36 + vec3(0.0, e * 1.7 * rough, 0.0), a.w * 0.55 + b.w * 0.27 + e * 0.34 * rough + 0.10);
}

// The few brightest stars: a sharp point with a little shine around it. rgb = light
vec3 gems(vec3 d, float scale, float amount) {
    vec3 cell = floor(d * scale);
    vec3 rnd = hash33(cell + 71.0);
    if (rnd.x > amount) return vec3(0.0);
    vec3 centre = cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.4;
    float off = length(cross(d, normalize(centre)));
    float size = 0.0010 + 0.0008 * rnd.y;
    float core = exp(-off * off / (size * size));
    float shine = max(exp(-off / (size * 2.6)) - 0.06, 0.0) * 0.38;
    float beat = 0.82 + 0.18 * sin(Clock.x * (0.7 + 1.9 * rnd.z) + rnd.y * 40.0);
    vec3 hue = mix(vec3(0.72, 0.85, 1.0), vec3(1.0, 0.90, 0.76), smoothstep(0.55, 0.95, rnd.z));
    return (vec3(core) + hue * shine) * (0.45 + 0.75 * rnd.y) * beat;
}

// like noise3 but without the small steps of the graphics card, for edges that run across the whole sky
float calm(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 at = ivec2(i.xy) + ivec2(37, 239) * int(i.z);
    vec2 a = mix(texelFetch(NoiseSampler, at & 255, 0).rg, texelFetch(NoiseSampler, (at + ivec2(1, 0)) & 255, 0).rg, f.x);
    vec2 b = mix(texelFetch(NoiseSampler, (at + ivec2(0, 1)) & 255, 0).rg, texelFetch(NoiseSampler, (at + ivec2(1, 1)) & 255, 0).rg, f.x);
    vec2 v = mix(a, b, f.y);
    return mix(v.x, v.y, f.z);
}

// one distance of cloud towers: x = cover, y = light 0..1, z = how deep inside the cloud
vec3 towers(vec3 d, float el, vec2 ring, float turn, float scale, float high, float gaps, float seed, float t) {
    float c = cos(turn);
    float s = sin(turn);
    vec2 r = vec2(ring.x * c - ring.y * s, ring.x * s + ring.y * c);
    float big = calm(vec3(r * 1.35 + 9.0, seed + el * 0.2));
    float small = calm(vec3(r * 3.6 + 5.0, seed + 4.0 + el * 0.7));
    float top = high * (smoothstep(gaps, 0.92, big * 0.72 + small * 0.36) * 1.25 - 0.10 + (small - 0.5) * 0.35);
    // the banks open up under the moon
    float open = dot(ring, normalize(MOON.xz));
    top *= 1.0 - 0.42 * smoothstep(0.80, 0.97, open);
    float room = 1.3 / scale;
    if (el > top + room * 0.62) return vec3(0.0);
    vec3 p = vec3(r.x, el * 1.05, r.y) * scale + seed;
    vec4 k = cauli(p, t, 0.72);
    float f = top - el + (k.w - 0.66) * room * 1.5;
    float cover = smoothstep(0.0, 0.07 / scale, f);
    if (cover <= 0.0) return vec3(0.0);
    vec3 toMoon = normalize(MOON - d * (dot(MOON, d) + 0.30) + vec3(0.0, 0.42, 0.0));
    toMoon = vec3(toMoon.x * c - toMoon.z * s, toMoon.y, toMoon.x * s + toMoon.z * c);
    float light = 0.36 + dot(k.xyz, toMoon) * 0.80 + (k.w - 0.62) * 0.70;
    light += 0.26 * smoothstep(0.35 * high, 0.0, f) - 0.22 * smoothstep(0.25, 1.0, f / max(top, 0.05));
    return vec3(cover, light, f * scale);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 col = gradient(d.y * 1.1, Horizon.rgb, vec3(0.036, 0.084, 0.210), vec3(0.010, 0.026, 0.088));
    if (d.y > -0.07 && power > 0.0) {
        vec3 sky = col;
        float far = length(d - MOON);
        float near = exp(-far * 2.0);
        float clear = smoothstep(0.02, 0.22, d.y);
        vec3 silver = mix(Secondary.rgb, Primary.rgb, 0.60);
        // light of the moon in the air
        sky += Secondary.rgb * (exp(-far * 3.4) * 0.34 + exp(-far * 1.15) * 0.10);

        // high fleece: thin patches with torn edges, bright where the moon stands behind them
        float fleece = 0.0;
        vec3 wool = vec3(0.0);
        if (d.y > 0.10) {
            vec3 q = d * 2.6 + vec3(t * 0.012, 0.0, t * 0.008);
            vec3 bend = vec3(noise3(q * 1.1), noise3(q * 1.1 + 20.0), noise3(q * 1.1 + 40.0)) - 0.5;
            q += bend * 0.9;
            float field = noise3(q * 0.75 + 5.0);
            if (field > 0.40) {
                float n = fbm(q * 2.1, 4);
                float n2 = fbm(q * 2.1 + normalize(MOON - d * dot(MOON, d) + 0.001) * 0.22, 2);
                fleece = smoothstep(0.44, 0.76, n + 0.40 * (field - 0.58)) * smoothstep(0.40, 0.60, field) * smoothstep(0.12, 0.40, d.y);
                float lit = sat(0.45 + (n - n2) * 2.6);
                wool = mix(vec3(0.060, 0.105, 0.225), vec3(0.17, 0.24, 0.40), lit) + silver * near * near * (0.35 + 1.25 * lit) * (1.15 - 0.55 * fleece);
            }
        }

        // stars, weaker near the moon and behind the fleece
        vec2 s1 = stars(d, 175.0, 0.15, 0.2);
        vec2 s2 = stars(d.zxy, 92.0, 0.11, 0.4);
        vec3 star = vec3(0.82, 0.89, 1.0) * (s1.x * 0.48 + s2.x * 0.85) + gems(d, 34.0, 0.10);
        sky += star * clear * (1.0 - sat(near * 1.5)) * (1.0 - 0.9 * fleece);

        // the moon
        if (far < SIZE * 1.04) {
            vec3 e = normalize(vec3(-MOON.z, 0.0, MOON.x));
            vec2 q = vec2(dot(d, e), dot(d, cross(e, MOON))) / SIZE;
            float r2 = dot(q, q);
            vec3 n = vec3(q, sqrt(max(1.0 - r2, 0.0)));
            vec3 sun = normalize(vec3(0.55, 0.62, 0.55));
            float seas = fbm(n * 1.7 + vec3(3.1, 8.2, 1.4), 4);
            float rough = fbm(n * 9.0 + 30.0, 3);
            float tone = mix(1.0, 0.60, smoothstep(0.40, 0.62, seas + (rough - 0.5) * 0.10));
            vec2 c = craters(n, sun, 3.6, 0.50) + craters(n.yzx, sun.yzx, 6.5, 0.60) * 0.85 + craters(n.zxy, sun.zxy, 12.0, 0.65) * 0.65;
            tone += c.x * 0.26 + c.y * 0.16 + (rough - 0.5) * 0.20;
            tone *= 0.72 + 0.34 * sat(dot(n, sun));
            vec3 face = mix(Secondary.rgb * 0.55, Primary.rgb * vec3(1.0, 0.985, 0.95), sat(tone));
            float edge = 1.0 - smoothstep(0.975, 1.015, sqrt(r2));
            sky = mix(sky, face, edge);
        }
        // its shine: tight, then wide, then the faint ring that ice in the air makes
        float out1 = max(far - SIZE, 0.0);
        float away = smoothstep(SIZE * 0.97, SIZE * 1.02, far);
        sky += (silver * exp(-out1 * 17.0) * 0.46 + Secondary.rgb * exp(-out1 * 5.5) * 0.17) * away;
        float ring1 = (far - 0.415) / 0.014;
        sky += Secondary.rgb * (exp(-ring1 * ring1) * 0.040 + smoothstep(0.40, 0.44, far) * exp(-max(far - 0.42, 0.0) * 14.0) * 0.045) * clear;

        // the fleece passes in front, with a soft coloured rim close to the moon
        vec3 bow = 0.5 + 0.5 * cos(out1 * 30.0 - vec3(0.0, 0.9, 1.8));
        wool += bow * exp(-out1 * 9.0) * 0.16 * away;
        sky = mix(sky, wool, fleece * mix(0.45, 0.80, away));

        // cloud banks, near to far
        float side = max(length(d.xz), 0.05);
        float el = d.y / side;
        vec2 ring = d.xz / side;
        vec3 sum = vec3(0.0);
        float left = 1.0;
        for (int i = 0; i < 3; i++) {
            if (left < 0.02) break;
            float k = float(i);
            vec3 c = towers(d, el, ring, t * (0.0050 - 0.0014 * k) + k * 2.4 + 3.6, 6.6 + 4.6 * k, 0.45 - 0.11 * k, 0.41 - 0.08 * k, 47.0 + 17.0 * k, t * 0.040);
            if (c.x <= 0.0) continue;
            float light = sat(c.y);
            float glow = 0.30 + 1.05 * exp(-far * 1.5);
            vec3 body = mix(vec3(0.036, 0.070, 0.165), vec3(0.105, 0.170, 0.335), smoothstep(0.0, 0.50, light));
            body = mix(body, mix(Secondary.rgb * 0.92, Primary.rgb, 0.7 * near), sat(smoothstep(0.42, 1.0, light) * glow));
            // silver lining: thin edges let the moon through
            float edge = exp(-c.z * 4.6);
            body += silver * edge * (0.10 + 1.70 * near * near);
            body = mix(body, Horizon.rgb, 0.05 + 0.17 * k + (0.93 - 0.17 * k) * smoothstep(0.15 - 0.03 * k, -0.01, el));
            sum += body * c.x * left;
            left *= 1.0 - c.x;
        }
        sky = sum + sky * left;
        sky = mix(sky, Horizon.rgb, 0.75 * exp(-max(d.y, 0.0) * 24.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
