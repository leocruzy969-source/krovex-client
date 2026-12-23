#version 330

// The Storm shader. Mode 0 runs right after the world is drawn: puddles with reflections, fog, a dimmed sky and glow.
// Mode 1 runs after the hand is drawn: the colour grade (saturation, brightness, contrast, tint).
// How the water looks depends only on the pixel (distance, angle, depth of the puddle) and never on what the player does.

uniform sampler2D InSampler;      // the frame so far
uniform sampler2D DepthSampler;   // the worlds depth buffer (mode 0 only)
uniform sampler2D SkySampler;     // the painted sky seen straight up (see skyAbove), only when Above.w is 1
uniform sampler2D NoiseSampler;   // StormNoise.java: red + green / 255 big shapes (512 blocks), blue small shapes, alpha waves (64 blocks)

// Ray: [0] [1] [3] xyz = the way from the eye to a pixel, per block of depth (see rayAt); [0].w and [1].w turn the depth buffer
//      into 1 / distance (see nearness); [2].x = the size of a pixel at a distance of one block
// ViewProj: direction relative to the camera -> screen
// Camera: xyz camera position (x and z wrapped), w time in seconds
// Params: x puddle coverage 0..1, y wet reflections 0..1, z storm amount 0..1, w rain 0..1
// Zenith: colour of the sky straight up (active sky preset)
// Horizon: colour of the sky at the horizon
// Storm: x sky brightness, y haze, z glow, w rain of the storm itself 0..1
// Grade: x saturation, y brightness, z contrast, w colour tint amount
// Tint: rgb tint colour, w mode (0 world pass, 1 grade pass)
// Extra: x how wet the hand is from standing in a puddle (grade pass only), y distance where the land ends in the fog of the game,
//        z how open to the sky the camera is, w depth buffer: 0 normal, 1 not readable, 2 stored upside down
// Above, Around: the sky the water mirrors where the screen does not show it (up, at the horizon), Above.w = 1: use SkySampler
// (no comments inside the block: the VulkanMod shader converter cannot parse them)
layout(std140) uniform PuddleConfig {
    mat4 Ray;
    mat4 ViewProj;
    vec4 Camera;
    vec4 Params;
    vec4 Zenith;
    vec4 Horizon;
    vec4 Storm;
    vec4 Grade;
    vec4 Tint;
    vec4 Extra;
    vec4 Above;
    vec4 Around;
};

in vec2 texCoord;

out vec4 fragColor;

// no sin(): only fract / multiply / add, so the Java port in Puddles.java gets the same numbers
float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

// Depth at a screen position. Extra.w = 2: VulkanMod, where the raw depth image is stored upside down compared with the frame copy.
float depthAt(vec2 uv) {
    if (Extra.w > 1.5) uv.y = 1.0 - uv.y;
    return texture(DepthSampler, uv).r;
}

const float SKY_DEPTH = 0.999995;

// The way from the eye through a screen position, as long as it takes to get one block deeper into the picture.
vec3 rayAt(vec2 uv) {
    vec2 p = uv * 2.0 - 1.0;
    return Ray[0].xyz * p.x + Ray[1].xyz * p.y + Ray[3].xyz;
}

// 1 / how deep in the picture something is, from its depth. It changes evenly over the screen, also along a mirrored ray.
float nearness(float depth) { return Ray[0].w + Ray[1].w * (1.0 - depth); }

float sceneQ(vec2 uv) { return nearness(depthAt(uv)); }

// How much darker the whole world gets under the storm (the sky itself goes down to Storm.x).
float worldLight() { return 0.5 + 0.5 * Storm.x; }

// The colour of the storms air: the skys horizon colour pulled toward a cold grey.
vec3 hazeColour() { return mix(Horizon.rgb, vec3(0.20, 0.25, 0.28), 0.6); }

// The Fog slider, in any weather (Extra.z = how open to the sky the camera is); rain makes it a little thicker.
float fogStrength() { return Storm.y * Extra.z * mix(0.8, 1.0, clamp(Params.z, 0.0, 1.0)); }

// How much of it there is per block; at 1.0 you see about 15 blocks.
float fogDensity() { float strength = fogStrength(); return 0.075 * strength * strength + 0.01 * strength; }

// Fog is lighter than the storms air: a pale grey-blue like low cloud.
vec3 fogColour() { return hazeColour() * 1.35 + vec3(0.06, 0.07, 0.08); }

