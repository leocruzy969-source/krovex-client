#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Even cells over the whole sky (a cube with bent faces), so every star is round and never cut. xy = place on the face -1..1, z = face
vec3 cube(vec3 d) {
    vec3 a = abs(d);
    vec3 q;
    if (a.x >= a.y && a.x >= a.z) q = vec3(d.y / a.x, d.z / a.x, d.x > 0.0 ? 0.0 : 1.0);
    else if (a.y >= a.z) q = vec3(d.x / a.y, d.z / a.y, d.y > 0.0 ? 2.0 : 3.0);
    else q = vec3(d.x / a.z, d.y / a.z, d.z > 0.0 ? 4.0 : 5.0);
    q.xy = atan(q.xy) * 1.2732395;
    return q;
}

vec3 uncube(vec3 q) {
    vec2 u = tan(q.xy * 0.7853982);
    float s = mod(q.z, 2.0) < 0.5 ? 1.0 : -1.0;
    return normalize(q.z < 1.5 ? vec3(s, u.x, u.y) : q.z < 3.5 ? vec3(u.x, s, u.y) : vec3(u.x, u.y, s));
}

vec3 starTint(float k) {
    vec3 c = mix(vec3(0.62, 0.77, 1.0), vec3(1.0, 0.98, 0.95), smoothstep(0.05, 0.50, k));
    return mix(c, vec3(1.0, 0.70, 0.44), smoothstep(0.62, 1.0, k));
}

// n = cells along a face, amount = share of cells with a star, size = radius in radians, steep = how few of them are bright
vec3 starDust(vec3 d, vec3 q, float n, float amount, float size, float steep, float twinkle) {
    vec2 cell = floor((q.xy * 0.5 + 0.5) * n);
    vec3 rnd = hash33(vec3(cell + 3.0, q.z * 31.0 + n));
    if (rnd.x > amount) return vec3(0.0);
    vec2 mid = (cell + 0.32 + 0.36 * vec2(fract(rnd.y * 71.7), fract(rnd.z * 93.1))) / n * 2.0 - 1.0;
    float off = length(d - uncube(vec3(mid, q.z)));
    float s = size * (0.80 + 0.55 * rnd.y * rnd.y);
    float shine = exp(-off * off / (s * s)) * (0.10 + 0.90 * pow(rnd.y, steep));
    shine *= 1.0 - twinkle * (0.5 + 0.5 * sin(Clock.x * (1.2 + 2.6 * rnd.z) + rnd.y * 40.0));
    return starTint(rnd.z) * shine;
}

// Star Atlas: an old precious star map comes alive overhead, gold leaf on midnight blue. The real constellations stand in their true places among
// the circles of the sky, the ring of the zodiac, a compass rose around the pole and an engraved moon and sun; light wanders along the lines.

// directions of the chart: pole of the sky, where 0h / 6h of right ascension lie on the equator, pole of the ecliptic and its northernmost point
const vec3 POLE = vec3(-0.3714, 0.8746, -0.3116);
const vec3 HOUR0 = vec3(-0.5596, 0.0570, 0.8268);
const vec3 HOUR6 = vec3(0.7409, 0.4814, 0.4683);
const vec3 ECLIPTIC = vec3(-0.6355, 0.6109, -0.4722);
const vec3 SOLSTICE = vec3(0.5320, 0.7897, 0.3056);
// the pole of the Milky Way, and free places for the moon and the sun
const vec3 GALAXY = vec3(0.1694, 0.2539, -0.9523);
const vec3 MOON = vec3(0.93439, 0.35021, -0.06534);
const vec3 SUN = vec3(-0.81047, 0.51504, -0.27907);

// gold leaf: x = its light, y = how much it covers the ground; and the glow around golden things
vec2 gLeaf;
float gHalo;
// the nearest line between two stars: distance, place along it, its length, a number of its own
vec4 gLine;
// the nearest star: direction and magnitude; and how near it is
vec4 gStar;
float gNear;

// a soft line: 1 in its middle, w = half its width
float stroke(float off, float w) {
    off /= w;
    return exp(-off * off);
}

// how far x is from the nearest multiple of s
float beside(float x, float s) { return abs(x - s * floor(x / s + 0.5)); }

// lays gold over what is there
void gild(float cover, float light) { gLeaf = gLeaf * (1.0 - cover) + vec2(light, 1.0) * cover; }

// n slender points around a middle, from radius a to radius b, each with a light and a dark half; sway bends them like flames
void rays(float r, float angle, float n, float a, float b, float broad, float sway, float light) {
    if (r < a - 0.0009) return;
    float k = (r - a) / (b - a);
    float off = r * sin(angle - TAU / n * floor(angle * n / TAU + 0.5)) - sway * sin(k * 7.5);
    float cover = smoothstep(0.0009, -0.0009, abs(off) - broad * (1.0 - k)) * smoothstep(-0.0009, 0.0009, r - a);
    gild(cover * 0.9, light * mix(0.45, 1.0, smoothstep(-0.0009, 0.0009, off)));
}

// distance to the edge of a star with four points of length 1, negative inside; k = how thick its middle is
float points(vec2 q, float k) {
    q = abs(q);
    if (q.y > q.x) q = q.yx;
    return (k * q.x + (1.0 - k) * q.y - k) / length(vec2(k, 1.0 - k));
}

// each point of such a star has a light half (1) and a dark half (0)
float lit(vec2 q, float soft) { return smoothstep(-soft, soft, abs(q.x) > abs(q.y) ? q.y * sign(q.x) : -q.x * sign(q.y)); }

// how far the points of a star reach, in radians
float reach(float mag) { return (0.0145 - 0.0025 * mag) * (mag < 1.0 ? 1.25 : 1.0); }

// slow gentle twinkle
float breathe(vec3 star) { return 0.86 + 0.14 * sin(Clock.x * (1.0 + 0.9 * fract(star.x * 37.0)) + star.z * 90.0); }

// a line between two stars, on the shortest way over the sky; it ends a little before each star. The Pleiades stand too close for lines
void link(vec3 d, vec3 a, vec3 b) {
    vec3 way = b - a;
    float len = length(way);
    if (len < 0.02) return;
    vec3 n = cross(a, b);
    float off = dot(d, n) / length(n);
    float along = dot(d - a, way) / len;
    float past = max(abs(along - 0.5 * len) - 0.5 * len + min(0.010, 0.30 * len), 0.0);
    float r = sqrt(off * off + past * past);
    if (r < gLine.x) gLine = vec4(r, along, len, fract(dot(a + b, vec3(37.1, 57.3, 91.7))));
}

