#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Starry Swirls: a living oil painting of a windy night. Every brush stroke is a real one with its own paint and thick edges. They all
// follow one great stream that curls into whirls, rings round glowing stars and runs past a golden crescent moon above low blue hills.

// the strokes are laid out on a cube turned by GRID: how many along one side, how far apart (radians), where the lamp of the painter stands
const float CELLS = 66.0;
const float CELL = 0.0214;
const mat3 GRID = mat3(-0.7823, 0.3932, 0.4833, -0.0051, 0.7717, -0.6361, 0.6230, 0.5000, 0.6016);
const vec3 LAMP = vec3(0.2496, 0.6489, -0.7188);

// the stream: a wind along the horizon that three long waves lift and lower ...
const vec3 WIND = vec3(-0.328, 1.0, -0.230);
const vec3 WAVE1 = vec3(2.9, -0.6, -3.4);
const vec3 WAVE2 = vec3(-5.6, 1.5, -4.9);
const vec3 WAVE3 = vec3(7.5, 3.0, 9.5);
const vec3 HIGH = vec3(0.110, 0.050, 0.020);
// ... and whirls: xyz = middle, w = size, its sign says which way round. The first two are the great pair, the third lies round the moon
const int WHIRLS = 14;
const vec4 WHIRL[WHIRLS] = vec4[WHIRLS](
    vec4(0.7603, 0.4617, 0.4568, -0.135), vec4(0.5619, 0.5299, 0.6352, 0.088), vec4(0.3036, 0.6293, 0.7153, -0.130), vec4(-0.3736, 0.2924, 0.8803, -0.100),
    vec4(-0.5868, 0.6428, 0.4924, 0.110), vec4(-0.9059, 0.3584, 0.2258, -0.100), vec4(-0.6571, 0.6947, -0.2925, 0.115), vec4(-0.7136, 0.3256, -0.6203, -0.105),
    vec4(-0.1418, 0.7314, -0.6671, 0.100), vec4(0.1825, 0.2924, -0.9387, -0.110), vec4(0.5099, 0.6293, -0.5865, 0.110), vec4(0.8997, 0.2419, -0.3635, -0.085),
    vec4(-0.3177, 0.9272, -0.1985, 0.170), vec4(0.2676, 0.9511, 0.1545, -0.130)
);
// the moon and the stars: xyz = place, w = how far their rings reach, its sign says which way round
const int STARS = 17;
const vec4 STAR[STARS] = vec4[STARS](
    vec4(0.3036, 0.6293, 0.7153, -0.170), vec4(0.9721, 0.2250, 0.0680, 0.080), vec4(0.7731, 0.6088, 0.1785, -0.066), vec4(0.5133, 0.7660, 0.3868, 0.072),
    vec4(0.4938, 0.2840, 0.8219, -0.062), vec4(0.8138, 0.5446, -0.2029, 0.060), vec4(0.0976, 0.3584, 0.9285, 0.055), vec4(-0.2992, 0.6018, 0.7405, -0.075),
    vec4(-0.7178, 0.3090, 0.6240, 0.060), vec4(-0.6710, 0.7193, 0.1798, -0.070), vec4(-0.9164, 0.3584, -0.1781, 0.086), vec4(-0.4731, 0.7071, -0.5255, -0.064),
    vec4(-0.3171, 0.3746, -0.8713, 0.072), vec4(0.1698, 0.6561, -0.7354, 0.080), vec4(0.6364, 0.3090, -0.7068, -0.062), vec4(-0.0706, 0.9135, 0.4005, 0.066),
    vec4(0.3596, 0.8829, -0.3018, -0.060)
);

float gTime;
// the star that is nearest here; the whirls that are felt here, how many, and how many of them belong to the great pair
vec4 gStar;
vec4 gNear[4];
int gCount;
int gPair;
// how far all spirals have turned; how far the bands are wound up at one place, and whether that is in the great pair
vec2 gTurn;
vec2 gSpin;
float gGreat;