// Cloud-like fog. Thickness follows the Fog slider (Storm.y): the optical depth grows with distance, so at a high setting
// things a few blocks away already vanish into it and you cannot see through it. Slowly drifting noise (sampled at three
// points along the view ray) makes it lumpy like cloud instead of an even tint.
vec3 applyFog(vec3 colour, vec3 rel, float dist) {
    float strength = fogStrength();
    if (strength <= 0.001) return colour;
    // one hour of drifting ends exactly where it began, so nothing jumps when the clock starts over
    vec2 drift = vec2(10.0, -7.0) * (Camera.w / 3600.0);
    float lumps = 0.0;
    for (int i = 1; i <= 3; i++) {
        vec3 q = rel * (float(i) / 3.0) + vec3(Camera.x, 0.0, Camera.z);   // a point along the view ray, in world space
        vec4 n = textureLod(NoiseSampler, q.xz * (0.5 / 512.0) + q.y * 0.0007 + drift, 1.0);
        lumps += n.r + n.g / 255.0;
    }
    lumps /= 3.0;
    float cloud = 0.45 + 1.1 * smoothstep(0.25, 0.75, lumps);            // 0.45 (thin) .. 1.55 (dense)
    float tau = fogDensity() * dist * cloud;
    float amount = 1.0 - exp(-tau);
    return mix(colour, fogColour(), clamp(amount, 0.0, 1.0));
}

// What the storm does to the sky in this direction: dimmed to "Sky brightness" (dimmed 1 = fully), and the fog wall that rises from the horizon.
vec3 airOverSky(vec3 colour, vec3 dir, float dimmed) {
    // the grade pass darkens everything by worldLight afterwards
    colour *= mix(1.0, clamp(Storm.x / worldLight(), 0.0, 1.0), Params.z * dimmed);
    // fog swallows the sky too: the thicker the fog, the higher up the cloud wall reaches from the horizon
    float strength = fogStrength();
    float wall = smoothstep(0.0, 1.0, 1.0 - clamp(dir.y / mix(0.08, 1.2, strength), 0.0, 1.0));
    return mix(colour, fogColour(), clamp(wall * strength * 1.15, 0.0, 1.0));
}

// ---------------------------------------------------------------------------------------------------------------- water

// The sky in a direction that is not on the screen: from the picture of the painted sky, else a plain gradient.
vec3 skyAbove(vec3 dir) {
    vec3 plain = mix(Around.rgb, Above.rgb, smoothstep(0.0, 0.55, dir.y));
    if (Above.w < 0.5) return plain;
    // the picture looks straight up: 7 to each side at height 1 (see Puddles.SKY_REACH); lower down it melts into the plain colour
    vec2 q = dir.xz / max(dir.y, 0.001) / 7.0;
    vec2 uv = clamp(q, -1.0, 1.0) * 0.5 * vec2(1.0, -1.0) + 0.5;
    if (Extra.w > 1.5) uv.y = 1.0 - uv.y;
    return mix(textureLod(SkySampler, uv, 0.0).rgb, plain, smoothstep(0.55, 0.98, max(abs(q.x), abs(q.y))));
}

// 1 well inside the picture, fading to 0 before its edge, so nothing is ever smeared along the edge.
float onScreen(vec2 uv) {
    vec2 inside = min(uv, 1.0 - uv);
    return smoothstep(0.002, 0.16, min(inside.x, inside.y));
}

const int STEPS = 20;

