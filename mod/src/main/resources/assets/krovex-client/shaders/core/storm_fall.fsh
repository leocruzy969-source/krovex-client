#version 330

// Rain drops, snow flakes and splashes, drawn as shapes so they are sharp at any size.
// texCoord.x = 2 x kind + 0..1 across, texCoord.y = 2 x step + 0..1 up. Kinds: 0 drop, 1 flake, 2 flake with six arms, 3 ring, 4 splash.
// The step is a flake shape (kinds 1 and 2) or how far a splash has come, 0..31 (kinds 3 and 4).

in vec2 texCoord;
in vec4 tint;

out vec4 fragColor;

void main() {
    vec2 cell = floor(texCoord * 0.5);
    vec2 p = texCoord - cell * 2.0;
    vec2 q = p * 2.0 - 1.0;
    vec3 c = tint.rgb;
    float a = 0.0;
    float r = length(q);
    if (cell.x < 0.5) {
        // a drop drawn out by its own speed: soft at the back, round in front, light running down the middle
        float side = max(1.0 - q.x * q.x, 0.0);
        a = side * smoothstep(0.0, 0.6, p.y) * (1.0 - smoothstep(0.95, 1.0, p.y));
        c *= 0.82 + 0.36 * side * p.y;
    } else if (cell.x < 1.5) {
        float turn = atan(q.y, q.x + 0.0001);
        float edge = 0.90 + 0.055 * sin(turn * 3.0 + cell.y * 1.9) + 0.035 * sin(turn * 5.0 + cell.y * 4.1);
        a = 1.0 - smoothstep(edge * 0.3, edge, r);
    } else if (cell.x < 2.5) {
        float turn = atan(q.y, q.x + 0.0001) / 1.0471976;
        float around = abs(fract(turn) - 0.5) * 1.0471976;
        vec2 arm = r * vec2(cos(0.5235988 - around), sin(0.5235988 - around));
        float stem = 1.0 - smoothstep(0.045, 0.115, arm.y);
        float twigs = 1.0 - smoothstep(0.035, 0.10, abs(abs(arm.x - 0.12 * cell.y * 0.05 - 0.50) - arm.y * 0.75 - 0.10) );
        twigs *= 1.0 - smoothstep(0.16, 0.24, arm.y);
        a = max(max(stem, twigs * 0.85) * (1.0 - smoothstep(0.86, 0.98, r)), 0.8 * (1.0 - smoothstep(0.10, 0.26, r)));
    } else if (cell.x < 3.5) {
        float t = cell.y / 31.0;
        float at = 0.18 + 0.72 * sqrt(t);
        a = (1.0 - smoothstep(0.03, 0.12, abs(r - at))) * (1.0 - t);
    } else {
        // little drops thrown up and out, falling back again
        float t = (cell.y + 0.5) / 32.0;
        for (int i = 0; i < 5; i++) {
            float n = float(i) - 2.0;
            float high = 0.88 - 0.13 * n * n + 0.10 * sin(n * 2.3);
            vec2 at = vec2(n * 0.40 * t, 0.06 + 4.0 * high * 0.86 * t * (1.0 - t));
            float d = length((vec2(q.x, p.y) - at) * vec2(1.0, 0.8));
            a = max(a, 1.0 - smoothstep(0.02, 0.085, d));
        }
        a *= 1.0 - t * t;
    }
    a *= tint.a;
    if (a < 0.003) discard;
    fragColor = vec4(c, a);
}