// xyz = slope of the stream, w = its height: strokes run along places of the same height, colours change across them.
// arms: also find out how far the bands of colour are wound up into a spiral here
vec4 stream(vec3 d, bool arms) {
    vec3 at = vec3(dot(d, WAVE1) - 1.8, dot(d, WAVE2) - 1.2, dot(d, WAVE3) + 0.3);
    vec3 c = cos(at) * HIGH;
    vec4 f = vec4(WIND + WAVE1 * c.x + WAVE2 * c.y + WAVE3 * c.z, dot(d, WIND) + dot(sin(at), HIGH));
    gSpin = vec2(1.0, 0.0);
    gGreat = 0.0;
    for (int i = 0; i < gCount; i++) {
        vec4 w = gNear[i];
        vec3 o = d - w.xyz;
        float x = dot(o, o) / (w.w * w.w);
        if (x > 7.0) continue;
        // a round hill or hollow; the wind dies down in it, so its middle stays where it is
        float e = exp(-x);
        float lift = 4.4 * w.w - dot(WIND, o);
        f.xyz -= e * (WIND + 2.0 * lift / (w.w * w.w) * o);
        f.w += e * lift;
        if (!arms || x > 2.6) continue;
        float inside = exp(-x * x * x * 0.35);
        vec2 z = vec2(d.z * w.x - d.x * w.z, (d.y - w.y * dot(d, w.xyz)) * -sign(w.w));
        z *= inversesqrt(dot(z, z) + 0.0000001);
        z = vec2(z.x * gTurn.x - z.y * gTurn.y, z.x * gTurn.y + z.y * gTurn.x);
        gSpin = mix(gSpin, vec2(gSpin.x * z.x - gSpin.y * z.y, gSpin.x * z.y + gSpin.y * z.x), inside);
        if (i < gPair) gGreat = max(gGreat, inside);
    }
    return f;
}

// top of the hills in the direction r along the ground, how steep it is there, and the nearer hills
float crest(vec2 r) {
    return 0.055 + 0.018 * sin(r.y * 3.5 - 1.6) + 0.012 * sin(r.x * 6.0 + r.y * 4.0 + 1.0) + 0.006 * sin(r.x * 13.0 - r.y * 9.0 + 2.0);
}

float steep(vec2 r) {
    return 0.063 * r.x * cos(r.y * 3.5 - 1.6) + 0.012 * (r.x * 4.0 - r.y * 6.0) * cos(r.x * 6.0 + r.y * 4.0 + 1.0)
        - 0.006 * (r.x * 9.0 + r.y * 13.0) * cos(r.x * 13.0 - r.y * 9.0 + 2.0);
}

float foothill(vec2 r) {
    return 0.030 + 0.010 * sin(r.y * 5.0 + r.x * 2.0 + 2.6) + 0.006 * sin(r.x * 11.0 - r.y * 6.0);
}

// which way the strokes run at d: with the stream, low down along the hills, round a star in circles
vec3 way(vec3 d) {
    vec3 g = stream(d, false).xyz;
    float level = max(length(d.xz), 0.05);
    float el = d.y / level;
    if (el < 0.22) {
        vec2 r = d.xz / level;
        vec3 rise = (vec3(0.0, 1.0, 0.0) - d * d.y) / level + vec3(r.y, 0.0, -r.x) * steep(r);
        g = mix(rise * 1.4, g, smoothstep(0.07, 0.22, el));
    }
    vec3 o = d - gStar.xyz;
    float far = length(o);
    float ring = 1.0 - smoothstep(0.90, 1.50, far / abs(gStar.w));
    g = mix(g, o * (sign(gStar.w) * -1.8 / max(far, 0.0005)), ring);
    // a little toward the middle as well: that makes spirals
    vec3 f = cross(d, g) + 0.11 * (g - d * dot(d, g));
    return f * inversesqrt(dot(f, f) + 0.0000001);
}