// What the water mirrors: q0 is the nearness of the water in this pixel, dir the mirrored direction (upwards).
vec3 mirrorOf(float q0, vec3 dir) {
    // the sky (or something so far away that it counts as sky) as it is on the screen right now, else the sky from memory
    vec3 sky = skyAbove(dir);
    vec4 along = ViewProj * vec4(dir, 0.0);
    if (along.w < 0.02) return airOverSky(sky, dir, 0.55);
    vec2 far = along.xy / along.w * 0.5 + 0.5;
    float seen = onScreen(far);
    if (seen > 0.0) {
        float q = sceneQ(far);
        sky = mix(sky, textureLod(InSampler, far, 0.0).rgb, seen * (1.0 - smoothstep(1.0 / 110.0, 1.0 / 60.0, q)));
    }
    sky = airOverSky(sky, dir, 0.55);          // a little brighter than the sky itself: wet things shine in the gloom

    // Trees, houses, hills: on the screen the mirrored ray runs straight from the water to the place where its direction ends (far).
    // Walk it in even steps up to where it leaves the picture and look where it goes behind something. Along that line its
    // nearness falls evenly to 0, so every step is one look into the depth buffer. Even steps on the screen cannot jump over a
    // tree in one frame and hit it in the next, which steps of a growing length did.
    // Only things farther away than the water count, so nothing that stands in front of a puddle can show up in it.
    vec2 way = far - texCoord;
    vec2 room = (step(0.0, way) - texCoord) / (abs(way) + 1.0e-6) * sign(way + 1.0e-9);
    float reach = along.w * 75.0 * q0;                                      // 75 blocks along the ray
    float end = min(min(min(abs(room.x), abs(room.y)), 1.0), reach / (1.0 + reach));
    // never less than a pixel and a half at a time, or the ray would run into the water it starts from
    float pixel = 1.5 / max(length(way * vec2(textureSize(DepthSampler, 0))), 1.0);
    float pace = max(end / float(STEPS), pixel);
    float before = 0.0, last = 0.0;                                         // the step before: its place, and how near the picture is there
    bool open = true;                                                       // nothing was in front of the ray there
    for (int i = 1; i <= STEPS; i++) {
        float s = min(pace * float(i), end);
        float q = sceneQ(texCoord + way * s);
        float ray = q0 * (1.0 - s);
        float hit = -1.0;
        bool behind = q > ray * 1.001 && q < q0 * 1.002;
        if (behind) {
            // behind something: look for the place where that began, unless the ray has been far behind it for a while
            float t = s / (1.0 - s) / (q0 * along.w);
            if (open || 1.0 / q > 1.0 / (q0 * (1.0 - before)) - 2.2 - t * 0.12) {
                float front = max(before, pixel);
                hit = s;
                for (int k = 0; k < 5; k++) {
                    float mid = (front + hit) * 0.5;
                    float m = sceneQ(texCoord + way * mid);
                    if (m > q0 * (1.0 - mid) * 1.001 && m < q0 * 1.002) hit = mid; else front = mid;
                }
            }
        } else if (last > ray && last < q0) {
            // the thing at the last step has ended before this one: did the ray reach it just before its edge?
            hit = 1.0 - last / q0;
            if (abs(sceneQ(texCoord + way * hit) / last - 1.0) > 0.01) hit = -1.0;
        }
        if (hit > 0.0) {
            float t = hit / (1.0 - hit) / (q0 * along.w);                   // blocks along the ray
            float gap = max(1.0 / (q0 * (1.0 - hit)) - 1.0 / sceneQ(texCoord + way * hit), 0.0);
            // a ray that is far behind the thing where it disappears went past behind it
            float thick = 2.2 + t * 0.12;
            // there the pixels are half thing, half background: take the colour a little farther inside
            vec2 uv = texCoord + way * (hit + pixel * 1.4 * clamp(gap * 2.0, 0.0, 1.0));
            float sure = onScreen(uv) * (1.0 - smoothstep(thick * 0.3, thick * 1.1, gap)) * (1.0 - smoothstep(35.0, 75.0, t));
            if (sure > 0.02) {
                return mix(sky, mix(textureLod(InSampler, uv, 0.0).rgb, fogColour(), 1.0 - exp(-fogDensity() * t)), sure);
            }
        }
        if (s >= end) break;
        open = !behind;
        before = s;
        last = q;
    }
    return sky;
}

// Rings of rain drops: every cell of the ground has one drop after another, each a small ring that grows and dies.
vec2 rings(vec2 p, float scale, float seed) {
    vec2 q = p * scale;
    vec2 cell = floor(q);
    vec2 off = q - cell;
    cell -= floor(cell / (64.0 * scale)) * 64.0 * scale;                   // the same drops again where the camera position starts over
    float first = hash(cell + seed);
    float beat = Camera.w * (0.9 + 0.5 * first) + first * 17.0;
    float age = fract(beat);
    vec2 pick = vec2(hash(cell + floor(beat) * 0.37 + seed * 2.0), hash(cell + floor(beat) * 0.61 + seed * 3.0 + 5.0));
    off -= 0.3 + 0.4 * pick;
    float r = length(off);
    float x = (r - age * 0.30) * 34.0;
    float wave = sin(x) * exp(-x * x * 0.10) * (1.0 - age) * (1.0 - age);
    return off / max(r, 0.02) * wave;
}

