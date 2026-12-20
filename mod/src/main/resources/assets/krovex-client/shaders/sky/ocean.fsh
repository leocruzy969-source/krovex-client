#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Under water: the bright rippling surface above with caustic light, slanting shafts, sea mounts in the blue distance,
// bubbles and plankton.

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

// broad shafts of light that all fall the same way, side by side; 0..1, sliding slowly, gone before they could meet overhead
float slant(vec3 d, float fine, float lean, float t) {
    float side = max(length(d.xz), 0.25);
    float el = d.y / side;
    vec2 r = d.xz / side;
    float a = el * lean;
    r = vec2(r.x * cos(a) - r.y * sin(a), r.x * sin(a) + r.y * cos(a));
    float n = noise3(vec3(r * fine, t + el * 0.35)) * 0.6 + noise3(vec3(r * fine * 2.3 + 7.0, 9.0 - t * 1.3 + el * 0.5)) * 0.4;
    return smoothstep(0.45, 0.80, n) * smoothstep(1.35, 0.45, el);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    vec3 aqua = Primary.rgb;
    vec3 sun = normalize(vec3(0.56, 0.70, 0.46));
    float toSun = max(dot(d, sun), 0.0);

    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.020, 0.235, 0.335), vec3(0.055, 0.50, 0.58));
    col += vec3(0.05, 0.22, 0.24) * pow(toSun, 3.0);

    if (d.y > -0.07) {
        // the surface
        float high = smoothstep(0.22, 0.75, d.y);
        if (high > 0.0) {
            vec2 p = d.xz / (d.y + 0.42) * 1.35;
            vec2 swell = vec2(noise2(p * 1.4 + t * 0.10), noise2(p.yx * 1.4 + 7.0 - t * 0.09)) - 0.5;
            vec2 w = p * 3.4 + swell * 3.0;
            float fine = noise2(w * 1.5 + vec2(t * 0.25, 0.0)) * 0.6 + noise2(w * 3.4 - vec2(0.0, t * 0.35)) * 0.4;
            float net1 = 1.0 - abs(noise2(w * 0.9 + vec2(t * 0.12, 0.0) + fine * 0.9) + noise2(w * 0.9 + vec2(40.0, 11.0 - t * 0.13) + fine * 0.9) - 1.0);
            float net2 = 1.0 - abs(noise2(w * 2.1 - vec2(t * 0.16, 4.0) + fine) + noise2(w * 2.1 + vec2(9.0, 60.0 + t * 0.14) + fine) - 1.0);
            float net = pow(max(net1, 0.0), 9.0) * 0.75 + pow(max(net2, 0.0), 10.0) * 0.45;
            float window = smoothstep(0.35, 0.95, d.y + swell.x * 0.25);
            vec3 skin = mix(vec3(0.020, 0.30, 0.40), vec3(0.11, 0.58, 0.66), window * 0.75 + (fine - 0.5) * 0.5);
            skin += aqua * net * (0.35 + 0.65 * window) * 0.62;
            skin += vec3(0.75, 0.95, 0.88) * pow(toSun, 16.0) * (0.34 + 0.30 * net + 0.5 * (fine - 0.5));
            col = mix(col, skin, high * 0.92 * Clock.y);
        }

        // soft murk, slowly rolling
        vec3 q = d * vec3(2.2, 3.4, 2.2) + vec3(t * 0.02, -t * 0.012, 0.0);
        float murk = noise3(q) * 0.6 + noise3(q * 2.3 + 4.0) * 0.4;
        col += aqua * vec3(0.10, 0.26, 0.30) * (murk - 0.42) * smoothstep(0.0, 0.3, d.y) * (1.0 - high * 0.7) * Clock.y;

        // broad shafts slanting down side by side, brighter on the side of the sun, fading with depth
        float rays = slant(d, 5.6, 0.40, t * 0.10) * (0.35 + 0.65 * smoothstep(-0.2, 0.9, dot(d, sun)));
        col += aqua * vec3(0.55, 0.85, 0.85) * rays * 0.46 * smoothstep(0.02, 0.40, d.y) * smoothstep(0.70, 0.42, d.y) * Clock.y;

        // sea mounts far off
        if (d.y < 0.45) {
            vec2 ring = d.xz / max(length(d.xz), 0.1);
            float el = d.y / max(length(d.xz), 0.1);
            float far = 0.02 + 0.28 * smoothstep(0.40, 0.90, noise3(vec3(ring * 2.2, 3.0)) * 0.62 + noise3(vec3(ring * 5.6, 8.0)) * 0.28 + noise3(vec3(ring * 17.0, 1.0)) * 0.10);
            float near = 0.26 * smoothstep(0.46, 0.92, noise3(vec3(ring * 2.6, 30.0)) * 0.60 + noise3(vec3(ring * 7.0, 33.0)) * 0.27 + noise3(vec3(ring * 22.0, 36.0)) * 0.13);
            vec3 blue = mix(Horizon.rgb, vec3(0.018, 0.175, 0.255), 0.60);
            col = mix(col, blue, smoothstep(0.006, -0.006, el - far) * 0.72 * Clock.y);
            col = mix(col, mix(Horizon.rgb, vec3(0.010, 0.100, 0.155), 0.65), smoothstep(0.003, -0.003, el - near) * 0.88 * Clock.y);
        }

        col = mix(col, Horizon.rgb, smoothstep(0.07, 0.0, d.y));

        // bubbles: a bright ring with a glint
        float low = smoothstep(-0.02, 0.10, d.y) * Clock.y;
        for (int i = 0; i < 2; i++) {
            float k = float(i);
            float scale = 34.0 - 19.0 * k;
            vec4 f = fleck(i == 0 ? d : d.zyx, scale, vec3(0.35 * sin(t * 0.8 + k), -t * (1.5 - 0.6 * k), 0.35 * cos(t * 0.7)), 0.07);
            if (f.z > 0.0) {
                float size = 0.08 + 0.10 * f.w;
                float r = length(f.xy) / size;
                float shell = smoothstep(1.0, 0.88, r) * (0.10 + 0.75 * smoothstep(0.55, 0.95, r));
                float glint = exp(-dot(f.xy / size - vec2(-0.35, 0.40), f.xy / size - vec2(-0.35, 0.40)) * 22.0);
                col += vec3(0.65, 0.97, 1.0) * (shell * 0.55 + glint * 0.8) * f.z * low;
            }
        }
        // plankton, drifting and blinking
        vec4 g = fleck(d, 62.0, vec3(t * 0.25, 0.4 * sin(t * 0.2), -t * 0.18), 0.22);
        if (g.z > 0.0) {
            float r = length(g.xy) / 0.16;
            col += mix(aqua, vec3(0.8, 1.0, 0.75), g.w) * exp(-r * r * 4.0) * g.z * (0.35 + 0.35 * sin(t * (0.6 + g.w) + g.w * 70.0)) * low;
        }
    }
    finish(col, d);
}