// the paint of one stroke: c = its middle, k = its own random number (below 0: the darker ground under all strokes)
vec3 paint(vec3 c, float k) {
    float k2 = fract(k * 7.7);
    vec4 f = stream(c, true);
    float level = max(length(c.xz), 0.05);
    vec2 ring = c.xz / level;
    float el = c.y / level;
    float over = el - crest(ring);
    // rivers of light and dark, every second one is the brighter one
    float at = 20.0 * (f.w - 0.10);
    float sway = at + 0.8 * sin(gTime * 0.03);
    float v = 0.5 + 0.5 * (cos(sway) * gSpin.x - sin(sway) * gSpin.y);
    v *= 0.56 + 0.42 * max(0.5 + 0.5 * cos(at * 0.5), gGreat);
    v *= 1.0 - 0.22 * smoothstep(0.55, 1.0, c.y);
    v += 0.30 * exp(-max(over, 0.0) * 13.0) + (k - 0.5) * 0.34;
    vec3 blue = Secondary.rgb;
    vec3 col = mix(blue * vec3(0.27, 0.26, 0.42), blue * vec3(0.54, 0.65, 0.78), smoothstep(0.02, 0.24, v));
    col = mix(col, blue, smoothstep(0.24, 0.46, v));
    col = mix(col, mix(blue, vec3(0.48, 0.74, 0.86), 0.60), smoothstep(0.46, 0.70, v));
    col = mix(col, mix(blue, vec3(0.88, 0.94, 0.84), 0.86), smoothstep(0.72, 0.98, v));
    // now and then a stroke of sea green, or a warm one in the brightest places
    col = mix(col, vec3(0.34, 0.62, 0.62), 0.50 * step(0.90, k2) * smoothstep(0.05, 0.50, v));
    col = mix(col, mix(Primary.rgb, vec3(0.92, 0.95, 0.86), 0.60), 0.60 * step(k2, 0.24) * smoothstep(0.72, 0.95, v));
    if (over < 0.0015) {
        vec3 hill = blue * mix(vec3(0.50, 0.47, 0.60), vec3(0.86, 0.76, 0.82), k);
        hill = mix(hill, blue * mix(vec3(0.28, 0.32, 0.40), vec3(0.52, 0.58, 0.56), k), smoothstep(0.0015, -0.0015, el - foothill(ring)));
        hill *= 1.0 - 0.45 * smoothstep(-0.014, -0.004, over);
        col = mix(hill, col, smoothstep(-0.0015, 0.0015, over));
    }
    // rings round the nearest star: gold, pale green, light blue. A stroke has either the paint of the star or that of the sky
    float r = length(c - gStar.xyz) / abs(gStar.w);
    if (gStar.w < -0.12) r = (r - 0.18) * 1.2;
    r += (k2 - 0.5) * 0.12;
    float share = (1.0 - smoothstep(0.72, 1.16, r)) * (0.70 + 0.30 * cos(max(r - 0.28, 0.0) * 19.0));
    vec3 shine = mix(vec3(1.0, 0.97, 0.80), Primary.rgb, smoothstep(0.14, 0.30, r));
    shine = mix(shine, mix(Primary.rgb, vec3(0.82, 0.95, 0.84), 0.74), smoothstep(0.34, 0.54, r));
    shine = mix(shine, mix(blue, vec3(0.70, 0.90, 0.92), 0.80), smoothstep(0.58, 0.84, r));
    return mix(col, shine, smoothstep(-0.10, 0.10, share - 0.12 - 0.78 * fract(k * 91.7)));
}