// a star: its glow is added at once, only the nearest one is drawn later
void gem(vec3 d, vec3 star, float mag) {
    vec3 o = d - star;
    float r2 = dot(o, o);
    if (r2 > 0.0029) return;
    float size = reach(mag);
    float glow = max(1.0 - r2 / min(size * size * 25.0, 0.0029), 0.0);
    gHalo += glow * glow * glow * size * 16.0 * breathe(star);
    float near = r2 / (mag > 3.35 ? 0.0000068 : size * size * 0.25);
    if (near < gNear) {
        gNear = near;
        gStar = vec4(star, mag);
    }
}

// the constellations: which stars belong together
void chart(vec3 d) {
    // Orion (azimuth 44, elevation 19 to 39)
    if (dot(d, vec3(0.6105, 0.5264, 0.5917)) > 0.9535) {
        link(d, vec3(0.6749, 0.5913, 0.4415), vec3(0.6023, 0.5783, 0.5503));
        link(d, vec3(0.6023, 0.5783, 0.5503), vec3(0.6691, 0.4802, 0.5672));
        link(d, vec3(0.6691, 0.4802, 0.5672), vec3(0.6867, 0.4663, 0.5577));
        link(d, vec3(0.6867, 0.4663, 0.5577), vec3(0.7035, 0.4546, 0.5463));
        link(d, vec3(0.7035, 0.4546, 0.5463), vec3(0.6749, 0.5913, 0.4415));
        link(d, vec3(0.7035, 0.4546, 0.5463), vec3(0.7623, 0.3300, 0.5568));
        link(d, vec3(0.7623, 0.3300, 0.5568), vec3(0.6627, 0.3535, 0.6602));
        link(d, vec3(0.6627, 0.3535, 0.6602), vec3(0.6691, 0.4802, 0.5672));
        link(d, vec3(0.6749, 0.5913, 0.4415), vec3(0.6017, 0.6284, 0.4931));
        link(d, vec3(0.6017, 0.6284, 0.4931), vec3(0.6023, 0.5783, 0.5503));
        link(d, vec3(0.6023, 0.5783, 0.5503), vec3(0.4887, 0.5787, 0.6529));
        link(d, vec3(0.4803, 0.6248, 0.6156), vec3(0.4763, 0.6061, 0.6370));
        link(d, vec3(0.4763, 0.6061, 0.6370), vec3(0.4887, 0.5787, 0.6529));
        link(d, vec3(0.4887, 0.5787, 0.6529), vec3(0.5034, 0.5599, 0.6581));
        link(d, vec3(0.5034, 0.5599, 0.6581), vec3(0.5359, 0.5147, 0.6692));
        gem(d, vec3(0.6749, 0.5913, 0.4415), 0.5);
        gem(d, vec3(0.6023, 0.5783, 0.5503), 1.6);
        gem(d, vec3(0.6691, 0.4802, 0.5672), 2.2);
        gem(d, vec3(0.6867, 0.4663, 0.5577), 1.7);
        gem(d, vec3(0.7035, 0.4546, 0.5463), 1.8);
        gem(d, vec3(0.7623, 0.3300, 0.5568), 2.1);
        gem(d, vec3(0.6627, 0.3535, 0.6602), 0.1);
        gem(d, vec3(0.6017, 0.6284, 0.4931), 3.4);
        gem(d, vec3(0.4887, 0.5787, 0.6529), 3.2);
        gem(d, vec3(0.4803, 0.6248, 0.6156), 4.4);
        gem(d, vec3(0.4763, 0.6061, 0.6370), 4.3);
        gem(d, vec3(0.5034, 0.5599, 0.6581), 3.7);
        gem(d, vec3(0.5359, 0.5147, 0.6692), 3.7);
    }
    // Taurus (azimuth 67, elevation 39 to 58)
    if (dot(d, vec3(0.2619, 0.7485, 0.6092)) > 0.9295) {
        link(d, vec3(0.3652, 0.6990, 0.6148), vec3(0.3182, 0.6789, 0.6617));
        link(d, vec3(0.3182, 0.6789, 0.6617), vec3(0.3177, 0.7273, 0.6084));
        link(d, vec3(0.3177, 0.7273, 0.6084), vec3(0.3936, 0.8442, 0.3639));
        link(d, vec3(0.3652, 0.6990, 0.6148), vec3(0.5029, 0.7676, 0.3974));
        link(d, vec3(0.3182, 0.6789, 0.6617), vec3(0.2754, 0.6246, 0.7308));
        link(d, vec3(0.1354, 0.7536, 0.6432), vec3(0.1417, 0.7545, 0.6408));
        link(d, vec3(0.1354, 0.7536, 0.6432), vec3(0.1275, 0.7550, 0.6432));
        link(d, vec3(0.1275, 0.7550, 0.6432), vec3(0.1264, 0.7515, 0.6475));
        link(d, vec3(0.1264, 0.7515, 0.6475), vec3(0.1327, 0.7509, 0.6469));
        link(d, vec3(0.1327, 0.7509, 0.6469), vec3(0.1354, 0.7536, 0.6432));
        gem(d, vec3(0.3652, 0.6990, 0.6148), 0.9);
        gem(d, vec3(0.3182, 0.6789, 0.6617), 3.7);
        gem(d, vec3(0.3177, 0.7273, 0.6084), 3.5);
        gem(d, vec3(0.3936, 0.8442, 0.3639), 1.7);
        gem(d, vec3(0.5029, 0.7676, 0.3974), 3.0);
        gem(d, vec3(0.2754, 0.6246, 0.7308), 3.5);
        gem(d, vec3(0.1354, 0.7536, 0.6432), 2.9);
        gem(d, vec3(0.1417, 0.7545, 0.6408), 3.6);
        gem(d, vec3(0.1275, 0.7550, 0.6432), 3.9);
        gem(d, vec3(0.1264, 0.7515, 0.6475), 3.7);
        gem(d, vec3(0.1327, 0.7509, 0.6469), 4.1);
    }
    // Gemini (azimuth 9, elevation 44 to 55)
    if (dot(d, vec3(0.6333, 0.7671, 0.1022)) > 0.9671) {
        link(d, vec3(0.5707, 0.8171, -0.0821), vec3(0.6307, 0.7696, -0.0996));
        link(d, vec3(0.5707, 0.8171, -0.0821), vec3(0.5973, 0.7895, 0.1413));
        link(d, vec3(0.5973, 0.7895, 0.1413), vec3(0.5905, 0.7722, 0.2346));
        link(d, vec3(0.5905, 0.7722, 0.2346), vec3(0.5744, 0.7752, 0.2628));
        link(d, vec3(0.6307, 0.7696, -0.0996), vec3(0.6842, 0.7287, 0.0288));
        link(d, vec3(0.6842, 0.7287, 0.0288), vec3(0.6808, 0.7258, 0.0983));
        link(d, vec3(0.6808, 0.7258, 0.0983), vec3(0.6843, 0.6936, 0.2251));
        gem(d, vec3(0.5707, 0.8171, -0.0821), 1.6);
        gem(d, vec3(0.6307, 0.7696, -0.0996), 1.1);
        gem(d, vec3(0.5973, 0.7895, 0.1413), 3.0);
        gem(d, vec3(0.5905, 0.7722, 0.2346), 2.9);
        gem(d, vec3(0.5744, 0.7752, 0.2628), 3.3);
        gem(d, vec3(0.6842, 0.7287, 0.0288), 3.5);
        gem(d, vec3(0.6808, 0.7258, 0.0983), 3.9);
        gem(d, vec3(0.6843, 0.6936, 0.2251), 1.9);
    }
    // Canis Major (azimuth 21, elevation -3 to 11)
    if (dot(d, vec3(0.9301, 0.0597, 0.3623)) > 0.9751) {
        link(d, vec3(0.9075, 0.1900, 0.3745), vec3(0.8685, 0.1808, 0.4616));
        link(d, vec3(0.9075, 0.1900, 0.3745), vec3(0.9468, 0.0084, 0.3217));
        link(d, vec3(0.9468, 0.0084, 0.3217), vec3(0.9308, -0.0288, 0.3643));
        link(d, vec3(0.9468, 0.0084, 0.3217), vec3(0.9599, -0.0540, 0.2749));
        gem(d, vec3(0.9075, 0.1900, 0.3745), -1.4);
        gem(d, vec3(0.8685, 0.1808, 0.4616), 2.0);
        gem(d, vec3(0.9468, 0.0084, 0.3217), 1.8);
    }
    // Canis Minor (azimuth 4, elevation 29 to 33)
    if (dot(d, vec3(0.8519, 0.5196, 0.0654)) > 0.9957) {
        link(d, vec3(0.8698, 0.4910, 0.0492), vec3(0.8328, 0.5475, 0.0815));
        gem(d, vec3(0.8698, 0.4910, 0.0492), 0.4);
        gem(d, vec3(0.8328, 0.5475, 0.0815), 2.9);
    }
    // Lepus (azimuth 40, elevation 6 to 15)
    if (dot(d, vec3(0.7588, 0.1782, 0.6264)) > 0.9818) {
        link(d, vec3(0.7507, 0.1939, 0.6315), vec3(0.7456, 0.1432, 0.6509));
        link(d, vec3(0.7507, 0.1939, 0.6315), vec3(0.6905, 0.2197, 0.6892));
        link(d, vec3(0.6905, 0.2197, 0.6892), vec3(0.6852, 0.1122, 0.7197));
        link(d, vec3(0.6852, 0.1122, 0.7197), vec3(0.7456, 0.1432, 0.6509));
        link(d, vec3(0.7507, 0.1939, 0.6315), vec3(0.7794, 0.2441, 0.5771));
        link(d, vec3(0.7794, 0.2441, 0.5771), vec3(0.8007, 0.2535, 0.5428));
        link(d, vec3(0.7456, 0.1432, 0.6509), vec3(0.7900, 0.1135, 0.6026));
        link(d, vec3(0.7900, 0.1135, 0.6026), vec3(0.8043, 0.1398, 0.5776));
        link(d, vec3(0.8043, 0.1398, 0.5776), vec3(0.7507, 0.1939, 0.6315));
        gem(d, vec3(0.7507, 0.1939, 0.6315), 2.6);
        gem(d, vec3(0.7456, 0.1432, 0.6509), 2.8);
        gem(d, vec3(0.6905, 0.2197, 0.6892), 3.3);
        gem(d, vec3(0.6852, 0.1122, 0.7197), 3.2);
        gem(d, vec3(0.7794, 0.2441, 0.5771), 3.5);
        gem(d, vec3(0.8007, 0.2535, 0.5428), 3.7);
        gem(d, vec3(0.7900, 0.1135, 0.6026), 3.6);
        gem(d, vec3(0.8043, 0.1398, 0.5776), 3.8);
    }
    // Eridanus (azimuth 64, elevation 13 to 25)
    if (dot(d, vec3(0.4099, 0.3108, 0.8575)) > 0.9366) {
        link(d, vec3(0.6262, 0.4025, 0.6678), vec3(0.5131, 0.4181, 0.7496));
        link(d, vec3(0.5131, 0.4181, 0.7496), vec3(0.4314, 0.2272, 0.8731));
        link(d, vec3(0.4314, 0.2272, 0.8731), vec3(0.3571, 0.2757, 0.8924));
        link(d, vec3(0.3571, 0.2757, 0.8924), vec3(0.3161, 0.2704, 0.9094));
        link(d, vec3(0.3161, 0.2704, 0.9094), vec3(0.1698, 0.2362, 0.9568));
        gem(d, vec3(0.6262, 0.4025, 0.6678), 2.8);
        gem(d, vec3(0.5131, 0.4181, 0.7496), 3.9);
        gem(d, vec3(0.4314, 0.2272, 0.8731), 2.9);
        gem(d, vec3(0.3571, 0.2757, 0.8924), 3.5);
        gem(d, vec3(0.3161, 0.2704, 0.9094), 3.7);
        gem(d, vec3(0.1698, 0.2362, 0.9568), 3.9);
    }
    // Auriga (azimuth 43, elevation 58 to 75)
    if (dot(d, vec3(0.2712, 0.9279, 0.2559)) > 0.9717) {
        link(d, vec3(0.1653, 0.9651, 0.2033), vec3(0.2612, 0.9587, 0.1125));
        link(d, vec3(0.2612, 0.9587, 0.1125), vec3(0.3649, 0.9124, 0.1853));
        link(d, vec3(0.3649, 0.9124, 0.1853), vec3(0.3936, 0.8442, 0.3639));
        link(d, vec3(0.3936, 0.8442, 0.3639), vec3(0.2666, 0.8793, 0.3946));
        link(d, vec3(0.2666, 0.8793, 0.3946), vec3(0.1592, 0.9522, 0.2607));
        link(d, vec3(0.1592, 0.9522, 0.2607), vec3(0.1653, 0.9651, 0.2033));
        gem(d, vec3(0.1653, 0.9651, 0.2033), 0.1);
        gem(d, vec3(0.2612, 0.9587, 0.1125), 1.9);
        gem(d, vec3(0.3649, 0.9124, 0.1853), 2.6);
        gem(d, vec3(0.3936, 0.8442, 0.3639), 1.7);
        gem(d, vec3(0.2666, 0.8793, 0.3946), 2.7);
        gem(d, vec3(0.1592, 0.9522, 0.2607), 3.0);
    }
    // Perseus (azimuth 100, elevation 57 to 69)
    if (dot(d, vec3(-0.0778, 0.9030, 0.4225)) > 0.9629) {
        link(d, vec3(-0.2109, 0.9332, 0.2908), vec3(-0.1390, 0.9332, 0.3315));
        link(d, vec3(-0.1390, 0.9332, 0.3315), vec3(-0.0755, 0.9367, 0.3420));
        link(d, vec3(-0.0755, 0.9367, 0.3420), vec3(0.0322, 0.9021, 0.4303));
        link(d, vec3(0.0322, 0.9021, 0.4303), vec3(0.0924, 0.8359, 0.5410));
        link(d, vec3(-0.1390, 0.9332, 0.3315), vec3(-0.1219, 0.8687, 0.4801));
        link(d, vec3(-0.1219, 0.8687, 0.4801), vec3(-0.1169, 0.8503, 0.5132));
        gem(d, vec3(-0.2109, 0.9332, 0.2908), 2.9);
        gem(d, vec3(-0.1390, 0.9332, 0.3315), 1.8);
        gem(d, vec3(-0.0755, 0.9367, 0.3420), 3.0);
        gem(d, vec3(0.0322, 0.9021, 0.4303), 2.9);
        gem(d, vec3(0.0924, 0.8359, 0.5410), 2.9);
        gem(d, vec3(-0.1219, 0.8687, 0.4801), 2.1);
        gem(d, vec3(-0.1169, 0.8503, 0.5132), 3.4);
    }
    // Cassiopeia (azimuth 160, elevation 52 to 65)
    if (dot(d, vec3(-0.4964, 0.8484, 0.1837)) > 0.9836) {
        link(d, vec3(-0.5903, 0.7900, 0.1657), vec3(-0.5418, 0.8072, 0.2342));
        link(d, vec3(-0.5418, 0.8072, 0.2342), vec3(-0.5006, 0.8475, 0.1764));
        link(d, vec3(-0.5006, 0.8475, 0.1764), vec3(-0.4464, 0.8730, 0.1965));
        link(d, vec3(-0.4464, 0.8730, 0.1965), vec3(-0.3934, 0.9083, 0.1421));
        gem(d, vec3(-0.5903, 0.7900, 0.1657), 2.3);
        gem(d, vec3(-0.5418, 0.8072, 0.2342), 2.2);
        gem(d, vec3(-0.5006, 0.8475, 0.1764), 2.2);
        gem(d, vec3(-0.4464, 0.8730, 0.1965), 2.7);
        gem(d, vec3(-0.3934, 0.9083, 0.1421), 3.4);
    }
    // Andromeda (azimuth 131, elevation 29 to 54)
    if (dot(d, vec3(-0.5061, 0.6440, 0.5737)) > 0.9508) {
        link(d, vec3(-0.6455, 0.4904, 0.5855), vec3(-0.5553, 0.5674, 0.6081));
        link(d, vec3(-0.5553, 0.5674, 0.6081), vec3(-0.4699, 0.6708, 0.5738));
        link(d, vec3(-0.4699, 0.6708, 0.5738), vec3(-0.3229, 0.8083, 0.4924));
        gem(d, vec3(-0.6455, 0.4904, 0.5855), 2.1);
        gem(d, vec3(-0.5553, 0.5674, 0.6081), 3.3);
        gem(d, vec3(-0.4699, 0.6708, 0.5738), 2.1);
        gem(d, vec3(-0.3229, 0.8083, 0.4924), 2.1);
    }
    // Pegasus (azimuth 144, elevation -4 to 29)
    if (dot(d, vec3(-0.7926, 0.2271, 0.5658)) > 0.9047) {
        link(d, vec3(-0.6455, 0.4904, 0.5855), vec3(-0.8125, 0.3573, 0.4606));
        link(d, vec3(-0.8125, 0.3573, 0.4606), vec3(-0.7925, 0.1718, 0.5852));
        link(d, vec3(-0.7925, 0.1718, 0.5852), vec3(-0.5953, 0.3107, 0.7410));
        link(d, vec3(-0.5953, 0.3107, 0.7410), vec3(-0.6455, 0.4904, 0.5855));
        link(d, vec3(-0.7925, 0.1718, 0.5852), vec3(-0.8320, 0.0582, 0.5518));
        link(d, vec3(-0.8320, 0.0582, 0.5518), vec3(-0.9287, -0.0684, 0.3645));
        gem(d, vec3(-0.6455, 0.4904, 0.5855), 2.1);
        gem(d, vec3(-0.8125, 0.3573, 0.4606), 2.4);
        gem(d, vec3(-0.7925, 0.1718, 0.5852), 2.5);
        gem(d, vec3(-0.5953, 0.3107, 0.7410), 2.8);
        gem(d, vec3(-0.8320, 0.0582, 0.5518), 3.4);
    }
    // Aries (azimuth 105, elevation 35 to 47)
    if (dot(d, vec3(-0.1933, 0.6455, 0.7389)) > 0.9805) {
        link(d, vec3(-0.2587, 0.5733, 0.7774), vec3(-0.2260, 0.6254, 0.7469));
        link(d, vec3(-0.2260, 0.6254, 0.7469), vec3(-0.0920, 0.7271, 0.6804));
        gem(d, vec3(-0.2587, 0.5733, 0.7774), 2.6);
        gem(d, vec3(-0.2260, 0.6254, 0.7469), 2.0);
        gem(d, vec3(-0.0920, 0.7271, 0.6804), 3.6);
    }
    // Leo (azimuth 313, elevation 11 to 35)
    if (dot(d, vec3(0.6267, 0.4103, -0.6626)) > 0.9266) {
        link(d, vec3(0.7460, 0.3526, -0.5649), vec3(0.7001, 0.4218, -0.5761));
        link(d, vec3(0.7001, 0.4218, -0.5761), vec3(0.6456, 0.4397, -0.6244));
        link(d, vec3(0.6456, 0.4397, -0.6244), vec3(0.6108, 0.4930, -0.6195));
        link(d, vec3(0.6108, 0.4930, -0.6195), vec3(0.6156, 0.5681, -0.5462));
        link(d, vec3(0.6156, 0.5681, -0.5462), vec3(0.6517, 0.5526, -0.5195));
        link(d, vec3(0.6456, 0.4397, -0.6244), vec3(0.5214, 0.3440, -0.7809));
        link(d, vec3(0.5214, 0.3440, -0.7809), vec3(0.4817, 0.1872, -0.8561));
        link(d, vec3(0.4817, 0.1872, -0.8561), vec3(0.5716, 0.2710, -0.7745));
        link(d, vec3(0.5716, 0.2710, -0.7745), vec3(0.7460, 0.3526, -0.5649));
        link(d, vec3(0.5214, 0.3440, -0.7809), vec3(0.5716, 0.2710, -0.7745));
        gem(d, vec3(0.7460, 0.3526, -0.5649), 1.4);
        gem(d, vec3(0.7001, 0.4218, -0.5761), 3.5);
        gem(d, vec3(0.6456, 0.4397, -0.6244), 2.0);
        gem(d, vec3(0.6108, 0.4930, -0.6195), 3.4);
        gem(d, vec3(0.6156, 0.5681, -0.5462), 3.9);
        gem(d, vec3(0.6517, 0.5526, -0.5195), 3.0);
        gem(d, vec3(0.5214, 0.3440, -0.7809), 2.6);
        gem(d, vec3(0.4817, 0.1872, -0.8561), 2.1);
        gem(d, vec3(0.5716, 0.2710, -0.7745), 3.3);
    }
    // Ursa Major (azimuth 266, elevation 29 to 53)
    if (dot(d, vec3(-0.0453, 0.6705, -0.7406)) > 0.9533) {
        link(d, vec3(0.0150, 0.7997, -0.6002), vec3(0.0936, 0.7647, -0.6376));
        link(d, vec3(0.0936, 0.7647, -0.6376), vec3(0.0437, 0.6788, -0.7330));
        link(d, vec3(0.0437, 0.6788, -0.7330), vec3(-0.0349, 0.6852, -0.7275));
        link(d, vec3(-0.0349, 0.6852, -0.7275), vec3(0.0150, 0.7997, -0.6002));
        link(d, vec3(-0.0349, 0.6852, -0.7275), vec3(-0.1000, 0.6308, -0.7695));
        link(d, vec3(-0.1000, 0.6308, -0.7695), vec3(-0.1562, 0.5861, -0.7950));
        link(d, vec3(-0.1562, 0.5861, -0.7950), vec3(-0.1746, 0.4882, -0.8551));
        gem(d, vec3(0.0150, 0.7997, -0.6002), 1.8);
        gem(d, vec3(0.0936, 0.7647, -0.6376), 2.4);
        gem(d, vec3(0.0437, 0.6788, -0.7330), 2.4);
        gem(d, vec3(-0.0349, 0.6852, -0.7275), 3.3);
        gem(d, vec3(-0.1000, 0.6308, -0.7695), 1.8);
        gem(d, vec3(-0.1562, 0.5861, -0.7950), 2.2);
        gem(d, vec3(-0.1746, 0.4882, -0.8551), 1.9);
    }
    // Ursa Minor (azimuth 227, elevation 45 to 62)
    if (dot(d, vec3(-0.4192, 0.7864, -0.4538)) > 0.9710) {
        link(d, vec3(-0.3712, 0.8789, -0.2995), vec3(-0.4105, 0.8442, -0.3447));
        link(d, vec3(-0.4105, 0.8442, -0.3447), vec3(-0.4405, 0.8004, -0.4065));
        link(d, vec3(-0.4405, 0.8004, -0.4065), vec3(-0.4267, 0.7637, -0.4844));
        link(d, vec3(-0.4267, 0.7637, -0.4844), vec3(-0.3821, 0.7409, -0.5524));
        link(d, vec3(-0.3821, 0.7409, -0.5524), vec3(-0.4185, 0.7044, -0.5733));
        link(d, vec3(-0.4185, 0.7044, -0.5733), vec3(-0.4648, 0.7348, -0.4939));
        link(d, vec3(-0.4648, 0.7348, -0.4939), vec3(-0.4267, 0.7637, -0.4844));
        gem(d, vec3(-0.3712, 0.8789, -0.2995), 2.0);
        gem(d, vec3(-0.4105, 0.8442, -0.3447), 4.3);
        gem(d, vec3(-0.4405, 0.8004, -0.4065), 4.2);
        gem(d, vec3(-0.4267, 0.7637, -0.4844), 4.3);
        gem(d, vec3(-0.3821, 0.7409, -0.5524), 2.1);
        gem(d, vec3(-0.4185, 0.7044, -0.5733), 3.0);
        gem(d, vec3(-0.4648, 0.7348, -0.4939), 4.9);
    }
    // Cepheus (azimuth 188, elevation 41 to 59)
    if (dot(d, vec3(-0.6653, 0.7410, -0.0909)) > 0.9650) {
        link(d, vec3(-0.7469, 0.6529, -0.1261), vec3(-0.6485, 0.7415, -0.1721));
        link(d, vec3(-0.6485, 0.7415, -0.1721), vec3(-0.4964, 0.8572, -0.1370));
        link(d, vec3(-0.4964, 0.8572, -0.1370), vec3(-0.6454, 0.7635, -0.0241));
        link(d, vec3(-0.6454, 0.7635, -0.0241), vec3(-0.7567, 0.6537, 0.0092));
        link(d, vec3(-0.7567, 0.6537, 0.0092), vec3(-0.7469, 0.6529, -0.1261));
        gem(d, vec3(-0.7469, 0.6529, -0.1261), 2.5);
        gem(d, vec3(-0.6485, 0.7415, -0.1721), 3.2);
        gem(d, vec3(-0.4964, 0.8572, -0.1370), 3.2);
        gem(d, vec3(-0.6454, 0.7635, -0.0241), 3.5);
        gem(d, vec3(-0.7567, 0.6537, 0.0092), 3.4);
    }
    // Draco (azimuth 228, elevation 23 to 55)
    if (dot(d, vec3(-0.5400, 0.5956, -0.5947)) > 0.8588) {
        link(d, vec3(-0.7467, 0.3841, -0.5431), vec3(-0.6991, 0.3956, -0.5956));
        link(d, vec3(-0.6991, 0.3956, -0.5956), vec3(-0.6862, 0.4411, -0.5785));
        link(d, vec3(-0.6862, 0.4411, -0.5785), vec3(-0.7071, 0.4686, -0.5296));
        link(d, vec3(-0.7071, 0.4686, -0.5296), vec3(-0.7467, 0.3841, -0.5431));
        link(d, vec3(-0.7071, 0.4686, -0.5296), vec3(-0.6773, 0.6418, -0.3596));
        link(d, vec3(-0.6773, 0.6418, -0.3596), vec3(-0.5889, 0.6945, -0.4135));
        link(d, vec3(-0.5889, 0.6945, -0.4135), vec3(-0.5846, 0.5989, -0.5472));
        link(d, vec3(-0.5846, 0.5989, -0.5472), vec3(-0.5407, 0.5479, -0.6383));
        link(d, vec3(-0.5407, 0.5479, -0.6383), vec3(-0.5092, 0.5131, -0.6909));
        link(d, vec3(-0.5092, 0.5131, -0.6909), vec3(-0.4355, 0.5375, -0.7221));
        link(d, vec3(-0.4355, 0.5375, -0.7221), vec3(-0.2931, 0.6600, -0.6918));
        link(d, vec3(-0.2931, 0.6600, -0.6918), vec3(-0.1945, 0.7771, -0.5986));
        link(d, vec3(-0.1945, 0.7771, -0.5986), vec3(-0.1189, 0.8195, -0.5606));
        gem(d, vec3(-0.7467, 0.3841, -0.5431), 2.2);
        gem(d, vec3(-0.6991, 0.3956, -0.5956), 2.8);
        gem(d, vec3(-0.6862, 0.4411, -0.5785), 4.0);
        gem(d, vec3(-0.7071, 0.4686, -0.5296), 3.7);
        gem(d, vec3(-0.6773, 0.6418, -0.3596), 3.1);
        gem(d, vec3(-0.5889, 0.6945, -0.4135), 3.6);
        gem(d, vec3(-0.5846, 0.5989, -0.5472), 3.2);
        gem(d, vec3(-0.5407, 0.5479, -0.6383), 2.7);
        gem(d, vec3(-0.5092, 0.5131, -0.6909), 4.0);
        gem(d, vec3(-0.4355, 0.5375, -0.7221), 3.3);
        gem(d, vec3(-0.2931, 0.6600, -0.6918), 3.7);
        gem(d, vec3(-0.1945, 0.7771, -0.5986), 3.9);
        gem(d, vec3(-0.1189, 0.8195, -0.5606), 3.8);
    }
    // Cygnus (azimuth 189, elevation 2 to 23)
    if (dot(d, vec3(-0.9547, 0.2576, -0.1491)) > 0.9563) {
        link(d, vec3(-0.9161, 0.3892, -0.0959), vec3(-0.9483, 0.2915, -0.1253));
        link(d, vec3(-0.9483, 0.2915, -0.1253), vec3(-0.9685, 0.0371, -0.2461));
        link(d, vec3(-0.9752, 0.2212, -0.0099), vec3(-0.9483, 0.2915, -0.1253));
        link(d, vec3(-0.9483, 0.2915, -0.1253), vec3(-0.9066, 0.3330, -0.2593));
        gem(d, vec3(-0.9161, 0.3892, -0.0959), 1.3);
        gem(d, vec3(-0.9483, 0.2915, -0.1253), 2.2);
        gem(d, vec3(-0.9685, 0.0371, -0.2461), 3.1);
        gem(d, vec3(-0.9752, 0.2212, -0.0099), 2.5);
        gem(d, vec3(-0.9066, 0.3330, -0.2593), 2.9);
    }
    // Lyra (azimuth 205, elevation 5 to 11)
    if (dot(d, vec3(-0.9008, 0.1414, -0.4106)) > 0.9927) {
        link(d, vec3(-0.8727, 0.1846, -0.4520), vec3(-0.8885, 0.1683, -0.4270));
        link(d, vec3(-0.8885, 0.1683, -0.4270), vec3(-0.9097, 0.0988, -0.4034));
        link(d, vec3(-0.9097, 0.0988, -0.4034), vec3(-0.9234, 0.0927, -0.3725));
        link(d, vec3(-0.9234, 0.0927, -0.3725), vec3(-0.9042, 0.1617, -0.3953));
        link(d, vec3(-0.9042, 0.1617, -0.3953), vec3(-0.8885, 0.1683, -0.4270));
        gem(d, vec3(-0.8727, 0.1846, -0.4520), 0.0);
        gem(d, vec3(-0.8885, 0.1683, -0.4270), 4.3);
        gem(d, vec3(-0.9097, 0.0988, -0.4034), 3.5);
        gem(d, vec3(-0.9234, 0.0927, -0.3725), 3.2);
        gem(d, vec3(-0.9042, 0.1617, -0.3953), 4.3);
    }
    // Bootes (azimuth 256, elevation -1 to 16)
    if (dot(d, vec3(-0.2447, 0.1531, -0.9574)) > 0.9566) {
        link(d, vec3(-0.0739, -0.0110, -0.9972), vec3(-0.2294, 0.0773, -0.9703));
        link(d, vec3(-0.2294, 0.0773, -0.9703), vec3(-0.3627, 0.1460, -0.9204));
        link(d, vec3(-0.3627, 0.1460, -0.9204), vec3(-0.3442, 0.2749, -0.8978));
        link(d, vec3(-0.3442, 0.2749, -0.8978), vec3(-0.2425, 0.2742, -0.9306));
        link(d, vec3(-0.2425, 0.2742, -0.9306), vec3(-0.2004, 0.1479, -0.9685));
        link(d, vec3(-0.2004, 0.1479, -0.9685), vec3(-0.0739, -0.0110, -0.9972));
        gem(d, vec3(-0.2294, 0.0773, -0.9703), 2.4);
        gem(d, vec3(-0.3627, 0.1460, -0.9204), 3.5);
        gem(d, vec3(-0.3442, 0.2749, -0.8978), 3.5);
        gem(d, vec3(-0.2425, 0.2742, -0.9306), 3.0);
        gem(d, vec3(-0.2004, 0.1479, -0.9685), 3.6);
    }
}

