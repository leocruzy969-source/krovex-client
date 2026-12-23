#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Winter: a bright quiet day. Pale cloud lies in two soft sheets, a faint low sun glows through them, snow comes down at four
// distances, the closest flakes big and out of focus.

const vec2 LOW = vec2(0.82, 0.57);
const mat2 SPIN = mat2(0.80, 0.60, -0.60, 0.80);

float fold(float n) {
    n = n * 2.0 - 1.0;
    return sqrt(n * n + 0.035) - 0.03;
}

// One sheet of cloud seen from below. x = how thick it is here (0 and less = open), y = how much light it shows 0..1,
// z = its small puffs, about -0.3..0.3
vec3 sheet(vec2 w, float t, float seed, float need) {
    float m = noise3(vec3(w * 0.9, seed + 3.0 + t * 0.02));
    float a = fold(noise3(vec3(SPIN * w * 2.0, seed + 11.0 + t * 0.03)));
    float b = fold(noise3(vec3(w * 4.3 + 3.0, seed + 23.0 + t * 0.045)));
    float c = noise3(vec3(SPIN * w * 9.1, seed + 31.0 + t * 0.06));
    float small = b * 0.55 + c * 0.45;
    float n = m * 0.58 + a * 0.20 + small * 0.28;
    vec2 q = w + LOW * 0.22;
    float n2 = noise3(vec3(q * 0.9, seed + 3.0 + t * 0.02)) * 0.58 + fold(noise3(vec3(SPIN * q * 2.0, seed + 11.0 + t * 0.03))) * 0.20;
    float thick = n - need;
    return vec3(thick, exp(-max(thick, 0.0) * 4.5) * 0.70 + (m * 0.58 + a * 0.20 - n2) * 2.0 + 0.10, small - 0.48);
}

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

// one depth of snow; soft = how blurred (near flakes are out of focus)
float snow(vec3 d, float scale, float fall, float drift, float amount, float size, float soft) {
    float t = Clock.x;
    vec3 move = vec3(t * drift + 0.5 * sin(t * 0.35 + scale), t * fall, 0.4 * sin(t * 0.27 + scale * 2.0) - t * drift * 0.4);
    vec4 f = fleck(d, scale, move, amount);
    if (f.z <= 0.0) return 0.0;
    float r = length(f.xy) / (size * (0.6 + 0.8 * f.w));
    return (1.0 - smoothstep(1.0 - soft, 1.0, r)) * f.z * (0.6 + 0.4 * f.w);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 sun = normalize(vec3(LOW.x, 0.27, LOW.y));
    float to = max(dot(d, sun), 0.0);
    vec3 pale = Primary.rgb;
    vec3 warm = vec3(1.0, 0.955, 0.885);
    vec3 blue = mix(Secondary.rgb, vec3(0.43, 0.525, 0.675), 0.86);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.665, 0.745, 0.865), vec3(0.52, 0.61, 0.755));
    float up = max(d.y, 0.0);
    vec3 back = mix(col, warm, pow(to, 5.0) * 0.55);
    if (d.y > -0.07) {
        vec2 dir = d.xz / (up + 0.28) * 1.35;
        dir += (vec2(noise3(vec3(dir * 0.8, t * 0.015)), noise3(vec3(dir * 0.8 + 40.0, 9.0 + t * 0.015))) - 0.5) * 0.36;
        float disc = smoothstep(0.99905, 0.99955, dot(d, sun)) * 0.55 + exp(-(1.0 - dot(d, sun)) * 260.0) * 0.40 + exp(-(1.0 - dot(d, sun)) * 26.0) * 0.30;
        vec3 sum = vec3(0.0);
        float open = 1.0;
        for (int i = 0; i < 2; i++) {
            float k = float(i);
            vec2 p = dir * (0.78 + 0.34 * k) + vec2(t * 0.022, t * 0.012) * (1.0 - 0.35 * k);
            vec3 s = sheet(p, t, 7.0 + k * 13.0, 0.44 - 0.07 * k);
            float a = smoothstep(0.0, 0.16 + 0.05 * k, s.x) * (0.94 - 0.10 * k);
            if (a <= 0.0) continue;
            s.z *= smoothstep(-0.02, 0.26, up);
            float l = s.y + 0.14 + 0.08 * k;
            l = 0.5 * (l + sqrt(l * l + 0.04));
            l = l * (1.0 + s.z * 1.2) + s.z * 0.22;
            l = l > 0.6 ? 0.6 + (l - 0.6) / (1.0 + 1.4 * (l - 0.6)) : max(l, 0.0);
            vec3 c = mix(blue, mix(pale, warm, 0.15 + 0.65 * pow(to, 3.0)) * 1.03, l);
            // light coming through the thin places near the sun
            c += warm * pow(to, 9.0) * exp(-s.x * 5.0) * 0.24;
            c = mix(c, back, smoothstep(0.32, 0.02, up) * (0.78 + 0.08 * k));
            sum += open * a * c;
            open *= 1.0 - a;
        }
        sum += open * back;
        sum += (vec3(1.0, 0.985, 0.95) - sum) * sat(disc * (0.45 + 0.55 * open));
        col = mix(col, sum, Clock.y);
        // far snow haze low down
        col = mix(col, mix(Horizon.rgb, vec3(0.86, 0.915, 0.97), 0.45 * pow(to, 2.0)), exp(-up * 16.0) * 0.6);
        col = mix(col, Horizon.rgb, smoothstep(0.08, 0.0, d.y) * 0.8);

        // snow: fine and slow far off, a few big soft flakes close by
        float low = smoothstep(-0.03, 0.08, d.y);
        float s = snow(d, 96.0, 4.4, 1.0, 0.42, 0.17, 0.8) * 0.50;
        s = max(s, snow(d, 56.0, 3.5, 1.1, 0.34, 0.16, 0.7) * 0.72);
        s = max(s, snow(d.zyx, 31.0, 2.6, 0.9, 0.24, 0.14, 0.6) * 0.92);
        s = max(s, snow(d, 11.0, 1.25, 0.5, 0.20, 0.14, 0.60) * 0.55);

        col = mix(col, vec3(0.985, 0.995, 1.0), sat(s) * low * Clock.y);
    }
    finish(col, d);
}