// Two independent waves; lod = how much of the ground one pixel covers, so waves too small to see are flat instead of flickering.
vec2 waves(vec2 uv, vec2 drift, vec2 other, float lod) {
    return vec2(textureLod(NoiseSampler, uv + drift, lod).a, textureLod(NoiseSampler, uv + other, lod).a) - 0.5;
}

// The normal of the water: slow small waves, and rings while it rains. grain = blocks of ground one pixel covers (its long side).
vec3 waterNormal(vec2 world, float dist, float rain, float grain) {
    float t = fract(Camera.w / 360.0);                                      // whole turns of the picture, so the clock can start over
    vec2 uv = world / 64.0;
    float lod = log2(max(grain * 16.0, 1.0));
    vec2 wave = waves(uv, vec2(1.0, 1.0) * t, vec2(0.37 - t, 0.71 + t), lod);
    wave += waves(uv * 2.5 + 0.19, vec2(-2.0, 2.0) * t, vec2(0.53 + 2.0 * t, 0.11 - 2.0 * t), lod + 1.3) * 0.45;
    vec2 tilt = wave * (0.022 + 0.030 * rain) / (1.0 + dist * 0.10);
    // a ring is a few centimetres wide: it fades before a pixel is bigger than that
    float close = 1.0 - smoothstep(0.03, 0.10, grain);
    if (rain > 0.01 && close > 0.0) tilt += (rings(world, 1.25, 3.0) + rings(world + 0.37, 2.0, 11.0) + rings(world + 0.71, 2.75, 23.0) * 0.7) * 0.11 * rain * close;
    return normalize(vec3(tilt.x, 1.0, tilt.y));
}

// 1 on closed ground, 0 where the surface is full of holes (the top of a tree): looks at six points around this one and
// counts those where the picture shows something below the surface. Holes that all lie on one side are just the edge of a block.
float closedGround(vec3 rel, float dist, float q0) {
    float reach = max(0.085, 2.5 * Ray[2].x / q0);
    vec4 middle = ViewProj * vec4(rel, 1.0);
    float slack = 0.08 + dist * 0.012;
    float holes = 0.0;
    vec2 side = vec2(0.0);
    vec2 to = vec2(0.9553, 0.2955);
    for (int i = 0; i < 6; i++) {
        vec3 clip = middle.xyw + (ViewProj[0].xyw * to.x + ViewProj[2].xyw * to.y) * reach;
        if (clip.z > 0.05) {
            vec2 uv = clamp(clip.xy / clip.z * 0.5 + 0.5, 0.0, 1.0);
            float hole = clamp((1.0 / sceneQ(uv) - clip.z - slack) * 8.0, 0.0, 1.0);
            holes += hole;
            side += to * hole;
        }
        to = vec2(to.x * 0.5 - to.y * 0.8660254, to.x * 0.8660254 + to.y * 0.5);      // a sixth of a turn
    }
    return 1.0 - smoothstep(1.0, 1.9, holes - length(side)) * (1.0 - smoothstep(35.0, 60.0, dist));
}

// The surface the picture shows at a place near rel, given as x, y and w on the screen: x how much higher or lower than rel it is,
// y how far from it. Read in the middle of a pixel: level ground has exactly the same height there, however much of it one
// pixel covers.
vec2 surfaceAt(vec3 clip, vec3 rel) {
    if (clip.z < 0.05) return vec2(0.0, 4.0);
    vec2 size = vec2(textureSize(DepthSampler, 0));
    vec2 uv = (floor(clamp(clip.xy / clip.z * 0.5 + 0.5, 0.0, 0.9999) * size) + 0.5) / size;
    vec3 way = rayAt(uv) / max(sceneQ(uv), 1.0e-5) - rel;
    return vec2(way.y, length(way.xz));
}

// 1 where a surface that much higher still belongs to the same level ground (grass and flowers on it too), 0 from the next step on
float same(float high) {
    return 1.0 - smoothstep(0.80, 0.97, high) - smoothstep(0.07, 0.25, -high);
}

