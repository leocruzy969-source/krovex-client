#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Vortex: a large turning energy storm in one part of the sky, with glowing eye, spiral arms and nebula haze around it.

const vec3 EYE = vec3(0.6020, 0.6000, 0.5269);

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x;
    vec3 col = gradient(d.y * 0.95, Horizon.rgb, vec3(0.062, 0.022, 0.165), vec3(0.016, 0.006, 0.058));

    if (d.y > -0.10 && power > 0.0) {
        vec3 right = normalize(vec3(-EYE.z, 0.0, EYE.x));
        vec3 upper = cross(EYE, right);
        upper = upper.y < 0.0 ? -upper : upper;
        float c = dot(d, EYE);

        // haze over the whole sky, leaning into the storm
        float s = t * 0.02;
        float w = noise3(d * 1.7 + vec3(s, 3.0, -s));
        float haze = fbm(d * 2.3 + vec3(w * 0.9, w * 0.5, s) + 9.0, 5);
        float haze2 = noise3(d * 3.1 + vec3(-s, 21.0, w * 2.0));
        float pull = exp(-(1.0 - c) * 1.6);
        vec3 cool = mix(Primary.rgb, vec3(0.20, 0.30, 0.95), 0.45);
        vec3 warm = mix(Secondary.rgb, vec3(0.45, 0.10, 0.75), 0.45);
        float cloud = smoothstep(0.36, 0.82, haze);
        // finer folds inside the haze
        float fold = 1.0 - abs(noise3(d * 5.5 + vec3(w * 3.0, haze * 4.0, s)) * 2.0 - 1.0);
        float fold2 = 1.0 - abs(noise3(d * 12.0 + vec3(haze * 5.0, w * 4.0, 7.0 - s)) * 2.0 - 1.0);
        cloud *= 0.55 + 0.75 * fold * fold + 0.35 * fold2 * fold2 * fold;
        col += power * cloud * mix(warm, cool, smoothstep(0.35, 0.65, haze2)) * (0.27 + 0.18 * pull);
        col *= 1.0 - 0.30 * smoothstep(0.45, 0.85, fbm(d * 3.8 + w + 31.0, 2)) * (1.0 - pull);

        // stars
        float clear = smoothstep(0.0, 0.2, d.y) * (1.0 - 0.5 * sat(cloud));
        vec2 dust = stars(d, 160.0, 0.20, 0.3);
        vec2 mid = stars(d, 90.0, 0.15, 0.6);
        vec2 big = stars(d, 33.0, 0.08, 0.5);
        vec3 star = dust.x * 0.45 * vec3(0.85, 0.82, 1.0) + mid.x * mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.82, 1.0), mid.y);
        star += big.x * big.x * big.x * 1.5 * mix(vec3(0.70, 0.95, 1.0), vec3(1.0, 0.78, 1.0), step(0.5, big.y));

        float storm = 0.0;
        if (c > 0.25) {
            // the storm is a tilted disc: a circle squeezed in one direction
            vec2 p = vec2(dot(d, right), dot(d, upper)) / c;
            p = mat2(0.906, -0.423, 0.423, 0.906) * p;
            p.y *= 1.55;
            p.y += 0.10 * p.x * p.x;
            float breath = 1.0 + 0.035 * sin(t * 0.45);
            float r = length(p) / breath;
            vec2 dir = p / max(length(p), 0.0001);
            float lr = log(max(r, 0.004));

            // three depths of arms, each wound along a spiral and flowing inward
            float edge = 1.0 - smoothstep(0.42, 1.02, r);
            if (edge > 0.0) {
                vec3 glow = vec3(0.0);
                for (int i = 0; i < 3; i++) {
                    float k = float(i);
                    float turn = lr * (2.1 - 0.25 * k) + t * (0.26 + 0.07 * k) + k * 2.1;
                    float cs = cos(turn);
                    float sn = sin(turn);
                    vec2 a = vec2(dir.x * cs - dir.y * sn, dir.x * sn + dir.y * cs);
                    vec3 q = vec3(a * (1.25 + 0.5 * k), lr * (0.85 + 0.35 * k) + t * 0.09 + k * 9.0);
                    float arms = 0.5 + 0.5 * cos(2.0 * atan(a.y, a.x + 0.00001) + k);
                    float n = fbm(q * 1.5, 4);
                    float fine = noise3(q * vec3(5.5, 5.5, 3.2) + 4.0);
                    float band = smoothstep(0.40, 0.92, n * 0.80 + arms * 0.34 + fine * 0.13 - 0.10);
                    float ridge = 1.0 - abs(n * 2.0 - 1.0) * 2.4;
                    ridge = max(ridge, 0.0);
                    float reach = exp(-r * (1.9 - 0.3 * k));
                    vec3 hue = mix(Primary.rgb, Secondary.rgb, sat(r * 1.35 + (fine - 0.5) * 0.5 + 0.18 * k));
                    glow += hue * (band * 0.62 + band * ridge * ridge * 0.75) * reach * (1.0 - 0.18 * k);
                    storm += band * 0.33;
                }
                float core = exp(-r * r * 60.0);
                float eyeRing = exp(-pow(abs(r - 0.105) * 24.0, 2.0)) * (0.65 + 0.35 * dir.x);
                vec3 hot = mix(Primary.rgb, vec3(1.0), 0.72);
                glow *= 1.0 - 0.55 * exp(-r * r * 420.0);
                glow += hot * (core * 0.55 + eyeRing * 0.45) * (0.90 + 0.10 * sin(t * 0.9));
                glow += mix(Primary.rgb, Secondary.rgb, 0.35) * exp(-r * 5.0) * 0.34;
                // dark gaps between the arms give depth
                float gap = edge * exp(-r * 1.4) * (1.0 - sat(storm));
                col *= 1.0 - 0.62 * gap;
                col += power * edge * glow;
                star *= 1.0 - edge * sat(storm * 1.3 + core);
            }
            col += power * mix(Secondary.rgb, Primary.rgb, 0.4) * exp(-r * 2.2) * 0.10;
        }
        col += power * clear * star;
        col = col / (1.0 + 0.28 * max(max(col.r, col.g), col.b));
        col = mix(col, Horizon.rgb, 0.75 * exp(-max(d.y, 0.0) * 12.0));
    }
    finish(col, d);
}