// the nearest star, the way an engraver draws it: the brightest with eight points, others with four, weak ones as a dot; a white heart in each
float jewel(vec3 d) {
    vec3 star = gStar.xyz;
    float mag = gStar.w;
    vec3 o = d - star;
    float r = length(o);
    float size = reach(mag);
    float wave = breathe(star);
    if (mag > 3.35) gild(smoothstep(0.0035, 0.0019, r), 0.95 * wave);
    else {
        vec3 side = normalize(vec3(-star.z, 0.0, star.x));
        vec2 q = vec2(dot(o, side), dot(o, cross(side, star))) / size;
        float soft = 0.0009 / size;
        if (mag < 1.0) {
            vec2 p = vec2(q.x + q.y, q.y - q.x) * 1.14;
            gild(smoothstep(soft, -soft, points(p, 0.22) * 0.62), mix(0.34, 0.64, lit(p, soft * 1.6)));
        }
        gild(smoothstep(soft, -soft, points(q, 0.19)), mix(0.56, 1.05, lit(q, soft)) * wave);
    }
    return stroke(r, 0.0007 + 0.15 * size) * (0.30 + 75.0 * size) * wave;
}

// the ring of the zodiac: a golden band with a scale of five degrees, twelve parts and a small ornament in the middle of each
void zodiac(vec3 d) {
    float lat = dot(d, ECLIPTIC);
    float b = abs(lat);
    float lon = atan(dot(d, SOLSTICE), dot(d, HOUR0));
    float line = max(stroke(b - 0.0250, 0.0013), stroke(b - 0.0300, 0.0013));
    line = max(line, stroke(beside(lon, TAU / 72.0), 0.0012) * smoothstep(0.0180, 0.0196, b) * smoothstep(0.0312, 0.0300, b));
    line = max(line, stroke(beside(lon, TAU / 12.0), 0.0014) * smoothstep(0.0312, 0.0300, b));
    // every second step of the scale is filled
    gild(step(0.5, fract(lon * 36.0 / TAU)) * smoothstep(0.0246, 0.0254, b) * smoothstep(0.0304, 0.0296, b) * 0.8, 0.24);
    gild(line * 0.85, 0.42);

    float house = lon * 12.0 / TAU;
    vec2 q = vec2((fract(house) - 0.5) * TAU / 12.0, lat);
    float kind = mod(floor(house) + 12.0, 3.0);
    float r = length(q);
    float mark;
    if (kind < 0.5) mark = max(stroke(r - 0.0095, 0.0014), smoothstep(0.0038, 0.0022, r));
    else if (kind < 1.5) mark = max(stroke((abs(q.x) * 0.0090 + abs(q.y) * 0.0140 - 0.000126) / 0.01664, 0.0014), smoothstep(0.0034, 0.0018, r));
    else mark = smoothstep(0.0009, -0.0009, points(q / 0.0150, 0.20) * 0.0150);
    gild(mark * 0.9, 0.66);
}