// all strokes that cross this place, one over the other. rgb = paint, w = light and shade of its surface (about 1)
vec4 strokes(vec3 d) {
    // the line of the stream through this place, taken as a piece of a circle: bend = 1 / its radius, hub = its middle
    vec3 along = way(d);
    vec3 side = cross(along, d);
    float bend = clamp(dot(side, way(d + along * 0.004)) * 250.0, -130.0, 130.0);
    if (abs(bend) < 0.05) bend = 0.05;
    float light = dot(side, LAMP);
    vec3 here = d * GRID;
    vec3 star = gStar.xyz * GRID;
    vec3 go0 = along * GRID;
    vec3 to0 = side * GRID;
    vec3 hub = here + to0 / bend;
    float reach = min(0.0505, 3.3 / abs(bend));
    float longest = min(0.036, 0.5 / abs(bend));

    // walk along that line from cell to cell (5 to 10 of them, more only in the tight middle of a whirl). Every cell holds the middle of one
    // stroke; the two on top are all that can be seen
    float s = -reach;
    vec3 last = vec3(-1.0);
    float z1 = -1.0;
    float z2 = -1.0;
    vec3 n1 = vec3(0.0);
    vec3 n2 = vec3(0.0);
    vec3 m1 = here;
    vec3 m2 = here;
    for (int i = 0; i < 18; i++) {
        if (s > reach) break;
        float turn = s * bend;
        vec3 p = here + (go0 * sin(turn) + to0 * (1.0 - cos(turn))) / bend;
        vec3 go = go0 * cos(turn) + to0 * sin(turn);
        // the side of the cube, the cell on it, and how far it is to the next one
        vec3 a = abs(p);
        vec3 m = p;
        vec3 h = go;
        float face = 4.0;
        if (a.x >= a.y && a.x >= a.z) { m = p.yzx; h = go.yzx; face = 0.0; }
        else if (a.y >= a.z) { m = p.xzy; h = go.xzy; face = 2.0; }
        float front = m.z > 0.0 ? 1.0 : -1.0;
        vec2 u = m.xy / abs(m.z);
        vec2 k = 1.0 / (1.0 + 0.4142 * abs(u));
        vec2 g = (u * k * 0.7071 + 0.5) * CELLS;
        vec2 rate = (h.xy - u * h.z * front) / abs(m.z) * k * k * 0.7071 * CELLS;
        vec2 ahead = step(0.0, rate);
        vec2 cell = floor(g);
        vec2 room = (ahead + cell - g) / (rate + (ahead * 2.0 - 1.0) * 0.0001);
        vec3 id = vec3(cell, face + 0.5 - 0.5 * front);
        float now = s;
        s += clamp(min(room.x, room.y) + 0.0002, 0.0005, longest);
        if (id == last) continue;
        last = id;
        // how high this stroke lies on the pile: one that lies under two others, or was met before, is left out
        vec3 rnd = hash33(vec3(cell + 3.0, id.z * 31.0 + 7.0));
        float z = fract(rnd.x * 13.3 + rnd.z * 7.1);
        if (z <= z2 || z == z1) continue;
        vec3 own = fract(rnd.yzx * 37.3 + rnd * 11.7);
        float fat = 0.36 + 0.12 * own.z;
        vec2 v = (cell + 0.5 + (own.xy - 0.5) * (1.0 - 1.8 * fat)) / CELLS * 2.0 - 1.0;
        v /= 1.4142 - 0.4142 * abs(v);
        // toward the edges of the cube the cells get narrower, and the strokes in them too: so none is ever cut
        vec2 slim = 1.0 + 0.4142 * abs(v);
        slim *= slim * inversesqrt((1.0 + v * v) * (1.0 + dot(v, v)));
        fat *= min(min(slim.x, slim.y), 1.0);
        vec3 mid = vec3(v, front);
        mid = normalize(face < 1.0 ? mid.zxy : face < 3.0 ? mid.xzy : mid);
        // it is painted, glides along the stream for a while and is painted over
        float life = fract(gTime / 24.0 + rnd.x);
        float grown = smoothstep(0.0, 0.18, life) * (1.0 - smoothstep(0.82, 1.0, life));
        float wide = CELL * fat * grown - 0.0012;
        float size = min(CELL * (1.25 + 0.75 * rnd.y), 0.8 * length(mid - star) + 0.004) * (0.4 + 0.6 * grown);
        // how far its middle lies ahead of us and to the side
        float x = dot(mid - p, go) + now + CELL * (life - 0.5);
        float y = (abs(1.0 / bend) - length(mid - hub)) * sign(bend);
        float off = length(vec2(max(abs(x) - max(size - wide, 0.0), 0.0), y)) - wide;
        if (off > 0.0015) continue;
        // hairs of the brush: fine furrows, and a torn end where it was lifted
        x /= -size;
        y = clamp(-y / max(wide, 0.0005), -1.0, 1.0);
        float hair = noise2(vec2(y * 1.7 + rnd.y * 97.0, x * 1.3 + rnd.z * 89.0));
        off += max(hair - 0.30, 0.0) * wide * 1.4 * smoothstep(0.1, 1.0, x);
        float cover = 1.0 - smoothstep(-0.0009, 0.0009, off);
        if (cover < 0.004) continue;
        // thick paint: the edge toward the lamp is bright, the other one dark
        y *= y * y;
        vec3 note = vec3(cover, 1.0 + 0.24 * y * light + 0.32 * (hair - 0.5) - 0.10 * y * y, rnd.z);
        if (z > z1) { z2 = z1; n2 = n1; m2 = m1; z1 = z; n1 = note; m1 = mid; }
        else { z2 = z; n2 = note; m2 = mid; }
    }
    vec3 col = vec3(0.0);
    if (max(n1.x, n2.x) < 0.99) col = paint(d, -0.6);
    if (n2.x > 0.0 && n1.x < 0.99) col = mix(col, paint(GRID * m2, n2.z) * n2.y, n2.x);
    if (n1.x > 0.0) col = mix(col, paint(GRID * m1, n1.z) * n1.y, n1.x);
    return vec4(col, mix(1.0, n1.y, n1.x * 0.8));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    gTime = Clock.x / 0.5;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.106, 0.247, 0.525), vec3(0.043, 0.102, 0.290));

    if (d.y > -0.08 && power > 0.0) {
        // what lies near enough to matter
        float near = 9999.0;
        gStar = STAR[0];
        for (int i = 0; i < STARS; i++) {
            vec3 o = d - STAR[i].xyz;
            float r = dot(o, o) / (STAR[i].w * STAR[i].w);
            if (r < near) { near = r; gStar = STAR[i]; }
        }
        near = sqrt(near);
        gCount = 0;
        gPair = 0;
        for (int i = 0; i < WHIRLS; i++) {
            vec3 o = d - WHIRL[i].xyz;
            float r = 2.65 * abs(WHIRL[i].w) + 0.075;
            if (dot(o, o) > r * r || gCount > 3) continue;
            gNear[gCount] = WHIRL[i];
            gCount++;
            if (i < 2) gPair = gCount;
        }
        gTurn = vec2(cos(gTime * 0.035 + 3.73), sin(gTime * 0.035 + 3.73));

        vec4 art = strokes(d);
        vec3 sky = art.rgb;

        // the thick bright middle of a star, or the crescent of the moon
        vec3 o = d - gStar.xyz;
        if (gStar.w < -0.12) {
            vec3 right = normalize(vec3(-gStar.z, 0.0, gStar.x));
            vec2 m = vec2(dot(o, right), dot(o, cross(right, gStar.xyz))) / 0.054;
            float edge = max(length(m) - 1.0, 0.80 - length(m - vec2(-0.38, 0.22))) + (art.w - 1.0) * 0.12;
            vec3 gold = mix(Primary.rgb, vec3(0.96, 0.52, 0.04), mix(0.42, 0.74, smoothstep(-0.16, 0.0, edge)));
            sky = mix(sky, gold * art.w, 1.0 - smoothstep(-0.03, 0.03, edge));
        } else {
            float r = near / 0.17 + (art.w - 1.0) * 0.5;
            sky = mix(sky, mix(vec3(1.0, 0.98, 0.86), Primary.rgb, smoothstep(0.35, 1.05, r)) * (0.5 + 0.5 * art.w), 1.0 - smoothstep(0.86, 1.12, r));
        }
        sky += Primary.rgb * (0.20 * exp(-near * near * 2.4)) * (1.0 - clamp(sky, 0.0, 1.0));

        // threads of the canvas, then the haze on the ground
        sky *= 0.98 + 0.04 * noise2((d * GRID).xy * 400.0 + 700.0);
        sky = mix(sky, Horizon.rgb, 0.90 * exp(-max(d.y, 0.0) * 30.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
