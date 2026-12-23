#version 330

// Two numbers in one: u in 0..1 = laid over the picture, 2..3 = added to it (light).
// v in 0..1 = a soft round spot, 2..3 = a small square, 4..5 = a heart, 6..7 = a note, 8..9 = a snowball (8 x 8 points each).

in vec2 texCoord;
in vec4 tint;

out vec4 fragColor;

// One row of a picture, from the top, as 8 bits (left = the highest).
int row(int picture, int y) {
    if (picture == 2) {
        if (y == 0) return 102;
        if (y < 4) return 255;
        if (y == 4) return 126;
        if (y == 5) return 60;
        return y == 6 ? 24 : 0;
    }
    if (picture == 3) {
        if (y == 0) return 8;
        if (y == 1) return 12;
        if (y == 2) return 14;
        if (y == 3) return 10;
        if (y == 4) return 8;
        if (y == 5) return 120;
        return y == 6 ? 248 : 112;
    }
    if (y == 0 || y == 7) return 60;
    return y == 1 || y == 6 ? 126 : 255;
}

void main() {
    float glow = step(1.5, texCoord.x);
    int picture = int(floor(texCoord.y * 0.5 + 0.2));
    vec2 at = clamp(texCoord - 2.0 * vec2(glow, float(picture)), 0.0, 0.9999);
    vec3 col = tint.rgb;
    float a = tint.a;
    if (picture == 0) {
        vec2 p = at * 2.0 - 1.0;
        float spot = max(1.0 - dot(p, p), 0.0);
        a *= spot * spot;
    } else if (picture > 1) {
        int x = int(at.x * 8.0);
        int y = 7 - int(at.y * 8.0);
        if ((row(picture, y) >> (7 - x) & 1) == 0) discard;
        // a little light from the upper left, one tone per point
        float side = (float(7 - x) + float(7 - y)) / 14.0;
        col *= 0.78 + 0.30 * side;
        if (picture == 2 && y == 1 && (x == 1 || x == 2)) col = mix(col, vec3(1.0), 0.55);
        col = min(col, vec3(1.0));
    }
    if (a < 0.002) discard;
    fragColor = vec4(col * a, a * (1.0 - glow));
}
