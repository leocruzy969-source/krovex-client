#version 330

#moj_import <krovex-client:sky_paint.glsl>

// Comet: the great comet of a lifetime. A white hot head low over the horizon, a broad dust tail that bends across the sky in fine
// stripes, a straight blue gas tail beside it, and below them silver blue night clouds that ripple all around.

const float AZ = 1.02;
const float EL = 0.27;

vec3 aim(float az, float el) { return vec3(cos(el) * cos(az), sin(el), cos(el) * sin(az)); }

vec2 sheet(vec3 d, vec3 c, float az) {
    vec3 e = vec3(-sin(az), 0.0, cos(az));
    return vec2(dot(d, e), dot(d, cross(e, c))) / max(dot(d, c), 0.05);
}

void main() {
    vec3 d = normalize(skyPos);
    float power = Clock.y;
    float t = Clock.x / 0.3;
    vec3 col = gradient(d.y * 1.15, Horizon.rgb, vec3(0.028, 0.062, 0.160), vec3(0.008, 0.016, 0.052));
    if (d.y > -0.07 && power > 0.0) {
        vec3 light = vec3(0.0);
        float clear = smoothstep(0.01, 0.18, d.y);
        // last light over the horizon
        light += vec3(0.060, 0.175, 0.260) * exp(-max(d.y, 0.0) * 4.2) * 0.85;
        // thin dust of the milky way far overhead
        float n = fbm(d * 2.6 + 8.0, 4);
        float off = dot(d, normalize(vec3(0.66, 0.36, 0.66)));
        float river = exp(-off * off * 16.0);
        float n2 = fbm(d * 7.0 + n * 2.0, 3);
        light += mix(vec3(0.070, 0.105, 0.230), vec3(0.200, 0.140, 0.210), n2) * smoothstep(0.36, 0.75, n * 0.6 + n2 * 0.4) * (0.12 + 1.10 * river) * clear;

        vec2 s1 = stars(d, 215.0, 0.13 + 0.25 * river, 0.0);
        vec2 s2 = stars(d.zxy, 118.0, 0.15 + 0.10 * river, 0.3);
        vec2 s3 = stars(d, 44.0, 0.10, 0.4);
        vec3 star = s1.x * vec3(0.82, 0.89, 1.0) * 0.50 + s2.x * mix(vec3(0.74, 0.86, 1.0), vec3(1.0, 0.88, 0.74), step(0.6, s2.y)) * 0.85;
        star += s3.x * s3.x * mix(vec3(0.72, 0.86, 1.0), vec3(1.0, 0.85, 0.66), step(0.6, s3.y)) * 1.5;
        light += star * clear;

        vec3 head = aim(AZ, EL);
        float c = dot(d, head);
        vec3 gas = mix(Primary.rgb, vec3(0.30, 0.56, 1.0), 0.55);
        if (c > 0.08) {
            vec2 q = sheet(d, head, AZ);
            float r = length(q);
            // s = along the straight tail away from the sun, x = to the left of it
            vec2 u = vec2(-0.530, 0.848);
            float s = dot(q, u);
            float x = -dot(q, vec2(u.y, -u.x));
            float nose = 0.016;
            float sh = s + nose;
            if (sh > 0.0) {
                // dust: between the gas tail (y = 0) and the bent back edge (y = 1)
                float wide = 0.034 * sqrt(sh) + 0.80 * pow(sh, 1.55);
                float y = (x + 0.030 * sqrt(sh)) / (wide + 0.030 * sqrt(sh));
                if (y > -0.6 && y < 1.7) {
                    float edge = smoothstep(-0.10, 0.10, y) * exp(-max(y - 0.30, 0.0) * 1.75) * smoothstep(1.55, 0.75, y);
                    float fall = 1.0 / (1.0 + sh * 2.6 + sh * sh * 1.6);
                    // stripes: matter let go in bursts, each one leans back
                    float k = y * 3.2 + sh * 1.1;
                    float lane = noise2(vec2(k * 4.2, sh * 0.9 - t * 0.020)) * 0.55 + noise2(vec2(k * 10.5 + 9.0, sh * 1.6 - t * 0.035)) * 0.30 + noise2(vec2(k * 25.0 + 33.0, sh * 2.6 - t * 0.05)) * 0.15;
                    float lines = mix(1.0, 0.62 + 1.05 * smoothstep(0.28, 0.78, lane), smoothstep(0.06, 0.40, sh));
                    float soft = 0.75 + 0.5 * fbm(vec3(q * 7.0 - u * t * 0.02, 4.0), 3);
                    vec3 dustHue = mix(Secondary.rgb, vec3(1.0, 0.76, 0.56), sat(y * 0.9));
                    dustHue = mix(dustHue, vec3(1.0), exp(-sh * 5.0) * 0.6);
                    light += dustHue * edge * fall * lines * soft * 1.85 * smoothstep(1.75, 0.45, sh);
                    // glitter that streams down the tail
                    vec2 g = vec2(sh * 30.0 - t * 0.55, y * 15.0);
                    vec2 cell = floor(g);
                    float rnd = hash2(mod(cell, 512.0) + 3.0);
                    vec2 o = g - cell - 0.25 - 0.5 * vec2(fract(rnd * 57.0), fract(rnd * 131.0));
                    o *= vec2(1.0, clamp(wide * 2.0, 0.25, 2.0));
                    light += dustHue * step(rnd, 0.16) * exp(-dot(o, o) * 240.0) * (0.5 + 0.5 * sin(t * 1.5 + rnd * 300.0)) * edge * fall * 1.6 * smoothstep(0.04, 0.2, sh);
                }
                // gas tail: thin threads that twist round each other, knots run along
                float width = 0.0075 + 0.036 * sh;
                if (abs(x) < width * 3.2) {
                    float tail = 0.0;
                    for (int i = 0; i < 4; i++) {
                        float f = float(i);
                        float way = (f - 1.5) * 0.62 * width + 0.35 * width * sin(sh * (9.0 + f * 2.3) - t * (0.55 + 0.1 * f) + f * 2.1);
                        float z = (x + width * 0.4 - way) / (width * (0.20 + 0.05 * f));
                        tail += exp(-z * z) * (0.35 + 0.95 * noise2(vec2(sh * 9.0 - t * 0.40, f * 7.0)));
                    }
                    float z = (x + width * 0.4) / width;
                    tail = tail * 0.42 + exp(-z * z * 0.8) * 0.30;
                    light += gas * tail * exp(-sh * 1.55) * smoothstep(1.75, 0.9, sh) * smoothstep(0.0, 0.05, sh) * 1.25;
                }
            }
            // head: white core, green blue coma that is blown back, breathing shells
            float back = s > 0.0 ? 0.62 : 1.25;
            float rr = length(vec2(x, s * back));
            vec3 coma = mix(Primary.rgb, vec3(0.42, 1.0, 0.82), 0.45);
            float breath = 0.94 + 0.06 * sin(t * 1.1);
            light += coma * (exp(-rr * 34.0) * 0.95 + exp(-rr * 11.0) * 0.30 + exp(-rr * 3.8) * 0.085) * breath;
            light += vec3(1.0, 0.98, 0.94) * (exp(-r * r * 9000.0) * 1.8 + exp(-rr * 95.0) * 1.2);
            float age = fract(t / 6.0);
            float shell = (rr - 0.02 - 0.085 * age) / 0.006;
            light += coma * exp(-shell * shell) * 0.16 * smoothstep(0.0, 0.2, age) * (1.0 - age) * smoothstep(0.06, -0.03, s);
        }
        // small comets far away on the other sides
        for (int i = 0; i < 4; i++) {
            float k = float(i);
            float clock = t / (17.0 + 2.0 * k) + k * 0.29 + 0.2;
            float life = fract(clock);
            float lap = mod(floor(clock), 1000.0);
            float az = 2.35 + k * 1.05 + 0.5 * hash2(vec2(lap, k));
            vec3 from = aim(az, 0.66 + 0.30 * hash2(vec2(lap, k + 5.0)));
            vec3 way = normalize(vec3(-sin(az), 0.0, cos(az)) * 0.8 - vec3(0.0, 0.42, 0.0));
            way = normalize(way - from * dot(way, from));
            float at = 0.50 * life;
            vec3 m = from * cos(at) + way * sin(at);
            if (dot(d, m) < 0.93) continue;
            vec3 ahead = way * cos(at) - from * sin(at);
            float along = -dot(d, ahead);
            float across = dot(d, cross(m, ahead));
            float show = smoothstep(0.0, 0.12, life) * (1.0 - smoothstep(0.80, 1.0, life)) * smoothstep(0.02, 0.16, m.y);
            float gap = length(vec2(along, across));
            float v = sat(along / 0.30);
            float y = (across + 0.10 * v * v) / (0.0030 + 0.026 * v);
            float y2 = across / (0.0016 + 0.006 * v);
            float tail = exp(-y * y) * step(0.0, along) * (1.0 - v) * (1.0 - v) * 0.36;
            float tail2 = exp(-y2 * y2) * step(0.0, along) * (1.0 - v) * 0.30;
            light += show * (vec3(1.0) * exp(-gap * gap * 90000.0) * 1.2 + Primary.rgb * exp(-gap * 80.0) * 0.5 + Secondary.rgb * tail + gas * tail2);
        }

        // night shining clouds: ripples on ripples, very high, lit from under the horizon
        if (d.y < 0.52) {
            vec2 f = d.xz / (max(d.y, 0.0) + 0.115);
            f *= 0.62;
            vec2 w = vec2(noise2(f * 0.50 + t * 0.010), noise2(f * 0.50 + 40.0 - t * 0.008)) - 0.5;
            vec2 g = f + w * 1.7;
            float sheet2 = fbm(vec3(g * 0.60, 3.0 + t * 0.010), 3);
            vec2 a = vec2(dot(g, vec2(0.82, 0.57)), dot(g, vec2(-0.57, 0.82)));
            float bend = noise2(a * 0.8 + 70.0) * 5.0;
            float rip = 0.5 + 0.5 * sin(a.x * 8.5 + bend - t * 0.42);
            float rip2 = 0.5 + 0.5 * sin(a.x * 19.0 + a.y * 3.0 + bend * 2.4 - t * 0.6);
            float hair = noise2(vec2(a.y * 5.0 + bend, a.x * 1.2)) * 0.6 + noise2(vec2(a.y * 13.0, a.x * 2.0 + 9.0)) * 0.4;
            float body = smoothstep(0.36, 0.68, sheet2);
            float bright = body * (0.22 + 0.55 * rip * rip + 0.28 * rip2 * rip) * (0.55 + 0.85 * hair);
            float hold = smoothstep(0.02, 0.10, d.y) * smoothstep(0.50, 0.16, d.y);
            light += mix(vec3(0.22, 0.52, 0.86), vec3(0.74, 0.95, 1.0), bright) * bright * hold * 0.74;
        }
        light = light / (1.0 + 0.30 * max(max(light.r, light.g), light.b)) * 1.12;
        col += light * power;
        col = mix(col, Horizon.rgb, 0.85 * exp(-max(d.y, 0.0) * 22.0) * power);
    }
    finish(col, d);
}