// the compass rose around the pole: sixteen slender points, rings with marks and dots that turn very slowly against each other.
// It is quieter than the constellations, because the Little Bear lies on top of it
void rose(vec3 d, float hour, float t) {
    float r = length(d - POLE);
    float outer = hour + t * 0.004;
    float line = max(max(stroke(r - 0.262, 0.0014), stroke(r - 0.250, 0.0013)), stroke(r - 0.026, 0.0014));
    line = max(line, max(stroke(r - 0.159, 0.0013), stroke(r - 0.143, 0.0013)));
    line = max(line, stroke(beside(outer, TAU / 120.0) * r, 0.0012) * step(0.250, r) * step(r, 0.262));
    line = max(line, stroke(beside(outer, TAU / 24.0) * r, 0.0014) * smoothstep(0.2371, 0.2389, r) * step(r, 0.262));
    line = max(line, smoothstep(0.0036, 0.0020, length(vec2(beside(hour - t * 0.006, TAU / 36.0) * r, r - 0.151))));
    // the pole as a dot, and the small circle on which the pole star really goes around it
    line = max(line, max(smoothstep(0.0030, 0.0016, r), stroke(r - 0.0128, 0.0012)));
    gild(line * 0.85, 0.36);
    rays(r, hour + TAU / 16.0, 8.0, 0.026, 0.132, 0.0050, 0.0, 0.33);
    rays(r, hour + TAU / 8.0, 4.0, 0.026, 0.182, 0.0068, 0.0, 0.39);
    rays(r, hour, 4.0, 0.026, 0.222, 0.0088, 0.0, 0.46);
}