// 1 where the level ground around rel is six blocks wide or more this way, 0 where it is five or less. Counts whole blocks to both
// sides up to the first step: that gives the same number wherever on the level part rel is, so a roof is wet or dry as a whole.
float wide(vec3 middle, vec3 block, vec2 ends, vec3 rel) {
    float a = 1.0, b = 1.0, count = 0.0;
    for (int i = 1; i < 5; i++) {
        a *= same(surfaceAt(middle + block * float(i), rel).x);
        b *= same(surfaceAt(middle - block * float(i), rel).x);
        count += a + b;
        if (a + b < 0.01) break;
    }
    return smoothstep(4.3, 4.8, count + a * same(ends.x) + b * same(ends.y));
}

// 1 where water can stand, 0 where it would run off: on the narrow steps of a hill (one side goes up, the other down), and on
// small high places like the crown of a tree (five blocks wide or less, and somewhere much lower next to it).
// Wide steps, the edge of a cliff, flat roofs, the foot of a wall and hollows keep their puddles.
float standing(vec3 rel) {
    vec3 middle = (ViewProj * vec4(rel, 1.0)).xyw, east = ViewProj[0].xyw, south = ViewProj[2].xyw;
    vec2 e = surfaceAt(middle + east * 5.0, rel), w = surfaceAt(middle - east * 5.0, rel);
    vec2 s = surfaceAt(middle + south * 5.0, rel), n = surfaceAt(middle - south * 5.0, rel);
    vec4 high = vec4(e.x, s.x, w.x, n.x);
    vec4 hill = high * (1.0 - smoothstep(vec4(2.8), vec4(3.6), high));          // higher than that is no hill but a tree or a wall
    vec2 slope = (hill.xy - hill.zw) / vec2(e.y + w.y, s.y + n.y) * smoothstep(vec2(0.0), vec2(0.5), -hill.xy * hill.zw);
    float off = smoothstep(0.25, 0.33, length(slope));
    float deep = smoothstep(1.4, 2.4, -min(min(high.x, high.y), min(high.z, high.w)));
    if (deep > 0.0) off = max(off, deep * (1.0 - wide(middle, east, high.xz, rel) * wide(middle, south, high.yw, rel)));
    return 1.0 - off;
}

// 1 where this pixel shows level ground, 0 on walls, slopes and leaves of grass. Level ground has the same height in the next
// pixel, also in the direction in which everything else changes its height most (away from the point below the eye).
float levelGround(vec3 rel, float q0) {
    if (rel.y >= -0.02) return 0.0;
    vec2 size = vec2(textureSize(DepthSampler, 0));
    vec4 below = -ViewProj[1];
    vec2 to = (below.xy - (texCoord * 2.0 - 1.0) * below.w) * size;
    to = floor(to / max(max(abs(to.x), abs(to.y)), 1.0e-6) + 0.5) / size;   // the next pixel in that direction, exactly
    vec2 a = texCoord + to, b = texCoord - to;
    float qa = sceneQ(a), qb = sceneQ(b);
    float high = min(abs(rayAt(a).y / qa - rel.y), abs(rayAt(b).y / qb - rel.y));
    float level = 1.0 - smoothstep(0.25, 0.5, high * q0 / Ray[2].x);
    if (level < 1.0 && min(qa, qb) > q0 * 1.01) {
        // a gap between two leaves of grass, one pixel wide: the top of a full block is still easy to tell
        float y = rel.y + Camera.y;
        level = max(level, 1.0 - smoothstep(0.004, 0.008, abs(y - floor(y + 0.5)) - 0.0002 / q0));
    }
    return level;
}

// 1 on the surface of still water: it always lies at 0.8879 of a block, where no other wide level surface does. Farther away the
// depth buffer knows heights less exactly.
float stillWater(vec3 rel, float q0) {
    return 1.0 - smoothstep(0.008, 0.012, abs(fract(rel.y + Camera.y) - 0.8879) - min(0.0002 / q0, 0.035));
}

