// Shared parts of the painted skies (shaders/sky/*.fsh).
// Rules: no apostrophes anywhere and no comments inside the uniform block (the VulkanMod converter cannot parse them).
// Everything is a function of the 3D direction, never of azimuth / elevation, so nothing pinches or swirls at the top.

// Clock: x = seconds of animation (stands still when Animate is off), y = intensity 0..1, z = flash strength 0..1, w = unused
layout(std140) uniform KrovexSky {
    vec4 Clock;
    vec4 Primary;
    vec4 Secondary;
    vec4 Horizon;
};

uniform sampler2D NoiseSampler;

in vec3 skyPos;
in vec4 skyTint;

out vec4 fragColor;

const float TAU = 6.2831853;

float sat(float x) { return clamp(x, 0.0, 1.0); }

float hash1(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float hash2(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float hash3(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

vec3 hash33(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

// smooth value noise, 0..1: one read of a 256 x 256 noise picture (green = red moved by 37, 239 = the next slice in z),
// many times cheaper than working it out, which matters on laptops
float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    vec2 uv = i.xy + vec2(37.0, 239.0) * mod(i.z, 256.0) + f.xy;
    vec2 v = textureLod(NoiseSampler, (uv + 0.5) / 256.0, 0.0).rg;
    return mix(v.x, v.y, f.z);
}

float noise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    return textureLod(NoiseSampler, (i + f + 0.5) / 256.0, 0.0).r;
}

const mat3 TURN = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);

// layered noise, about 0..1 with the middle at 0.5; octaves 1..6 (each one costs, use as few as look right)
float fbm(vec3 p, int octaves) {
    float sum = 0.0;
    float amp = 0.5;
    float total = 0.0;
    for (int i = 0; i < octaves; i++) {
        sum += amp * noise3(p);
        total += amp;
        p = TURN * p * 2.03 + 7.1;
        amp *= 0.5;
    }
    return sum / total;
}

// Stars spread evenly over the whole sky, round at every height. scale = how many (60 = sparse and big, 160 = dust),
// amount 0..1 = share of cells that hold one. Returns brightness in x and a random number per star in y (for its colour).
vec2 stars(vec3 d, float scale, float amount, float twinkle) {
    vec3 p = d * scale;
    vec3 cell = floor(p);
    vec3 rnd = hash33(cell);
    if (rnd.x > amount) return vec2(0.0);
    vec3 centre = cell + 0.5 + (hash33(cell + 19.7) - 0.5) * 0.5;
    float off = length(cross(d, normalize(centre))) * scale;
    float size = 0.07 + 0.13 * rnd.y * rnd.y;
    float shine = 1.0 - smoothstep(size * 0.25, size, off);
    shine *= 1.0 - twinkle * (0.5 + 0.5 * sin(Clock.x * (0.8 + 2.4 * rnd.z) + rnd.y * 40.0));
    return vec2(shine * (0.35 + 0.65 * rnd.y), rnd.z);
}

// three colours from the horizon (h = 0) to straight up (h = 1)
vec3 gradient(float h, vec3 low, vec3 middle, vec3 top) {
    h = sat(h);
    return mix(mix(low, middle, smoothstep(0.0, 0.45, h)), top, smoothstep(0.3, 1.0, h));
}

// Always call this last. Below the horizon the sky must be exactly the fog colour, so the edge of the world melts into it.
void finish(vec3 col, vec3 d) {
    col = mix(col, Horizon.rgb, smoothstep(0.035, -0.07, d.y));
    float n = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    fragColor = vec4(clamp(col, 0.0, 1.0) * skyTint.rgb + (n - 0.5) / 255.0, 1.0);
}