// the engraved moon: a crescent shaded with curved strokes, the dark part of its disc finely hatched, needles of light around it
void moon(vec3 d) {
    vec3 side = normalize(vec3(-MOON.z, 0.0, MOON.x));
    vec2 q = vec2(dot(d, side), dot(d, cross(side, MOON)));
    float r = length(q);
    float edge = r - 0.070;
    float disc = smoothstep(0.0008, -0.0008, edge);
    // its glow stands around it: on the dark part it would turn the blue into grey
    float glow = max(1.0 - r * r / 0.0361, 0.0);
    gHalo += glow * glow * glow * 0.12 * (1.0 - disc);
    float angle = atan(q.y, q.x + 0.000001);
    rays(r, angle + TAU / 32.0, 16.0, 0.080, 0.100, 0.0021, 0.0, 0.55);
    rays(r, angle, 16.0, 0.080, 0.118, 0.0026, 0.0, 0.72);

    float bite = 0.0602 - length(q - vec2(0.0294, 0.0112));
    gild(disc * 0.35, 0.0);
    gild(stroke(beside(q.y, 0.0066), 0.0012) * disc * 0.80, 0.25);
    gild(stroke(edge, 0.0013) * 0.8, 0.45);
    // v runs from the bright outer edge (0) to the edge of the shadow (1): the strokes get thicker toward the shadow
    float wide = max(-edge - bite, 0.001);
    float v = sat(-edge / wide);
    float cut = smoothstep(-0.35, 0.35, cos(v * 6.0 * TAU) - 0.75 + 1.25 * v);
    cut = mix(0.23 + 0.45 * v, cut, smoothstep(0.017, 0.028, wide));
    float body = max(edge, bite);
    gild(smoothstep(0.0008, -0.0008, body), mix(0.98, 0.42, cut));
    gild(stroke(body, 0.0016) * 0.95, 1.0);
}

