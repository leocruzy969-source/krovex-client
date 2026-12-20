#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Rainfall: layered rain clouds in perspective, pale light low down, distant veils and thin rain at three depths.

float lumps(vec3 p) {
    float a = abs(noise3(p) * 2.0 - 1.0);
    float b = abs(noise3(TURN * p * 2.1 + 3.0) * 2.0 - 1.0);
    float c = abs(noise3(TURN * p * 4.4 + 9.0) * 2.0 - 1.0);
    return a * 0.55 + b * 0.30 + c * 0.15;
}

// thin falling drops on a tall cylinder; columns = how many around you
float drops(float around, float tall, float columns, float speed, float seed) {
    float x = around * columns;
    float column = floor(x);
    float r = hash2(vec2(column, seed));
    float y = tall * columns * 0.026 + Clock.x * speed * (0.85 + 0.3 * r) + r * 37.0;
    float row = floor(y);
    float k = hash2(vec2(column + seed * 7.0, mod(row, 4096.0)));
    if (k > 0.50) return 0.0;
    float fx = abs(fract(x) - 0.2 - 0.6 * fract(k * 37.0));
    float fy = fract(y);
    float tail = smoothstep(0.05, 0.16, fy) * (1.0 - smoothstep(0.16, 0.55 + 0.6 * k, fy));
    return (1.0 - smoothstep(0.02, 0.085, fx)) * tail;
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x * 0.03;
    vec3 pale = Horizon.rgb * 1.12 + 0.02;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.190, 0.235, 0.315), vec3(0.095, 0.120, 0.170));

    if (d.y > -0.08 && power > 0.0) {
        float up = max(d.y, 0.0);
        vec3 dark = mix(Secondary.rgb, vec3(0.12, 0.15, 0.20), 0.45);
        vec3 bright = mix(Primary.rgb, Horizon.rgb, 0.42);

        // shelves of cloud, the nearest (highest) first; each one hangs in front of the next
        float left = 1.0;
        vec3 sum = vec3(0.0);
        for (int i = 0; i < 5; i++) {
            float k = float(i);
            float edge = 0.74 - 0.170 * k + 0.004 * k * k;
            float size = 1.9 + 0.75 * k;
            vec3 q = vec3(d.x, d.y * (1.15 + 0.22 * k), d.z) * size + vec3(t * (1.9 - 0.2 * k), k * 7.3, t * (0.9 - 0.1 * k));
            float swell = noise3(q * 0.8 + vec3(3.0, t * 0.7, 0.0)) * 0.65 + noise3(q * 1.7 + 8.0) * 0.35;
            float guess = up - edge + (swell - 0.5) * (0.62 - 0.08 * k) + (noise3(d * 1.5 + vec3(k * 4.7, t * 0.5, 2.0)) - 0.5) * (0.75 - 0.13 * k);
            if (guess < -0.13) continue;
            vec3 m = q * (2.75 - 0.27 * k) + vec3(0.0, t * 1.2, swell * 0.8);
            float h = lumps(m);
            float body = guess + (h - 0.40) * (0.21 - 0.022 * k);
            float cover = smoothstep(0.0, 0.085 - 0.015 * k, body);
            if (cover <= 0.0) continue;
            float h2 = lumps(m + vec3(0.13, -0.17, 0.10));
            float light = 0.43 + (h - h2) * 0.95 + (h - 0.42) * 0.50;
            light += 0.15 * (1.0 - smoothstep(0.0, 0.09, body)) - 0.16 * smoothstep(0.02, 0.10, body) * (1.0 - smoothstep(0.10, 0.36, body));
            light += (swell - 0.5) * 0.45;
            light = (light - 0.45) * 1.5;
            light = 0.47 + 0.56 * light / (1.0 + abs(light));
            vec3 cloud = mix(dark, bright, sat(light));
            float mist = 0.10 + 0.155 * k;
            cloud = mix(cloud, pale, mist * (1.0 - smoothstep(0.10, 0.60, up)) + 0.30 * (1.0 - smoothstep(0.02, 0.20, up)));
            sum += left * cover * cloud;
            left *= 1.0 - cover;
            if (left < 0.02) break;
        }
        vec3 behind = mix(pale, bright * 0.95, 0.35);
        sum += left * behind;
        col = mix(col, sum, smoothstep(0.0, 0.10, up) * power);

        // pale light under the clouds
        col = mix(col, pale, exp(-up * 11.0) * 0.50 * power);

        // distant veils of rain
        vec2 ground = d.xz / max(length(d.xz), 0.1);
        if (up < 0.6) {
            float lean = up * 0.80;
            vec3 v = vec3(ground.x * 2.6 + lean + t, up * 0.7, ground.y * 2.6 + t * 0.6);
            float veil = smoothstep(0.34, 0.86, noise3(v) * 0.75 + noise3(v * 2.3 + 4.0) * 0.25);
            float strands = noise3(vec3((ground.x + lean * 0.3) * 24.0 + t * 5.0, up * 2.2 + t * 9.0, ground.y * 24.0));
            veil *= (0.60 + 0.55 * strands) * (1.0 - smoothstep(0.12, 0.50, up)) * smoothstep(-0.02, 0.08, up);
            col = mix(col, mix(dark * 1.25, Horizon.rgb, 0.40), veil * 0.50 * power);
        }

        // rain close to you; gone before it could gather overhead
        if (d.y < 0.62) {
            float flatLen = max(length(d.xz), 0.05);
            float around = atan(d.z, d.x) / TAU + 0.5;
            float tall = log((1.0 + d.y) / flatLen);
            float rain = drops(around, tall, 170.0, 1.5, 1.0) * 0.24 * (1.0 - smoothstep(0.22, 0.52, d.y));
            rain += drops(around, tall, 330.0, 1.7, 2.0) * 0.20 * (1.0 - smoothstep(0.26, 0.56, d.y));
            rain += drops(around, tall, 600.0, 1.9, 3.0) * 0.16 * (1.0 - smoothstep(0.30, 0.62, d.y));
            col = mix(col, Primary.rgb, rain * smoothstep(-0.06, 0.06, d.y) * power);
        }
        // straight up the drops come at you: short dashes spread evenly
        if (d.y > 0.45) {
            vec2 c = d.xz / d.y * 34.0;
            vec2 cell = floor(c);
            float r = hash2(cell + 3.0);
            float life = fract(Clock.x * 0.9 + r * 9.0);
            float turn = floor(Clock.x * 0.9 + r * 9.0);
            vec2 spot = 0.3 + 0.4 * vec2(hash2(cell + mod(turn, 512.0)), hash2(cell.yx + 41.0 + mod(turn, 512.0)));
            vec2 o = fract(c) - spot;
            vec2 out2 = (cell + 0.5) / max(length(cell + 0.5), 0.5);
            float reach = 0.05 + 0.10 * life;
            float along = dot(o, out2);
            o -= out2 * clamp(along, -reach, reach);
            float dash = (1.0 - smoothstep(0.015, 0.05, length(o))) * sin(life * 3.14159) * step(r, 0.45);
            col = mix(col, Primary.rgb, dash * 0.26 * smoothstep(0.45, 0.72, d.y) * power);
        }
    }
    finish(col, d);
}
