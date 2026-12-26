#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Hyperspace: the jump to light speed. Stars stretched into long fine lines of light rush out of one bright point, past you on every
// side and together again far behind you, with the silky light of a tunnel between them.

const vec3 WAY = vec3(0.719846, 0.342020, 0.604023);

vec3 gLight;

// One distance of stars. A star keeps its place in space: what is far ahead of us now (ct = cotangent of the angle to our way, times
// its distance) shrinks as we fly, so ct * distance + flown stays the same for it and can count the cells that hold the stars.
// s = sine of the angle, turn = 0..1 around our way, lanes = how many lines fit around it, reach = distance in lengths of a cell,
// run = cells that pass in a second
void lines(float s, float ct, float turn, float t, float lanes, float reach, float run, float size, float shine) {
    float wide = s * TAU / lanes;
    float fade = smoothstep(0.004, 0.011, wide);
    if (fade <= 0.0) return;
    float x = turn * lanes;
    float lane = floor(x);
    float off = x - lane - 0.5;
    lane = mod(lane, lanes) + 1.0;
    vec3 own = hash33(vec3(lane, lanes, 5.0));
    float a = reach * (0.75 + 0.50 * own.x);
    // near the bright point the cells get too short to be seen, there the lines fade away
    float cell = s * s / a;
    fade *= smoothstep(0.015, 0.050, cell);
    if (fade <= 0.0) return;
    // the cells repeat after 97, so the time can start again there and stays exact however long you play
    float u = ct * a + mod(t * run, 97.0) + own.y * 97.0;
    float id = floor(u);
    vec3 rnd = hash33(vec3(lane, mod(id, 97.0) + 3.0, lanes + 9.0));
    if (rnd.x > 0.54) return;

    // along = way from the head in radians, toward the bright point; y = way to the side
    float f = u - id - 0.07;
    float along = f * cell;
    float y = (off - 0.40 * (own.z - 0.5)) * wide;
    float thin = (0.0011 + 0.0018 * s) * size;
    float k = sat(f / (0.34 + 0.56 * rnd.z));
    float body = smoothstep(-min(0.0030, 0.06 * cell), 0.0, along) * pow(1.0 - k, 1.3) * (0.50 + 0.50 * exp(-k * 4.5));
    float line = exp(-y * y / (thin * thin)) + 0.10 * exp(-y * y / (thin * thin * 14.0));
    // the faster a star flies past, the longer its head, so it glides and does not jump from picture to picture
    float head = exp(-(along * along * mix(0.50, 0.08, s) + y * y) / (thin * thin * 2.4)) * smoothstep(-0.07, -0.03, f);

    // white heads, blue lines, violet tails, now and then a rose or a pale gold one
    float pick = fract(rnd.y * 13.7 + own.z * 5.3);
    vec3 tint = pick < 0.72 ? Primary.rgb : pick < 0.90 ? mix(Secondary.rgb, vec3(1.0), 0.30) : pick < 0.96 ? vec3(1.0, 0.58, 0.74) : vec3(1.0, 0.83, 0.56);
    vec3 col = mix(vec3(1.0), tint, smoothstep(0.0, 0.10, k));
    col = mix(col, mix(tint, Secondary.rgb, 0.75), smoothstep(0.10, 0.75, k));
    float power = (0.18 + 0.82 * rnd.y * rnd.y) * shine * fade * (1.0 - smoothstep(0.34, 0.50, abs(off)));
    gLight += power * (col * line * body + mix(vec3(1.0), tint, 0.25) * head * 0.85);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.8;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.027, 0.043, 0.172), vec3(0.008, 0.012, 0.055));

    if (d.y > -0.08 && power > 0.0) {
        // real darkness between the lines
        vec3 sky = col * mix(1.0, 0.60, smoothstep(0.04, 0.36, d.y));
        vec3 right = normalize(vec3(-WAY.z, 0.0, WAY.x));
        // away = angle to our way, e = direction around it (a unit vector, so nothing made from it has a seam)
        float c = dot(d, WAY);
        vec2 e = vec2(dot(d, right) + 0.0000001, dot(d, cross(right, WAY)));
        float s = max(length(e), 0.0001);
        e /= s;
        float ct = c / s;
        float away = atan(s, c);
        float turn = atan(e.y, e.x) / TAU + 0.5;
        gLight = vec3(0.0);

        // the light of the tunnel: long silky veils that stream outward, with fine threads in them
        float flow = ct * 0.50 + t * 0.48;
        float v1 = noise3(vec3(e * 2.6 + 9.0, flow * 0.7));
        float v2 = noise3(vec3(e * 7.0 + 30.0, flow * 1.1 + 40.0));
        float v3 = noise3(vec3(e * 17.0 + 70.0, flow * 1.5 + 90.0));
        float v4 = noise3(vec3(e * 41.0 + 130.0, flow * 1.9 + 150.0));
        float hold = smoothstep(0.05, 0.24, s);
        float silk = mix(0.52, v1 * 0.38 + v2 * 0.30 + v3 * 0.20 + v4 * 0.12, hold);
        float veil = smoothstep(0.36, 0.74, silk) * exp(-(1.0 - c) * 2.5);
        float ridge = 1.0 - abs(v3 * 2.0 - 1.0);
        float hair = 1.0 - abs(v4 * 2.0 - 1.0);
        float thread = (ridge * ridge * ridge * ridge * 0.6 + hair * hair * hair * hair * 0.4) * hold;
        vec3 violet = Secondary.rgb * vec3(0.62, 0.48, 0.95);
        vec3 blue = Primary.rgb * vec3(0.46, 0.70, 1.0);
        vec3 hue = mix(violet, blue, sat(mix(0.5, v2, hold) * 1.5 - 0.40 + 0.55 * exp(-away * 4.0)));
        gLight += hue * veil * (0.30 + 0.42 * thread);

        // the lines, from far to near
        lines(s, ct, turn, t, 181.0, 1.20, 1.38, 0.90, 0.50);
        lines(s, ct, turn, t, 139.0, 1.00, 1.28, 0.95, 0.64);
        lines(s, ct, turn, t, 103.0, 0.82, 1.19, 1.00, 0.80);
        lines(s, ct, turn, t, 71.0, 0.66, 1.08, 1.12, 0.92);
        lines(s, ct, turn, t, 46.0, 0.52, 0.97, 1.28, 1.00);
        lines(s, ct, turn, t, 23.0, 0.40, 0.84, 1.55, 1.00);

        // the bright point we fly to, with faint long rays
        if (away < 1.2) {
            float ray = noise3(vec3(e * 9.0 + 200.0, t * 0.16)) * 0.6 + noise3(vec3(e * 23.0 + 90.0, 60.0 - t * 0.22)) * 0.4;
            ray = smoothstep(0.42, 0.82, ray) * smoothstep(0.0, 0.05, away);
            gLight += mix(Primary.rgb, vec3(1.0), 0.35) * ray * exp(-away * 6.2) * 0.62 * (1.0 - smoothstep(0.8, 1.2, away));
            gLight += vec3(1.0) * exp(-away * away * 6500.0) * 1.5 + mix(Primary.rgb, vec3(1.0), 0.45) * exp(-away * 30.0) * 0.75 + blue * exp(-away * 7.5) * 0.24;
        }
        // far behind you everything runs together in a dark violet haze
        gLight += Secondary.rgb * vec3(0.50, 0.32, 0.72) * exp(-(1.0 + c) * 2.4) * 0.26;

        gLight = 1.0 - exp(-gLight * 1.3);
        sky += gLight * (1.0 - sky);
        sky = mix(sky, Horizon.rgb, 0.80 * exp(-max(d.y, 0.0) * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
