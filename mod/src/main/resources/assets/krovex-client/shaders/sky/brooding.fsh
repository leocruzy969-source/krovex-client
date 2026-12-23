#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Brooding: a heavy grey ceiling in three depths presses down on far hills; one warm slit of light stays open at the horizon
// and brushes the undersides.

const vec2 SUN = vec2(0.7508, 0.6606);
const mat2 SPIN = mat2(0.80, 0.60, -0.60, 0.80);

float fold(float n) {
    n = n * 2.0 - 1.0;
    return sqrt(n * n + 0.035) - 0.03;
}

// One sheet of cloud seen from below. x = how thick it is here (0 and less = open), y = how much light it shows 0..1,
// z = its small puffs, about -0.3..0.3, w = how far it leans toward the sun
vec4 sheet(vec2 w, float t, float seed, float need) {
    float m = noise3(vec3(w * 0.9, seed + 3.0 + t * 0.02));
    float a = fold(noise3(vec3(SPIN * w * 2.0, seed + 11.0 + t * 0.03)));
    float b = fold(noise3(vec3(w * 4.3 + 3.0, seed + 23.0 + t * 0.045)));
    float c = fold(noise3(vec3(SPIN * w * 9.1, seed + 31.0 + t * 0.06)));
    float e = noise3(vec3(w * 19.7, seed + 47.0 + t * 0.08));
    float f = seed > 20.0 ? 0.5 : noise3(vec3(SPIN * w * 41.0, seed));
    float small = b * 0.40 + c * 0.27 + e * 0.20 + f * 0.13;
    float n = m * 0.58 + a * 0.20 + small * 0.28;
    vec2 q = w + SUN * 0.20;
    float n2 = noise3(vec3(q * 0.9, seed + 3.0 + t * 0.02)) * 0.58 + fold(noise3(vec3(SPIN * q * 2.0, seed + 11.0 + t * 0.03))) * 0.20;
    float thick = n - need;
    float lean = m * 0.58 + a * 0.20 - n2;
    return vec4(thick, exp(-max(thick, 0.0) * 5.0) * 0.70 + lean * 2.5 + 0.06, small - 0.45, lean);
}

void main() {
    vec3 d = normalize(skyPos);
    float t = Clock.x;
    float side = max(length(d.xz), 0.05);
    float el = d.y / side;
    vec2 ring = d.xz / side;
    float facing = sat(0.5 + 0.5 * dot(ring, SUN));
    float warm = facing * facing;
    warm *= warm;
    float breath = 0.90 + 0.10 * sin(t * 0.31);
    vec3 dark = Secondary.rgb * vec3(0.40, 0.41, 0.45);
    vec3 lit = Primary.rgb * vec3(0.70, 0.70, 0.71);

    // the open slit
    vec3 slit = mix(vec3(0.60, 0.61, 0.64), vec3(1.0, 0.70, 0.40), smoothstep(0.10, 0.95, warm));
    slit = mix(slit, vec3(1.0, 0.86, 0.62), pow(facing, 40.0) * exp(-abs(el - 0.03) * 12.0) * breath);
    vec3 col = mix(slit, vec3(0.40, 0.40, 0.44), smoothstep(0.03, 0.26, d.y));
    // thin far bars of cloud in it
    if (d.y > -0.02 && d.y < 0.34) {
        float bars = noise3(vec3(ring * 2.6 + t * 0.004, el * 26.0)) * 0.6 + noise3(vec3(ring * 7.0 + 5.0, el * 60.0)) * 0.4;
        col = mix(col, mix(vec3(0.40, 0.40, 0.43), vec3(0.62, 0.36, 0.25), warm), smoothstep(0.48, 0.74, bars) * 0.75 * smoothstep(0.02, 0.09, el));
    }
    if (d.y > -0.07) {
        float up = max(d.y, 0.0);
        vec2 dir = d.xz / (up + 0.24) * 1.35;
        dir += (vec2(noise3(vec3(dir * 0.8, t * 0.02)), noise3(vec3(dir * 0.8 + 40.0, 9.0 + t * 0.02))) - 0.5) * 0.36;
        float heavy = smoothstep(0.30, 0.72, noise3(vec3(dir * 0.72 + t * 0.006, 70.0 + t * 0.010)));
        float reach = 5.0 * (0.165 + 0.05 * warm - up) + (noise3(vec3(ring * 2.1, 8.0 + t * 0.012)) - 0.5) * 0.8;
        vec3 sum = vec3(0.0);
        float open = 1.0;
        for (int i = 0; i < 3; i++) {
            float k = float(i);
            vec2 p = dir * (0.85 + 0.38 * k) + vec2(-t * 0.020, t * 0.012) * (1.0 - 0.2 * k);
            float shut = 0.45 * smoothstep(0.0, 0.7, reach - 0.12 * k);
            vec4 s = sheet(p, t, 5.0 + k * 13.0, (i == 2 ? 0.25 : 0.60 - 0.17 * k - 0.16 * heavy) + shut);
            float a = i == 2 ? smoothstep(-0.02, 0.10, s.x) : smoothstep(0.0, 0.08 + 0.03 * k, s.x);
            if (a <= 0.0) continue;
            float l = s.y * 1.1 + 0.06 * k + 0.08 - 0.34 * heavy;
            s.z *= smoothstep(-0.02, 0.22, up);
            l = 0.5 * (l + sqrt(l * l + 0.04));
            l = l * (1.0 + s.z * 1.15) + s.z * 0.16;
            l = l > 0.5 ? 0.5 + (l - 0.5) / (1.0 + 1.1 * (l - 0.5)) : max(l, 0.0);
            vec3 c = mix(dark, lit * (0.80 + 0.08 * k), l);
            // the slit lights what leans toward it, most of all low down
            float brush = sat(0.30 + s.w * 3.2 + s.z * 1.4 - 0.15 * heavy) * exp(-up * 3.6) * warm * breath;
            c += vec3(1.0, 0.48, 0.20) * brush * 0.95;
            c = mix(c, slit * 0.80, smoothstep(0.20, 0.02, up) * (0.12 + 0.12 * k));
            sum += open * a * c;
            open *= 1.0 - a;
            if (open < 0.03) break;
        }
        col = mix(col, sum + open * col, Clock.y);
        // hills and mist
        float far = 0.026 + 0.050 * noise3(vec3(ring * 4.0, 3.0)) + 0.014 * noise3(vec3(ring * 15.0, 8.0)) + 0.004 * noise3(vec3(ring * 60.0, 1.0));
        float mist = noise3(vec3(ring * 3.0 + t * 0.03, el * 14.0));
        vec3 hill = mix(vec3(0.20, 0.21, 0.24), vec3(0.30, 0.23, 0.21), warm * 0.7);
        hill = mix(hill, Horizon.rgb, 0.10 + 0.85 * smoothstep(0.060, 0.0, el + (mist - 0.5) * 0.03));
        col = mix(col, hill, smoothstep(0.0015, -0.0015, el - far) * Clock.y);
    }
    finish(col, d);
}