// the engraved sun on the other side of the sky: a shaded disc, eight straight points and eight flames between them
void sun(vec3 d) {
    vec3 side = normalize(vec3(-SUN.z, 0.0, SUN.x));
    vec2 q = vec2(dot(d, side), dot(d, cross(side, SUN)));
    float r = length(q);
    float glow = max(1.0 - r * r / 0.0361, 0.0);
    gHalo += glow * glow * glow * 0.09;
    float angle = atan(q.y, q.x + 0.000001);
    rays(r, angle + TAU / 16.0, 8.0, 0.051, 0.104, 0.0080, 0.0045, 0.70);
    rays(r, angle, 8.0, 0.051, 0.122, 0.0105, 0.0, 0.90);

    float edge = r - 0.045;
    float s = (q.x - q.y) * 0.7071;
    float cut = smoothstep(-0.35, 0.35, cos(s * TAU / 0.0064) - 1.35 + 1.5 * sat(0.35 + s * 14.4));
    gild(smoothstep(0.0008, -0.0008, edge), mix(0.95, 0.42, cut));
    gild(stroke(r - 0.0375, 0.0012) * 0.7, 0.34);
    gild(stroke(edge, 0.0016) * 0.95, 1.0);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.5;
    vec3 col = gradient(d.y, Horizon.rgb, vec3(0.043, 0.118, 0.259), vec3(0.024, 0.063, 0.149));
    if (d.y > -0.08 && power > 0.0) {
        vec3 sky = col;
        float up = max(d.y, 0.0);
        float clear = smoothstep(0.01, 0.13, d.y);
        vec3 gold = Primary.rgb * vec3(1.0, 0.95, 0.82);

        // midnight blue vellum: soft clouds of ink, the Milky Way as a paler wash, a fine grain
        float ink = fbm(d * 2.3 + vec3(3.0, 0.0, 9.0), 4);
        float way = dot(d, GALAXY) + (ink - 0.5) * 0.30;
        way = exp(-way * way * 42.0);
        sky *= 0.40 + 1.20 * ink;
        sky += Secondary.rgb * way * (0.35 + 1.10 * ink) * 0.085 * clear;
        sky *= 0.95 + 0.10 * noise3(d * 230.0);

        // gold dust, most of it in the Milky Way, and faint real stars; none of them shines through the dark part of the moon
        float toMoon = length(d - MOON);
        float toSun = length(d - SUN);
        float open = clear * smoothstep(0.068, 0.071, toMoon);
        vec3 cq = cube(d);
        sky += gold * starDust(d, cq, 200.0, 0.30, 0.00105, 4.0, 0.0).g * (0.25 + 0.75 * way) * 0.55 * open;
        sky += starDust(d, cq, 90.0, 0.20, 0.00140, 4.5, 0.4) * 0.50 * open;

        // the circles of the sky in blue ink: every 30 degrees and every two hours; the equator is a double line with marks
        vec2 z = vec2(dot(d, HOUR0), dot(d, HOUR6));
        float hour = atan(z.y, z.x + 0.000001);
        float dec = asin(clamp(dot(d, POLE), -1.0, 1.0));
        float net = stroke(beside(hour, TAU / 12.0) * length(z), 0.0013);
        net = max(net, stroke(abs(dec) < 0.2 ? abs(dec) - 0.0055 : beside(dec, TAU / 12.0), 0.0013)) * step(dec, 1.309);
        net = max(net, stroke(beside(hour, TAU / 72.0), 0.0012) * smoothstep(0.0064, 0.0052, abs(dec)));
        sky += Secondary.rgb * net * smoothstep(0.100, 0.135, min(toMoon, toSun)) * 0.17 * clear;

        // golden ornaments
        gLeaf = vec2(0.0);
        gHalo = 0.0;
        if (abs(dot(d, ECLIPTIC)) < 0.036) zodiac(d);
        if (dec > 1.295) rose(d, hour, t);
        if (toMoon < 0.19) moon(d);
        if (toSun < 0.19) sun(d);

        // the constellations: golden lines, on each of them a small light that wanders from star to star
        gLine = vec4(1.0, 0.0, 1.0, 0.0);
        gStar = vec4(0.0);
        gNear = 100.0;
        chart(d);
        float lap = 2.6 * gLine.z + 0.25;
        float spot = fract(t * 0.024 / lap + gLine.w) * lap - 0.04;
        float run = stroke(gLine.y - spot, 0.015) * smoothstep(0.004, 0.024, gLine.y) * smoothstep(0.004, 0.024, gLine.z - gLine.y);
        gild(stroke(gLine.x, 0.0018) * 0.95, 0.64 + 0.60 * run);
        gHalo += stroke(gLine.x, 0.0065) * (0.07 + 0.42 * run);
        // 9 = one and a half times as far as the points of a star reach
        float heart = 0.0;
        if (gNear < 9.0) heart = jewel(d);

        // the gold is worn in places, and a slow shimmer runs over it; where it shines most it turns pale, never plain yellow
        if (gLeaf.y > 0.003) {
            float worn = noise3(d * 26.0 + 3.0) * 0.6 + noise3(d * 71.0) * 0.4;
            float shimmer = noise3(d * 3.4 + vec3(t * 0.05, 7.0 - t * 0.03, 0.0));
            float shine = mix(0.55, 1.0, smoothstep(0.25, 0.55, worn)) + 0.55 * smoothstep(0.52, 0.85, shimmer);
            shine *= gLeaf.x / gLeaf.y;
            vec3 leaf = mix(gold * min(shine, 0.92), mix(vec3(1.0), gold, 0.25), 0.6 * smoothstep(0.80, 1.55, shine));
            sky = mix(sky, leaf, gLeaf.y * clear);
        }
        // faint light lifts the blue, strong light is golden: a faint golden glow on the blue ground would only look grey
        vec3 hue = mix(Secondary.rgb * vec3(0.90, 1.05, 1.15), gold, smoothstep(0.05, 0.35, gHalo));
        vec3 light = hue * gHalo + mix(vec3(1.0), gold, 0.15) * heart;
        light = (1.0 - exp(-light * 1.3)) * clear;
        sky += light * (1.0 - min(sky, 1.0));
        sky = mix(sky, Horizon.rgb, 0.8 * exp(-up * 14.0));
        col = mix(col, sky, power);
    }
    finish(col, d);
}
