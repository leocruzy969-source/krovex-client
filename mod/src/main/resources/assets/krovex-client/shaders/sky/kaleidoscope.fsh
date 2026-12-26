#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Kaleidoscope: a handful of cut glass between the mirrors of an icosahedron makes a whole sky of rosettes with five and with three points.
// Their petals change places, open and close, so the rosettes bloom into each other. The mirrors work in 3D: no seam and no pole.

// how the mirrors stand: a great rosette with five points in front, one of the small stars straight up
const mat3 PLACE = mat3(0.0215, 0.9997, 0.0208, -0.6947, 0.0, 0.7194, 0.7191, -0.0299, 0.6944);
const vec3 MIRROR = vec3(-0.5, -0.8090170, 0.3090170);
const float FIFTH = 0.3141593;

// the picture so far, where the light on the cut edges comes from, how much light shines through from behind
vec3 gSky;
vec2 gLamp;
float gBack;

// v as seen from a piece that points in the direction a and has its middle r away: x = across, y = along
vec2 at(vec2 v, float a, float r) {
    float c = cos(a);
    float s = sin(a);
    return vec2(v.y * c - v.x * s, v.x * c + v.y * s - r);
}

// the outlines. x = distance to the edge (below 0 inside), yz = which way that edge looks
vec3 leaf(vec2 q, vec2 size) {
    float c = 0.5 * (size.y * size.y / size.x - size.x);
    vec2 v = vec2(abs(q.x) + c, q.y);
    float l = length(v);
    vec2 tip = vec2(abs(q.x), abs(q.y) - size.y);
    float s = tip.y * c > tip.x * size.y ? length(tip) : l - c - size.x;
    return vec3(s, v.x / l * (q.x < 0.0 ? -1.0 : 1.0), v.y / l);
}

vec3 kite(vec2 q, vec2 size) {
    vec2 a = abs(q);
    vec2 n = size.yx / length(size);
    float s = dot(a, n) - n.x * size.x;
    if (s > 0.0) {
        vec2 side = vec2(-0.5, 0.5) * size;
        a -= 0.5 * size;
        s = length(a - side * clamp(dot(a, side) / dot(side, side), -1.0, 1.0));
    }
    return vec3(s, n.x * (q.x < 0.0 ? -1.0 : 1.0), n.y * (q.y < 0.0 ? -1.0 : 1.0));
}

vec3 bead(vec2 q, float r) {
    return vec3(length(q) - r, q / r);
}

// a shape with straight sides: r = from the middle to a side
vec3 corners(vec2 q, float r, float count, float turn) {
    float a = turn + floor((atan(q.y, q.x + 0.000001) - turn) * count / TAU + 0.5) * TAU / count;
    vec2 n = vec2(cos(a), sin(a));
    float s = dot(q, n) - r;
    if (s > 0.0) s = length(vec2(s, max(abs(q.x * n.y - q.y * n.x) - r * tan(0.5 * TAU / count), 0.0)));
    return vec3(s, n);
}

// a fine line where x is 0
float thin(float x) {
    x *= 530.0;
    return exp(-x * x);
}

// lays one piece of glass on the picture. p = outline, cut = width of its ground edge, dense = how little of the glass behind is seen
void pane(vec3 p, float cut, vec3 tint, float light, float dense) {
    if (p.x > 0.05) return;
    float off = max(p.x, 0.0);
    float glow = 1.0 - off * 20.0;
    float facet = sat(0.5 + 0.5 * dot(p.yz, gLamp));
    // a soft shadow and a breath of its own colour around it
    gSky *= 1.0 - 0.5 * dense * exp(-off * 110.0);
    gSky += tint * (0.12 * dense * glow * glow * gBack) * (1.0 - gSky);
    // the glass: deeper in colour on the side away from the lamp, the ground edge catches the light
    float edge = smoothstep(-cut - 0.0010, -cut + 0.0010, p.x);
    vec3 glass = tint * mix(tint, vec3(1.0), 0.35 + 0.65 * facet);
    glass *= mix(light * (0.70 + 0.60 * facet), 0.16 + 1.05 * facet * facet, edge) * gBack;
    gSky = mix(gSky, glass, (1.0 - smoothstep(-0.0009, 0.0009, p.x)) * mix(dense, 1.0, edge * 0.6));
    // and a fine bright line all around
    gSky = mix(gSky, mix(tint, vec3(1.0), 0.55) * (0.30 + 0.70 * gBack), thin(p.x + 0.0018) * dense * (0.35 + 0.65 * facet));
}

