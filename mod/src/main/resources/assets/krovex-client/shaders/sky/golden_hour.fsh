#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Golden Hour: low warm sun behind layered glowing clouds, soft rays, warm all the way up.

const vec3 SUN = vec3(0.7125, 0.2300, 0.6629);

float billow(vec3 p) {
    float a = abs(noise3(p) * 2.0 - 1.0);
    float b = abs(noise3(TURN * p * 2.1 + 3.0) * 2.0 - 1.0);
    float c = abs(noise3(TURN * p * 4.3 + 8.0) * 2.0 - 1.0);
    return a * 0.55 + b * 0.30 + c * 0.15;
}

float deck(vec2 p, float z, int octaves) {
    vec3 q = vec3(p, z);
    float w = noise3(q * 0.9 + 5.0);
    return fbm(q + vec3(w * 1.3, w * 0.8, 0.0), octaves);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x * 0.05;
    float toSun = dot(d, SUN);
    float near = sat(toSun * 0.5 + 0.5);

    vec3 rose = vec3(0.830, 0.545, 0.435);
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.910, 0.655, 0.420), vec3(0.800, 0.555, 0.430));
    col = mix(col, mix(Horizon.rgb, rose, smoothstep(0.0, 0.3, d.y)), (1.0 - near) * (1.0 - near) * 0.75);
    float halo = exp(-(1.0 - toSun) * 7.0);
    float inner = exp(-(1.0 - toSun) * 60.0);
    col += power * (Primary.rgb * halo * 0.16 + vec3(1.0, 0.86, 0.60) * inner * 0.14);
    float disc = smoothstep(0.99880, 0.99925, toSun);
    col = mix(col, vec3(1.0, 0.975, 0.87), disc * power);

    if (d.y > -0.06 && power > 0.0) {
        vec3 shade = mix(vec3(0.60, 0.345, 0.345), Secondary.rgb, 0.12);
        vec3 lit = mix(Primary.rgb, vec3(1.0, 0.93, 0.80), 0.50);

        // high thin sheet, seen in perspective
        float far = 1.0 / (max(d.y, 0.0) + 0.22);
        vec2 p = d.xz * far;
        vec2 lean = normalize(SUN.xz);
        float a1 = deck(p * vec2(1.35, 1.35) + vec2(t * 0.9, t * 0.35), t * 0.5, 5);
        float a2 = deck(p * vec2(1.35, 1.35) + vec2(t * 0.9, t * 0.35) + lean * 0.20, t * 0.5, 3);
        float cover = smoothstep(0.42, 0.72, a1);
        float edge = cover * (1.0 - cover) * 4.0;
        float light = sat(0.48 + (a1 - a2) * 3.2);
        vec3 high = mix(shade * 1.22, lit, light * (0.55 + 0.45 * near));
        high += edge * Primary.rgb * (0.08 + 0.42 * halo);
        float fade = smoothstep(0.02, 0.22, d.y);
        col = mix(col, high, cover * 0.78 * fade * power);

        // soft rays from the sun, over the high sheet
        vec3 ring = d - SUN * toSun;
        ring /= max(length(ring), 0.001);
        float ray = noise3(ring * 4.5 + vec3(t * 0.8, 0.0, 3.0)) * 0.6 + noise3(ring * 11.0 - vec3(t * 1.1, 2.0, 0.0)) * 0.4;
        ray = smoothstep(0.46, 0.80, ray) * exp(-(1.0 - toSun) * 4.5) * smoothstep(0.0, 0.05, 1.0 - toSun);
        col += power * ray * Primary.rgb * 0.26;

        // towering banks near the horizon, two depths
        vec2 ground = d.xz / max(length(d.xz), 0.2);
        for (int i = 0; i < 2; i++) {
            float k = float(i);
            float top = 0.34 - 0.13 * k;
            if (d.y > top + 0.20) continue;
            float size = 3.6 - 1.1 * k;
            vec3 q = vec3(ground.x * size + t * (0.30 + 0.35 * k), d.y * size * 2.1, ground.y * size + 13.0 * k);
            float hill = noise3(vec3(q.x * 0.55, 1.0 + t * 0.2 + k * 5.0, q.z * 0.55));
            vec3 m = q * 1.25 + vec3(0.0, -t * 0.5, t * 0.3);
            float puff = billow(m);
            float puff2 = billow(m + vec3(SUN.x, 0.75, SUN.z) * 0.17);
            float body = hill * 1.25 - 0.52 - d.y / top * 0.62 + puff * 0.46;
            float mass = smoothstep(0.0, 0.050, body);
            float rim = mass * (1.0 - smoothstep(0.02, 0.16, body));
            float lump = sat(0.40 + (puff - puff2) * 1.7 + (puff - 0.45) * 0.55 + d.y * 0.9);
            vec3 bank = mix(shade * (1.10 - 0.1 * k), lit, lump * (0.50 + 0.45 * near));
            bank += rim * (Primary.rgb * 0.14 + vec3(1.0, 0.80, 0.5) * halo * 0.45);
            bank = mix(bank, Horizon.rgb, 0.85 - 0.85 * smoothstep(0.0, 0.17 + 0.05 * (1.0 - k), d.y));
            float veil2 = smoothstep(0.0, 0.22, d.y);
            bank *= mix(vec3(1.0), vec3(1.06, 0.955, 0.93), 4.0 * veil2 * (1.0 - veil2));
            col = mix(col, bank, mass * 0.92 * power);
        }
        // warm air in front of everything close to the sun
        col += power * Primary.rgb * exp(-(1.0 - toSun) * 22.0) * 0.10;
        // soft shoulder so the glow stays gold and never clips to lemon
        vec2 over = max(col.gb - vec2(0.80, 0.50), 0.0);
        col.gb = min(col.gb, vec2(0.80, 0.50)) + vec2(0.17, 0.40) * over / (over + vec2(0.17, 0.40));
    }
    finish(col, d);
}