// The wet ground and the puddles on it. base = the pixel as it was drawn, rel = its place relative to the camera.
// A puddle mirrors as much far away as close by: only the angle at which you look at it counts.
vec3 wetGround(vec3 base, vec3 rel, float dist, float q0) {
    if (Params.x <= 0.001) return base;
    // puddles only end where there is no ground left to see: deep in the fog of the slider, and where the land fades into the
    // fog of the game at the end of the view distance (Extra.y; the game counts it along the ground)
    float along = max(length(rel.xz), -rel.y);
    float fade = (1.0 - smoothstep(5.0, 8.0, fogDensity() * dist)) * clamp((Extra.y - along) / clamp(Extra.y * 0.1, 4.0, 64.0), 0.0, 1.0);
    fade *= smoothstep(0.0, 0.25, Params.z);
    if (fade <= 0.0) return base;

    // how much ground this pixel covers, in blocks: its short and its long side (seen at a flat angle)
    float small = Ray[2].x / q0;
    float grain = min(small * dist / max(-rel.y, 0.02), 8.0);
    float middle = sqrt(small * grain);
    float soft = 0.03 * grain;                                              // a shore is never sharper than a pixel

    // organic puddle shapes: two sizes of noise in world space, so they stay put as you move, and a small one for the shore.
    // Far away the picture has them without the parts that are smaller than a pixel.
    vec2 world = rel.xz + Camera.xz;
    vec4 shapes = textureLod(NoiseSampler, world / 512.0, log2(max(middle * 2.0, 1.0)));
    float field = (shapes.r + shapes.g / 255.0) * 0.74 + textureLod(NoiseSampler, world / 64.0, log2(max(middle * 16.0, 1.0))).b * 0.282 - 0.011;
    float threshold = mix(0.74, 0.27, clamp(Params.x, 0.0, 1.0));
    float over = field - threshold;
    // a lake or the sea has no puddles on it, it mirrors as a whole; lava lies at the same height and stays dry
    float lake = stillWater(rel, q0);
    if (lake > 0.0 && base.r - base.b > 0.3) return base;
    over = mix(over, 1.0, lake);
    if (over < -max(0.13, soft)) return base;
    float ground = levelGround(rel, q0) * fade;
    if (ground <= 0.0) return base;

    // the ground around a puddle has soaked up water: a wide soft darkening and a narrow darker rim at the shore
    float damp = smoothstep(-0.13, 0.01, over) * 0.14 + smoothstep(-0.028 - soft, 0.004 + soft, over) * 0.20;
    vec3 colour = base * (1.0 - damp * ground * (1.0 - lake));
    float mask = smoothstep(-soft, 0.030 + soft, over) * ground;
    if (mask <= 0.003) return colour;
    // no puddles on the steps of a hill and on trees; close by, where the picture does not show enough around a place, there may be
    if (dist > 7.0 && lake < 1.0) mask *= mix(1.0, max(standing(rel), lake), smoothstep(7.0, 16.0, dist));
    if (mask <= 0.003) return colour;
    // the top of a tree with holes between its leaves only gets wet, no water stands there
    float closed = dist < 60.0 ? closedGround(rel, dist, q0) : 1.0;

    float depth = smoothstep(0.0, 0.16, over) * (0.75 + 0.25 * closed);                            // 0 at the shore .. 1 in the middle
    float rain = clamp(max(Params.w, Storm.w), 0.0, 1.0);
    vec3 viewDir = rel / dist;
    // no waves right at the shore: a film of water lies still
    vec3 normal = normalize(mix(vec3(0.0, 1.0, 0.0), waterNormal(world, dist, rain, grain), 0.35 + 0.65 * depth));

    // the ground seen through the water: moved a little by the waves, darker and cooler the deeper it is
    vec2 bent = texCoord + normal.xz * 0.35 * depth / max(dist, 1.0);
    vec3 bed = mix(textureLod(InSampler, bent, 0.0).rgb, base, smoothstep(0.15, 0.45, abs(1.0 / sceneQ(bent) - 1.0 / q0) - dist * 0.03));
    bed *= mix(mix(vec3(0.74), vec3(0.50, 0.57, 0.60), depth), vec3(1.0), lake);             // the water of a lake is dark enough by itself

    // how much it mirrors: less when you look straight down (more in deep water than in a shallow film), nearly everything at a flat angle
    vec3 mirrored = reflect(viewDir, normal);
    mirrored = normalize(vec3(mirrored.x, max(mirrored.y, 0.012), mirrored.z));
    float facing = clamp(dot(-viewDir, normal), 0.0, 1.0);
    float fresnel = mix(mix(0.16, 0.30, depth), 1.0, pow(1.0 - facing, 1.5));
    float wet = clamp(Params.y * 1.12 * fresnel, 0.0, 1.0) * (0.55 + 0.45 * smoothstep(0.0, 0.05, over)) * closed;
    vec3 water = mix(bed, mirrorOf(q0, mirrored), wet);
    water *= 1.0 + (normal.x + normal.z) * 1.8;                              // the slopes of waves and rings catch the light
    return mix(colour, water, mask);
}