// a pointed petal, its colour runs from foot to tip. size = half width, half length. Gives back the distance to its edge
float petal(vec2 q, vec2 size, vec3 foot, vec3 tip, float light, float dense) {
    vec3 p = leaf(q, size);
    if (p.x > 0.05) return p.x;
    float y = clamp(q.y / size.y, -1.0, 1.0);
    float x = q.x / (size.x * (1.05 - y * y));
    // fine veins and one long soft highlight, they run together at both ends
    float vein = noise2(vec2(x * 4.0 + size.x * 900.0, q.y * 8.0));
    float shine = x - gLamp.x * 0.5;
    light *= (0.975 + 0.275 * y) * (0.84 + 0.32 * vein) + 0.40 * exp(-shine * shine * 26.0) * (1.0 - y * y);
    vec3 tint = mix(foot, tip, 0.5 + 0.5 * y);
    pane(p, 0.0100, tint, light, dense);
    // a second line, cut into the glass
    gSky = mix(gSky, mix(tint, vec3(1.0), 0.40) * gBack, thin(p.x + 0.30 * size.x) * 0.26);
    return p.x;
}

// a small star of light with four rays
float spark(vec2 q) {
    float far = dot(q, q);
    if (far > 0.0016) return 0.0;
    return exp(-far * 250000.0) + 0.5 * (exp(-q.x * q.x * 420000.0 - abs(q.y) * 130.0) + exp(-q.y * q.y * 420000.0 - abs(q.x) * 130.0));
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.5;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.141, 0.063, 0.322), vec3(0.071, 0.027, 0.180));

    if (d.y > -0.08 && power > 0.0) {
        // the mirrors fold every direction into one small triangle
        vec3 p = d * PLACE;
        for (int i = 0; i < 5; i++) {
            p.xy = abs(p.xy);
            p -= 2.0 * min(0.0, dot(p, MIRROR)) * MIRROR;
        }
        // a flat map around each of its corners, in radians: where five, three and two mirrors cross
        vec2 e = vec2(dot(p, vec3(-0.8506508, 0.0, 0.5257311)), p.y) * 2.0 / (1.0 + dot(p, vec3(0.5257311, 0.0, 0.8506508)));
        vec2 f = vec2(dot(p, vec3(0.0, -0.9341724, 0.3568221)), p.x) * 2.0 / (1.0 + dot(p, vec3(0.0, 0.3568221, 0.9341724)));
        vec2 g = p.xy * 2.0 / (1.0 + p.z);
        float r5 = length(e);
        float r3 = length(f);

        // one mood at a time: the colours wander with the minutes and are a little different on every side of the sky
        float w = dot(d, vec3(0.70, 0.25, 0.67));
        vec3 violet = min(Primary.rgb * vec3(0.55, 0.45, 1.40), 1.0);
        vec3 navy = Secondary.rgb * vec3(0.30, 0.13, 0.62);
        vec3 rose = mix(Primary.rgb, violet, 0.28 + 0.27 * sin(t * 0.105 + 1.3 * w - 0.28));
        vec3 aqua = mix(Secondary.rgb, Secondary.rgb * vec3(0.65, 0.36, 1.08), 0.28 + 0.27 * sin(t * 0.082 + 1.6 * w));
        vec3 gold = mix(vec3(1.0, 0.74, 0.28), mix(Primary.rgb, vec3(1.0), 0.35), 0.25 + 0.25 * sin(t * 0.067 - 1.1 * w + 3.25));

        // light behind the glass, strongest in the rosettes; a slow wave of it wanders over the sky
        gBack = 0.50 + 0.52 * exp(-r5 * r5 * 8.0) + 0.30 * exp(-r3 * r3 * 28.0);
        gBack *= 0.85 + 0.19 * sin(dot(d, vec3(1.9, 1.1, 1.6)) - t * 0.15 + 2.9);

        // dark glass at the back, thin lines of light on it: a frame of pentagons and triangles, a circle in each
        vec2 drift = g - vec2(0.21 + 0.12 * sin(t * 0.06), 0.12 + 0.08 * cos(t * 0.05));
        gSky = col * 0.50 + violet * (0.07 * exp(-dot(drift, drift) * 40.0) + 0.09 * exp(-r5 * r5 * 9.0));
        float frame = thin(dot(p, vec3(-0.8506508, 0.5257311, 0.0))) * 0.42 + thin(r5 - 0.425) * 0.34 + thin(r3 - 0.166) * 0.30;
        gSky = mix(gSky, gold, frame * gBack);
        // tiny points glitter in the dark and drift along with the pieces
        float wink = dot(d, vec3(23.0, 17.0, -19.0));
        vec2 spot = (g + 0.03 * vec2(sin(t * 0.07), cos(t * 0.09))) * 34.0;
        vec2 cell = floor(spot);
        vec3 rnd = hash33(vec3(cell + 5.0, 7.0));
        spot -= cell + 0.25 + 0.5 * rnd.xy;
        float glint = rnd.z * rnd.z * (0.55 + 0.45 * sin(t * (0.5 + rnd.x) + rnd.y * 40.0 + wink * 0.3));
        gSky += mix(gold, aqua, step(0.5, rnd.x)) * (0.75 * glint * exp(-dot(spot, spot) * 330.0) * gBack);

        // the dance: two sets of petals swap places while the beads cross over from gap to gap
        float c1 = cos(t * 0.07 - 1.96);
        float s1 = sin(t * 0.07 - 1.96);
        float c2 = cos(t * 0.09 - 3.42);
        float lean = FIFTH + 1.2 * sin(t * 0.12);
        vec2 lamp = vec2(cos(lean), sin(lean));
        vec3 light = vec3(0.0);

        // the rosettes with five points
        if (r5 < 0.50) {
            gLamp = lamp;
            pane(corners(e, 0.33, 5.0, t * 0.02), 0.0120, navy, 0.62, 0.45);

            // big petals, engraved like a feather, with a row of gold grains
            float tip = 0.40 + 0.045 * c1 * c1;
            vec2 q = at(e, FIFTH + FIFTH * c1, 0.5 * tip + 0.030);
            float reach = 0.5 * tip - 0.030;
            gLamp = normalize(vec2(-c1, 0.5));
            float s = petal(q, vec2(0.078, reach), violet * 0.7, rose, 0.66, 0.80);
            float fan = (fract((q.y - abs(q.x) * 0.9) / 0.022 + 0.5) - 0.5) * 0.01635;
            gSky = mix(gSky, mix(rose, vec3(1.0), 0.40) * gBack, thin(fan) * 0.17 * smoothstep(-0.026, -0.034, s));
            float k = floor(q.y / 0.022 + 0.5) * 0.022;
            float grain = 1.0 - smoothstep(0.0020, 0.0042, length(vec2(q.x, q.y - k)));
            gSky = mix(gSky, gold * (0.4 + 0.6 * gBack), grain * 0.75 * smoothstep(-0.085, -0.060, k) * smoothstep(reach - 0.030, reach - 0.055, k));
            light += spark(q - vec2(0.0, reach)) * pow(0.5 + 0.5 * sin(t * 0.9 + wink), 4.0);

            tip = 0.355 + 0.020 * c1 * c1;
            gLamp = normalize(vec2(c1, 0.5));
            petal(at(e, FIFTH - FIFTH * c1, 0.5 * tip + 0.029), vec2(0.060, 0.5 * tip - 0.029), navy, aqua, 0.70, 0.80);

            // threads with a gold bead at the end
            float a = FIFTH + 0.30 * s1;
            float r = 0.315 + 0.010 * sin(t * 0.2);
            q = at(e, a, 0.0);
            gSky = mix(gSky, gold, thin(q.x) * 0.55 * gBack * smoothstep(0.055, 0.075, q.y) * (1.0 - smoothstep(r - 0.004, r, q.y)));
            gLamp = lamp;
            q = e - r * vec2(cos(a), sin(a));
            pane(bead(q, 0.024), 0.0070, gold, 0.72, 0.90);
            q -= lamp * 0.010;
            light += 0.7 * exp(-dot(q, q) * 45000.0);

            // a string of pearls
            a = (floor(atan(e.y, e.x + 0.000001) / 0.2094395) + 0.5) * 0.2094395;
            gSky = mix(gSky, gold, thin(r5 - 0.262) * 0.35 * gBack);
            pane(bead(e - 0.262 * vec2(cos(a), sin(a)), 0.0062), 0.0025, mix(gold, vec3(1.0), 0.45), 1.0, 0.92);

            // small petals and kites, then the star in the middle
            gLamp = normalize(vec2(-c2, 0.5));
            petal(at(e, FIFTH + FIFTH * c2, 0.1365), vec2(0.034, 0.0885), rose, gold, 0.66, 0.84);
            gLamp = normalize(vec2(c2, 0.5));
            pane(kite(at(e, FIFTH - FIFTH * c2, 0.1195), vec2(0.024, 0.0655)), 0.0080, aqua, 0.80, 0.88);
            gSky = mix(gSky, gold, thin(r5 - 0.054) * 0.75 * gBack);
            gLamp = lamp;
            pane(corners(e, 0.034, 5.0, -t * 0.045), 0.0090, mix(gold, vec3(1.0), 0.35), 0.80, 0.94);
            light += gold * (0.22 * exp(-r5 * 17.0)) + 0.6 * exp(-r5 * r5 * 9000.0);
        }

        // the rosettes with three points
        if (r3 < 0.27) {
            gLamp = lamp;
            pane(corners(f, 0.10, 3.0, -t * 0.024), 0.0120, violet * 0.6, 0.60, 0.55);
            vec2 q = at(f, 0.5235988 - 0.5235988 * c1, 0.1155);
            gLamp = normalize(vec2(c1, 0.5));
            petal(q, vec2(0.040, 0.0895), navy, aqua, 0.74, 0.80);
            light += spark(q - vec2(0.0, 0.0895)) * pow(0.5 + 0.5 * sin(t * 0.8 + wink + 2.0), 4.0);
            gLamp = lamp;
            pane(corners(f, 0.027, 3.0, t * 0.05), 0.0080, gold, 0.95, 0.92);
        }

        // stars with four points where the frames cross, their arms swap places in the same dance
        if (dot(g, g) < 0.037) {
            gLamp = normalize(vec2(-c1, 0.5));
            pane(kite(at(g, 0.7853982 + 0.7853982 * c1, 0.0), vec2(0.026, 0.100)), 0.0080, rose, 0.78, 0.85);
            gLamp = normalize(vec2(c1, 0.5));
            vec2 q = at(g, 0.7853982 - 0.7853982 * c1, 0.0);
            pane(kite(q, vec2(0.017, 0.135)), 0.0060, gold, 0.85, 0.88);
            light += spark(vec2(q.x, abs(q.y) - 0.135)) * pow(0.5 + 0.5 * sin(t * 0.7 + wink + 4.0), 4.0);
            pane(bead(g, 0.013), 0.0050, mix(aqua, vec3(1.0), 0.40), 1.0, 0.92);
        }

        // one lonely splinter in the free corner
        gLamp = lamp;
        pane(corners(g - vec2(0.140 + 0.026 * sin(t * 0.10), 0.150 + 0.022 * sin(t * 0.077 + 1.2)), 0.021, 3.0, t * 0.07), 0.0070, mix(aqua, violet, 0.5), 0.80, 0.82);

        gSky += (1.0 - exp(-light * 1.3)) * (1.0 - clamp(gSky, 0.0, 1.0)) * (0.4 + 0.6 * gBack);

        // violet haze on the ground
        gSky = mix(gSky, Horizon.rgb, 0.90 * exp(-max(d.y, 0.0) * 7.5));
        col = mix(col, gSky, power);
    }
    finish(col, d);
}