void gradePass() {
    float amount = Params.z;
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    vec3 c = texture(InSampler, texCoord).rgb;
    // sharpen: the haze and glow soften the picture, so put the edge detail back (unsharp mask)
    vec3 around = (texture(InSampler, texCoord + vec2(px.x, 0.0)).rgb + texture(InSampler, texCoord - vec2(px.x, 0.0)).rgb
                 + texture(InSampler, texCoord + vec2(0.0, px.y)).rgb + texture(InSampler, texCoord - vec2(0.0, px.y)).rgb) * 0.25;
    c += (c - around) * 0.75 * amount;
    float l = luma(c);
    c = mix(vec3(l), c, mix(1.0, Grade.x, amount));                              // saturation
    c *= mix(1.0, Grade.y * worldLight(), amount);                              // brightness, and the storms dimmer daylight
    c = (c - 0.5) * mix(1.0, Grade.z, amount) + 0.5;                             // contrast
    c = mix(c, c * 0.45 + luma(c) * Tint.rgb * 1.15, clamp(Grade.w * amount, 0.0, 1.0));   // colour tint

    // wet skin: the hand (the only thing drawn close enough to have a tiny depth) turns glossy, much more so in a puddle
    float depth = depthAt(texCoord);
    if (depth < 0.85 && (Extra.w < 0.5 || Extra.w > 1.5)) {   // Extra.w = 1: no usable depth buffer, so the hand cannot be found
        float wet = clamp(max(Extra.x, Params.w * 0.35), 0.0, 1.0);
        if (wet > 0.01) {
            vec3 skyTone = mix(Horizon.rgb, Zenith.rgb, 0.5) * 0.9 + Tint.rgb * 0.15;
            float edge = clamp((abs(dFdx(l)) + abs(dFdy(l))) * 16.0, 0.0, 1.0);
            float drift = Camera.w * 0.5;
            float band = smoothstep(0.78, 1.0, sin((texCoord.x * 4.0 + texCoord.y * 7.0) * 3.14159 + drift) * 0.5 + 0.5);
            float speck = smoothstep(0.82, 1.0, noise(texCoord * vec2(46.0, 26.0) + drift * 0.3));
            c = mix(c, c * 0.72 + skyTone * 0.62, 0.55 * wet);                  // the sky mirrored in the skin
            c += vec3(0.30, 0.34, 0.38) * (edge * 0.9 + band * 0.55 + speck * 0.6) * wet;   // glossy highlights
        }
    }
    if (any(isnan(c))) c = texture(InSampler, texCoord).rgb;   // never output NaN (black on some drivers)
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}

void main() {
    if (Tint.w > 0.5) { gradePass(); return; }

    vec3 base = texture(InSampler, texCoord).rgb;
    float depth = depthAt(texCoord);
    vec3 colour;

    if (depth >= SKY_DEPTH) {
        colour = airOverSky(base, normalize(rayAt(texCoord)), 1.0);
    } else {
        float q0 = nearness(depth);
        vec3 rel = rayAt(texCoord) / q0;                                   // this pixel, relative to the camera
        float dist = length(rel);
        colour = applyFog(wetGround(base, rel, dist, q0), rel, dist);
    }

    // glow: bright things bleed softly into the wet air
    if (Storm.z > 0.01) {
        vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
        vec3 bloom = vec3(0.0);
        vec2 to = vec2(1.0, 0.0);
        for (int i = 0; i < 8; i++) {
            bloom += max(textureLod(InSampler, texCoord + to * px * (i % 2 == 0 ? 2.5 : 5.5), 0.0).rgb - 0.72, 0.0);
            to = vec2(to.x - to.y, to.x + to.y) * 0.7071068;                                  // an eighth of a turn
        }
        colour += bloom / 8.0 * Storm.z * Params.z * 1.1;
    }

    if (any(isnan(colour))) colour = base;
    fragColor = vec4(clamp(colour, 0.0, 1.0), 1.0);
}
